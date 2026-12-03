import { useEffect, useState } from "react";
import { fetchAnalyticsSummary, AnalyticsSummary } from "../api/client";
import { Card } from "../components/ui/Card";
import { PieChart, Pie, Cell, Tooltip, ResponsiveContainer, Legend } from "recharts";
import { RefreshCw, Scale } from "lucide-react";

const DECISION_COLORS: Record<string, string> = {
  MERGE: "#10b981",
  REVIEW: "#f59e0b",
  BLOCK: "#ef4444",
};

export function RiskDecisionPage() {
  const [data, setData] = useState<AnalyticsSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    fetchAnalyticsSummary()
      .then(setData)
      .catch((err) => {
        console.error(err);
        setError(err instanceof Error ? err.message : "Failed to load risk decision analytics");
      })
      .finally(() => setLoading(false));
  }, []);

  if (loading) {
    return (
      <div className="flex h-64 items-center justify-center text-slate-400">
        <RefreshCw className="mr-2 h-5 w-5 animate-spin" /> Loading risk decisions...
      </div>
    );
  }

  if (error || !data) {
    return (
      <div className="border border-rose-900/50 bg-rose-950/30 p-6 text-sm text-rose-300">
        {error ?? "Unable to load risk decision analytics."}
      </div>
    );
  }

  const mergeCount = data.riskDecisions?.MERGE ?? 0;
  const reviewCount = data.riskDecisions?.REVIEW ?? 0;
  const blockCount = data.riskDecisions?.BLOCK ?? 0;
  const totalDecisions = mergeCount + reviewCount + blockCount;

  const chartData = [
    { name: "MERGE", value: mergeCount },
    { name: "REVIEW", value: reviewCount },
    { name: "BLOCK", value: blockCount },
  ].filter((d) => d.value > 0);

  return (
    <div className="space-y-6">
      <header>
        <p className="font-mono text-xs uppercase tracking-[0.22em] text-slate-500">Risk Engine</p>
        <h2 className="mt-2 flex items-center gap-3 text-3xl font-semibold text-white">
          <Scale className="h-7 w-7 text-accent" /> Risk Decisions
        </h2>
        <p className="mt-2 text-slate-400">
          Deterministic merge, review, and block verdicts derived from verified review evidence.
        </p>
      </header>

      <div className="grid gap-4 md:grid-cols-3">
        <div className="rounded-xl border border-emerald-900/50 bg-emerald-950/20 p-5">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-emerald-400">Merge Verdicts</h3>
          <p className="mt-2 text-4xl font-bold text-white">{mergeCount}</p>
        </div>
        <div className="rounded-xl border border-amber-900/50 bg-amber-950/20 p-5">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-amber-400">Review Verdicts</h3>
          <p className="mt-2 text-4xl font-bold text-white">{reviewCount}</p>
        </div>
        <div className="rounded-xl border border-rose-900/50 bg-rose-950/20 p-5">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-rose-400">Block Verdicts</h3>
          <p className="mt-2 text-4xl font-bold text-white">{blockCount}</p>
        </div>
      </div>

      <Card title="Decision Distribution (MERGE / REVIEW / BLOCK)">
        <div className="mt-4 h-72">
          {totalDecisions === 0 ? (
            <div className="flex h-full items-center justify-center text-sm text-slate-500">
              No risk assessments recorded yet.
            </div>
          ) : (
            <ResponsiveContainer width="100%" height="100%">
              <PieChart>
                <Pie
                  data={chartData}
                  dataKey="value"
                  nameKey="name"
                  cx="50%"
                  cy="50%"
                  innerRadius={65}
                  outerRadius={95}
                  paddingAngle={4}
                  label
                >
                  {chartData.map((entry) => (
                    <Cell key={entry.name} fill={DECISION_COLORS[entry.name] ?? "#64748b"} />
                  ))}
                </Pie>
                <Tooltip contentStyle={{ backgroundColor: "#0f172a", borderColor: "#334155" }} />
                <Legend />
              </PieChart>
            </ResponsiveContainer>
          )}
        </div>
      </Card>
    </div>
  );
}
