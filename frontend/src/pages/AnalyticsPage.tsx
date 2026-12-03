import { useEffect, useState } from "react";
import { fetchAnalyticsSummary, AnalyticsSummary } from "../api/client";
import { Card } from "../components/ui/Card";
import {
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  ResponsiveContainer,
  PieChart,
  Pie,
  Cell,
  LineChart,
  Line,
} from "recharts";
import { RefreshCw, Activity } from "lucide-react";

const COLORS = ["#ef4444", "#f59e0b", "#3b82f6", "#10b981", "#6b7280"];

export function AnalyticsPage() {
  const [data, setData] = useState<AnalyticsSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    fetchAnalyticsSummary()
      .then(setData)
      .catch((err) => {
        console.error(err);
        setError(err instanceof Error ? err.message : "Failed to load analytics");
      })
      .finally(() => setLoading(false));
  }, []);

  if (loading) {
    return (
      <div className="flex h-64 items-center justify-center text-slate-400">
        <RefreshCw className="mr-2 h-5 w-5 animate-spin" /> Loading analytics...
      </div>
    );
  }

  if (error || !data) {
    return (
      <div className="border border-rose-900/50 bg-rose-950/30 p-6 text-sm text-rose-300">
        {error ?? "Unable to load analytics data."}
      </div>
    );
  }

  const severityData = Object.entries(data.findingsBySeverity).map(([name, value]) => ({ name, value }));
  const agentData = Object.entries(data.findingsByAgent).map(([name, value]) => ({ name, value }));

  return (
    <div className="space-y-6">
      <header>
        <p className="font-mono text-xs uppercase tracking-[0.22em] text-slate-500">Insights</p>
        <h2 className="mt-2 flex items-center gap-3 text-3xl font-semibold text-white">
          <Activity className="h-6 w-6 text-accent" /> Analytics Dashboard
        </h2>
      </header>

      <div className="grid gap-4 md:grid-cols-3">
        <div className="rounded-xl border border-teal-900/50 bg-teal-950/20 p-5">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-accent">Total Reviews</h3>
          <p className="mt-2 text-4xl font-bold text-white">{data.totalJobs}</p>
        </div>
        <div className="rounded-xl border border-emerald-900/50 bg-emerald-950/20 p-5">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-emerald-400">Completion Rate</h3>
          <p className="mt-2 text-4xl font-bold text-emerald-300">
            {data.totalJobs > 0 ? Math.round((data.completedJobs / data.totalJobs) * 100) : 0}%
          </p>
        </div>
        <div className="rounded-xl border border-cyan-900/50 bg-cyan-950/20 p-5">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-cyan-400">Avg. Review Time</h3>
          <p className="mt-2 text-4xl font-bold text-white">{(data.averageDurationMs / 1000).toFixed(1)}s</p>
        </div>
      </div>

      <div className="grid gap-4 md:grid-cols-2">
        <Card title="Findings by Severity">
          <div className="mt-4 h-64">
            {severityData.length === 0 ? (
              <div className="flex h-full items-center justify-center text-sm text-slate-500">
                No severity findings recorded yet.
              </div>
            ) : (
              <ResponsiveContainer width="100%" height="100%">
                <PieChart>
                  <Pie data={severityData} dataKey="value" nameKey="name" cx="50%" cy="50%" outerRadius={80} label>
                    {severityData.map((_, index) => (
                      <Cell key={index} fill={COLORS[index % COLORS.length]} />
                    ))}
                  </Pie>
                  <Tooltip contentStyle={{ backgroundColor: "#0f172a", borderColor: "#334155" }} />
                </PieChart>
              </ResponsiveContainer>
            )}
          </div>
        </Card>

        <Card title="Findings by Agent">
          <div className="mt-4 h-64">
            {agentData.length === 0 ? (
              <div className="flex h-full items-center justify-center text-sm text-slate-500">
                No agent findings recorded yet.
              </div>
            ) : (
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={agentData}>
                  <XAxis dataKey="name" stroke="#94a3b8" fontSize={12} />
                  <YAxis stroke="#94a3b8" fontSize={12} />
                  <Tooltip contentStyle={{ backgroundColor: "#0f172a", borderColor: "#334155" }} />
                  <Bar dataKey="value" fill="#3b82f6" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            )}
          </div>
        </Card>
      </div>

      <Card title="Review Activity (Last 7 Days)">
        <div className="mt-4 h-72">
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={data.activityHistory}>
              <XAxis dataKey="date" stroke="#94a3b8" fontSize={12} />
              <YAxis stroke="#94a3b8" fontSize={12} />
              <Tooltip contentStyle={{ backgroundColor: "#0f172a", borderColor: "#334155" }} />
              <Line type="monotone" dataKey="jobsCreated" stroke="#3b82f6" strokeWidth={2} name="Jobs Created" />
              <Line type="monotone" dataKey="findingsCount" stroke="#ef4444" strokeWidth={2} name="Findings" />
            </LineChart>
          </ResponsiveContainer>
        </div>
      </Card>
    </div>
  );
}
