import { Navigate, Outlet, useLocation } from "react-router-dom";
import { useAuth } from "../../auth/AuthContext";

export function RequireAuth() {
  const { user, loading, sessionExpired } = useAuth();
  const location = useLocation();
  if (loading) return <div role="status" className="flex min-h-screen items-center justify-center bg-ink-950 text-sm text-slate-400">Checking session…</div>;
  if (!user) {
    return <Navigate to={sessionExpired ? "/login?reason=session_expired" : "/login"} replace state={{ from: `${location.pathname}${location.search}` }} />;
  }
  return <Outlet />;
}
