import { useAuth } from "../../auth/AuthContext";
import { AppLayout } from "./AppLayout";
import { PublicLayout } from "./PublicLayout";

/** Legal pages are public. Signed-in people keep the app navigation; visitors get a minimal shell. */
export function LegalShell() {
  const { user, loading } = useAuth();
  if (loading) return <div role="status" className="flex min-h-screen items-center justify-center bg-ink-950 text-sm text-slate-400">Loading…</div>;
  return user ? <AppLayout /> : <PublicLayout />;
}
