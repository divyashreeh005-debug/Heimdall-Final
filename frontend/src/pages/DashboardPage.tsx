import { useEffect, useState } from "react";
import { fetchSystemHealth, fetchSystemReadiness } from "../api/client";
import { ApiClientError, SystemHealth, SystemReadiness } from "../api/types";
import { Badge } from "../components/ui/Badge";
import { Card } from "../components/ui/Card";
import { StatusDot } from "../components/ui/StatusDot";
import { Server, Database, AlertCircle, RefreshCw, Layers } from "lucide-react";

type LoadState = "loading" | "success" | "error" | "empty";

export function DashboardPage() {
  const [state, setState] = useState<LoadState>("loading");
  const [health, setHealth] = useState<SystemHealth | null>(null);
  const [readiness, setReadiness] = useState<SystemReadiness | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;

    async function load() {
      setState("loading");
      setError(null);
      try {
        const [healthResponse, readinessResponse] = await Promise.all([
          fetchSystemHealth(),
          fetchSystemReadiness()
        ]);
        if (cancelled) {
          return;
        }
        if (!healthResponse.checks.length) {
          setState("empty");
          setHealth(healthResponse);
          setReadiness(readinessResponse);
          return;
        }
        setHealth(healthResponse);
        setReadiness(readinessResponse);
        setState("success");
      } catch (cause) {
        if (cancelled) {
          return;
        }
        const message =
          cause instanceof ApiClientError
            ? cause.message
            : "Unable to reach the HEIMDALL backend. Confirm PostgreSQL and the API are running.";
        setError(message);
        setState("error");
      }
    }

    void load();
    return () => {
      cancelled = true;
    };
  }, []);

  return (
    <div className="space-y-6">
      <header>
        <p className="font-mono text-xs uppercase tracking-[0.22em] text-slate-500">Runtime diagnostics</p>
        <h2 className="mt-2 text-3xl font-semibold text-white">System status</h2>
        <p className="mt-2 max-w-3xl text-sm text-slate-400">
          This dashboard reports only values returned by the backend. It does not invent pull requests, findings, or
          risk scores.
        </p>
      </header>

      {state === "loading" && (
        <div className="flex items-center gap-2 text-sm text-slate-400">
          <RefreshCw className="h-4 w-4 animate-spin text-accent" />
          <span>Loading live health from the backend…</span>
        </div>
      )}

      {state === "error" && (
        <Card
          title="Backend unavailable"
          action={<AlertCircle className="h-4 w-4 text-rose-400" />}
        >
          <p className="text-sm text-rose-300">{error}</p>
        </Card>
      )}

      {state === "empty" && (
        <Card title="No health checks">
          <p className="text-sm text-slate-300">The backend responded but returned no component checks.</p>
        </Card>
      )}

      {state === "success" && health && (
        <>
          <div className="grid gap-4 md:grid-cols-3">
            <Card
              title="Application"
              action={<Server className="h-4 w-4 text-slate-400" />}
            >
              <p className="text-2xl font-semibold text-white">{health.application}</p>
              <p className="mt-1 font-mono text-xs text-slate-400">
                v{health.version} · phase {health.phase}
              </p>
            </Card>
            <Card title="Overall status">
              <div className="flex items-center gap-2">
                <StatusDot status={health.status} />
                <span className="text-2xl font-semibold">{health.status}</span>
              </div>
            </Card>
            <Card title="Readiness">
              <div className="flex items-center gap-2">
                <StatusDot status={readiness?.status ?? "DOWN"} />
                <span className="text-2xl font-semibold">{readiness?.status ?? "UNKNOWN"}</span>
              </div>
            </Card>
          </div>

          <Card
            title="Dependency checks"
            action={<Database className="h-4 w-4 text-slate-400" />}
          >
            <ul className="space-y-3">
              {health.checks.map((check) => (
                <li
                  key={check.name}
                  className="flex items-start justify-between gap-4 border-b border-slate-800 pb-3 last:border-0"
                >
                  <div>
                    <p className="flex items-center gap-2 font-medium text-white">
                      <StatusDot status={check.status} />
                      {check.name}
                    </p>
                    <p className="mt-1 text-sm text-slate-400">{check.detail}</p>
                  </div>
                  <Badge tone={check.status === "UP" ? "success" : "danger"}>{check.status}</Badge>
                </li>
              ))}
            </ul>
          </Card>

          <Card
            title="System capabilities"
            action={<Layers className="h-4 w-4 text-slate-400" />}
          >
            <ul className="space-y-3">
              {health.upcomingCapabilities.map((capability) => {
                const isImplemented = capability.status === "implemented";
                return (
                  <li
                    key={capability.id}
                    className="flex items-start justify-between gap-4 border-b border-slate-800/60 pb-3 last:border-0"
                  >
                    <div>
                      <p className="font-medium text-white">{capability.title}</p>
                      <p className="mt-0.5 text-sm text-slate-400">{capability.description}</p>
                      <p className="mt-1 font-mono text-xs text-slate-500">
                        Phase {capability.phase} architecture
                      </p>
                    </div>
                    <Badge tone={isImplemented ? "success" : "neutral"}>
                      {capability.status.replace("_", " ")}
                    </Badge>
                  </li>
                );
              })}
            </ul>
          </Card>
        </>
      )}
    </div>
  );
}
