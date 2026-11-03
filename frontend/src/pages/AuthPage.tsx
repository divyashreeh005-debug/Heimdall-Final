import { FormEvent, useState } from "react";
import { Link, Navigate, useLocation, useNavigate } from "react-router-dom";
import { ShieldCheck } from "lucide-react";
import { useAuth } from "../auth/AuthContext";
import { ApiClientError } from "../api/types";
import { AuthFieldErrors, safeDestination, validateAuthForm } from "../auth/validation";

const inputClass = "mt-1.5 w-full border bg-ink-950 px-3 py-2.5 text-sm text-white outline-none focus:border-accent";

export function AuthPage({ mode }: { mode: "login" | "register" }) {
  const isRegister = mode === "register";
  const { user, sessionExpired, signIn, signUp } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [fullName, setFullName] = useState("");
  const [fieldErrors, setFieldErrors] = useState<AuthFieldErrors>({});
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  const query = new URLSearchParams(location.search);
  const destination = safeDestination((location.state as { from?: string } | null)?.from ?? query.get("next"));
  const expired = sessionExpired || query.get("reason") === "session_expired";

  if (user) return <Navigate to={destination} replace />;

  const borderFor = (field: keyof AuthFieldErrors) => (fieldErrors[field] ? "border-red-700" : "border-slate-700");
  const fieldError = (field: keyof AuthFieldErrors) => fieldErrors[field]
    ? <p id={`${field}-error`} className="mt-1 text-xs text-red-300">{fieldErrors[field]}</p>
    : null;
  const describe = (field: keyof AuthFieldErrors) => (fieldErrors[field] ? `${field}-error` : undefined);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError("");
    const problems = validateAuthForm(mode, { email, password, fullName });
    setFieldErrors(problems);
    if (Object.keys(problems).length > 0) return;

    setBusy(true);
    try {
      if (isRegister) await signUp(email.trim(), password, fullName.trim()); else await signIn(email.trim(), password);
      navigate(destination, { replace: true });
    } catch (err) {
      if (err instanceof ApiClientError && Object.keys(err.fieldErrors).length > 0) {
        // Server-side validation caught something the client-side rules did not: show it next to the field.
        const { email: e, password: p, fullName: n } = err.fieldErrors;
        setFieldErrors({ email: e, password: p, fullName: n });
        if (!e && !p && !n) setError(err.message);
      } else {
        setError(err instanceof Error ? err.message : "Unable to authenticate. Please try again.");
      }
    } finally { setBusy(false); }
  }

  return <main className="flex min-h-screen items-center justify-center bg-ink-950 px-5 py-12 text-slate-100">
    <section className="w-full max-w-md border border-slate-800 bg-ink-900 p-8 shadow-2xl">
      <div className="mb-8 flex items-center gap-3"><img src="/favicon.svg" alt="" className="h-9 w-9"/><div><p className="font-mono text-xs tracking-[0.2em] text-accent">HEIMDALL</p><p className="text-xs text-slate-500">Evidence-driven pull request review</p></div></div>
      <div className="mb-6"><div className="mb-3 flex h-10 w-10 items-center justify-center border border-slate-700 text-accent"><ShieldCheck size={19}/></div><h1 className="text-2xl font-semibold">{isRegister ? "Create your account" : "Sign in to HEIMDALL"}</h1><p className="mt-2 text-sm text-slate-400">{isRegister ? "Create a workspace to connect your GitHub repositories." : "Access your repositories and review activity."}</p></div>
      {expired && !error && <p role="status" className="mb-4 border border-amber-800 bg-amber-950/30 px-3 py-2 text-sm text-amber-200">Your session has expired. Please sign in again.</p>}
      <form onSubmit={submit} noValidate className="space-y-4">
        {isRegister && <div><label className="block text-sm text-slate-300">Full name<input required autoComplete="name" maxLength={100} aria-invalid={!!fieldErrors.fullName} aria-describedby={describe("fullName")} value={fullName} onChange={e=>setFullName(e.target.value)} className={`${inputClass} ${borderFor("fullName")}`}/></label>{fieldError("fullName")}</div>}
        <div><label className="block text-sm text-slate-300">Email<input required type="email" autoComplete="email" maxLength={254} aria-invalid={!!fieldErrors.email} aria-describedby={describe("email")} value={email} onChange={e=>setEmail(e.target.value)} className={`${inputClass} ${borderFor("email")}`}/></label>{fieldError("email")}</div>
        <div><label className="block text-sm text-slate-300">Password<input required type="password" autoComplete={isRegister ? "new-password" : "current-password"} aria-invalid={!!fieldErrors.password} aria-describedby={describe("password")} value={password} onChange={e=>setPassword(e.target.value)} className={`${inputClass} ${borderFor("password")}`}/></label>{fieldError("password")}{isRegister && !fieldErrors.password && <p className="mt-1 text-xs text-slate-500">At least 8 characters.</p>}</div>
        {error && <p role="alert" className="border border-red-900 bg-red-950/40 px-3 py-2 text-sm text-red-300">{error}</p>}
        <button disabled={busy} className="w-full border border-accent bg-accent px-4 py-2.5 text-sm font-semibold text-ink-950 transition hover:brightness-110 disabled:opacity-60">{busy ? "Please wait…" : isRegister ? "Create account" : "Sign in"}</button>
      </form>
      <p className="mt-6 text-center text-sm text-slate-400">{isRegister ? "Already have an account? " : "New to HEIMDALL? "}<Link className="text-accent hover:underline" to={isRegister ? "/login" : "/register"}>{isRegister ? "Sign in" : "Create an account"}</Link></p>
      <div className="mt-8 border-t border-slate-800 pt-4 text-center text-xs text-slate-600">Secure account access · Pre-release · <Link className="hover:text-slate-400 hover:underline" to="/privacy">Privacy</Link> · <Link className="hover:text-slate-400 hover:underline" to="/terms">Terms</Link></div>
    </section>
  </main>;
}
