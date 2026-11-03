import { Link, Outlet } from "react-router-dom";

/** Minimal shell for pages that must be readable without signing in (privacy policy, terms). */
export function PublicLayout() {
  return (
    <div className="min-h-screen bg-ink-950 text-slate-100">
      <header className="flex h-14 items-center justify-between border-b border-slate-800 bg-ink-900 px-5 md:px-8">
        <Link to="/login" className="flex items-center gap-3">
          <img src="/favicon.svg" alt="" className="h-7 w-7" />
          <span className="font-mono text-xs font-medium tracking-[0.2em] text-accent">HEIMDALL</span>
        </Link>
        <Link to="/login" className="text-xs text-slate-300 hover:text-white">Sign in</Link>
      </header>
      <main className="mx-auto w-full max-w-[960px] px-5 py-7 md:px-8 md:py-9">
        <Outlet />
      </main>
    </div>
  );
}
