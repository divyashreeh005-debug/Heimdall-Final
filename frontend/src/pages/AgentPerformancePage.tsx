import { useEffect, useState } from "react";
import { fetchAnalyticsSummary, AnalyticsSummary } from "../api/client";
import { Card } from "../components/ui/Card";
import { BarChart, Bar, XAxis, YAxis, Tooltip, ResponsiveContainer } from "recharts";
import { Cpu, RefreshCw } from "lucide-react";

const AGENT_LABELS: Record<string, string> = {
  BUG: "Bug Detection",
  SECURITY: "Security Review",
  TEST_ADEQUACY: "Test Adequacy",
  IMPACT: "Impact Analysis",
};

export function AgentPerformancePage() {
  const [data, setData] = useState<AnalyticsSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    fetchAnalyticsSummary()
      .then(setData)
      .catch((err) => {
        console.error(err);
        setError(err instanceof Error ? err.message : "Failed to load agent performance analytics");
      })
      .finally(() => setLoading(false));
  }, []);

  if (loading) {
    return (
      <div className="flex h-64 items-center justify-center text-slate-400">
        <RefreshCw className="mr-2 h-5 w-5 animate-spin" /> Loading agent performance...
      </div>
    );
  }

  if (error || !data) {
    return (
      <div className="border border-rose-900/50 bg-rose-950/30 p-6 text-sm text-rose-300">
        {error ?? "Unable to load agent performance analytics."}
      </div>
    );
  }

  const rows = Object.entries(data.agentPerformance ?? {}).map(([agentType, metrics]) => ({
    agentType,
    name: AGENT_LABELS[agentType] ?? agentType,
    totalRuns: metrics.totalRuns,
    successRuns: metrics.successRuns,
    successRate: metrics.totalRuns > 0 ? Math.round((metrics.successRuns / metrics.totalRuns) * 100) : 0,
    avgDurationSec: Number((metrics.avgDurationMs / 1000).toFixed(2)),
    avgDurationMs: Math.round(metrics.avgDurationMs),
  }));

  return (
    <div className="space-y-6">
      <header>
        <p className="font-mono text-xs uppercase tracking-[0.22em] text-slate-500">Execution Telemetry</p>
        <h2 className="mt-2 flex items-center gap-3 text-3xl font-semibold text-white">
          <Cpu className="h-7 w-7 text-accent" /> Agent Performance
        </h2>
        <p className="mt-2 text-slate-400">
          Average inference latency and execution reliability across specialized review agents.
        </p>
      </header>

      <Card title="Average Agent Latency (seconds)">
        <div className="mt-4 h-72">
          {rows.length === 0 ? (
            <div className="flex h-full items-center justify-center text-sm text-slate-500">
              No agent executions recorded yet.
            </div>
          ) : (
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={rows}>
                <XAxis dataKey="name" stroke="#94a3b8" fontSize={12} />
                <YAxis stroke="#94a3b8" fontSize={12} unit="s" />
                <Tooltip contentStyle={{ backgroundColor: "#0f172a", borderColor: "#334155" }} />
                <Bar dataKey="avgDurationSec" name="Avg Duration (s)" fill="#3ee0c3" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          )}
        </div>
      </Card>

      {rows.length > 0 && (
        <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-4">
          {rows.map((row) => {
            const cardTone =
              row.successRate === 100
                ? "border-emerald-900/50 bg-emerald-950/20"
                : row.successRate > 0
                  ? "border-amber-900/50 bg-amber-950/20"
                  : "border-rose-900/50 bg-rose-950/20";
            const labelTone =
              row.successRate === 100
                ? "text-emerald-400"
                : row.successRate > 0
                  ? "text-amber-400"
                  : "text-rose-400";
            return (
              <div key={row.agentType} className={`rounded-xl border p-5 ${cardTone}`}>
                <h3 className={`text-xs font-semibold uppercase tracking-wider ${labelTone}`}>{row.name}</h3>
                <p className="mt-2 text-3xl font-bold text-white">{row.avgDurationSec.toFixed(1)}s</p>
                <p className="mt-1 font-mono text-xs text-slate-400">
                  {row.successRuns}/{row.totalRuns} succeeded ({row.successRate}%)
                </p>
              </div>
            );
          })}
        </div>
      )}
    </div>
  );
}
