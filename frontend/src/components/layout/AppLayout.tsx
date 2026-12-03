import { NavLink, Outlet, useNavigate } from "react-router-dom";
import { useAuth } from "../../auth/AuthContext";
import { useTheme } from "../../context/ThemeContext";
import { Activity, Cpu, GitPullRequest, History, Moon, ShieldCheck, Scale, GitBranch, Sun } from "lucide-react";

const linkClass = ({ isActive }: { isActive: boolean }) =>
  `group flex items-center gap-3 border-l-2 px-3 py-2.5 text-sm transition-colors ${
    isActive
      ? "border-accent bg-ink-800 text-white"
      : "border-transparent text-slate-400 hover:bg-ink-800/70 hover:text-slate-100"
  }`;

export function AppLayout() {
  const { user, signOut } = useAuth();
  const { theme, toggleTheme } = useTheme();
  const navigate = useNavigate();
  async function handleSignOut() { await signOut(); navigate("/login", { replace: true }); }
  return (
    <div className="min-h-screen bg-white text-slate-900 dark:bg-ink-950 dark:text-slate-100 md:grid md:grid-cols-[15rem_minmax(0,1fr)]">
      <aside className="flex min-h-screen flex-col border-b border-slate-800 bg-ink-900 md:sticky md:top-0 md:h-screen md:border-b-0 md:border-r">
        <div className="border-b border-slate-800 px-5 py-6">
          <div className="flex items-center gap-3">
            <img src="/favicon.svg" alt="" className="h-8 w-8" />
            <div>
              <p className="font-mono text-xs font-medium tracking-[0.2em] text-accent">HEIMDALL</p>
              <p className="mt-0.5 text-xs text-slate-400">Pull request review</p>
            </div>
          </div>
        </div>

        <nav aria-label="Primary navigation" className="flex-1 px-3 py-5">
          <p className="mb-2 px-3 font-mono text-[10px] uppercase tracking-[0.18em] text-slate-500">Workspace</p>
          <div className="space-y-1">
            <NavLink to="/github" className={linkClass}>
              <GitBranch className="h-4 w-4" strokeWidth={1.8} />
              <span>GitHub workspace</span>
            </NavLink>
            <NavLink to="/jobs" className={linkClass}>
              <GitPullRequest className="h-4 w-4" strokeWidth={1.8} />
              <span>Review activity</span>
            </NavLink>
            <NavLink to="/history" className={linkClass}>
              <History className="h-4 w-4" strokeWidth={1.8} />
              <span>Account History</span>
            </NavLink>
            <NavLink to="/analytics" end className={linkClass}>
              <Activity className="h-4 w-4" strokeWidth={1.8} />
              <span>Analytics</span>
            </NavLink>
            <NavLink to="/analytics/verification" className={linkClass}>
              <ShieldCheck className="h-4 w-4" strokeWidth={1.8} />
              <span>Verification & Hallucinations</span>
            </NavLink>
            <NavLink to="/analytics/risk" className={linkClass}>
              <Scale className="h-4 w-4" strokeWidth={1.8} />
              <span>Risk Decisions</span>
            </NavLink>
            <NavLink to="/analytics/agents" className={linkClass}>
              <Cpu className="h-4 w-4" strokeWidth={1.8} />
              <span>Agent Performance</span>
            </NavLink>
          </div>
        </nav>

        <div className="border-t border-slate-800 px-3 py-5">
          <p className="mb-2 px-3 font-mono text-[10px] uppercase tracking-[0.18em] text-slate-500">Governance</p>
          <div className="space-y-1">
            <NavLink to="/privacy" className={linkClass}>
              <ShieldCheck className="h-4 w-4" strokeWidth={1.8} />
              <span>Privacy policy</span>
            </NavLink>
            <NavLink to="/terms" className={linkClass}>
              <Scale className="h-4 w-4" strokeWidth={1.8} />
              <span>Terms and conditions</span>
            </NavLink>
          </div>
          <div className="mt-5 border-t border-slate-800 px-3 pt-4">
            <div className="flex items-center gap-2 text-xs text-slate-400">
              <GitBranch className="h-3.5 w-3.5" />
              <span>Local development console</span>
            </div>
            <p className="mt-1 font-mono text-[10px] text-slate-600">Pre-release build</p>
          </div>
        </div>
      </aside>

      <div className="min-w-0">
        <header className="flex h-14 items-center justify-between border-b border-slate-800 bg-ink-900/70 px-5 md:px-8">
          <p className="font-mono text-[11px] uppercase tracking-[0.16em] text-slate-500">Engineering workspace</p>
          <div className="flex items-center gap-4">
            <span className="hidden text-xs text-slate-400 sm:inline">{user?.email}</span>
            <button
              type="button"
              onClick={toggleTheme}
              aria-label={`Switch to ${theme === "dark" ? "light" : "dark"} mode`}
              title={`Switch to ${theme === "dark" ? "light" : "dark"} mode`}
              className="flex h-8 w-8 items-center justify-center rounded-lg border border-slate-700 bg-ink-800 text-slate-300 transition-colors hover:border-accent hover:text-white"
            >
              {theme === "dark" ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
            </button>
            <button onClick={handleSignOut} className="border border-slate-700 px-3 py-1.5 text-xs text-slate-300 hover:border-accent hover:text-white">Sign out</button>
            <span className="border border-amber-700/50 px-2 py-1 font-mono text-[10px] uppercase tracking-wider text-amber-300">Pre-release</span>
          </div>
        </header>
        <main className="mx-auto w-full max-w-[1440px] px-5 py-7 md:px-8 md:py-9">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
