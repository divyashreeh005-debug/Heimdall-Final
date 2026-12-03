import { useEffect, useState } from "react";
import { fetchAnalyticsSummary, AnalyticsSummary } from "../api/client";
import { Card } from "../components/ui/Card";
import { PieChart, Pie, Cell, Tooltip, ResponsiveContainer, BarChart, Bar, XAxis, YAxis } from "recharts";
import { RefreshCw, ShieldCheck } from "lucide-react";

const COLORS = ["#10b981", "#f59e0b", "#ef4444"]; // Green, Yellow, Red

export function VerificationAnalyticsPage() {
  const [data, setData] = useState<AnalyticsSummary | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    fetchAnalyticsSummary()
      .then(setData)
      .catch((err) => {
        console.error(err);
        setError(err instanceof Error ? err.message : "Failed to load verification analytics");
      })
      .finally(() => setLoading(false));
  }, []);

  if (loading) {
    return (
      <div className="flex h-64 items-center justify-center text-slate-400">
        <RefreshCw className="mr-2 h-5 w-5 animate-spin" /> Loading verification analytics...
      </div>
    );
  }

  if (error || !data) {
    return (
      <div className="border border-rose-900/50 bg-rose-950/30 p-6 text-sm text-rose-300">
        {error ?? "Unable to load verification analytics."}
      </div>
    );
  }

  const verificationData = [
    { name: "Verified", value: data.verifiedFindings },
    { name: "Unverified", value: data.unverifiedFindings },
    { name: "Rejected (Hallucinations)", value: data.rejectedFindings },
  ];

  const nonZeroVerificationData = verificationData.filter((item) => item.value > 0);

  return (
    <div className="space-y-6">
      <header>
        <p className="font-mono text-xs uppercase tracking-[0.22em] text-slate-500">Verification Metrics</p>
        <h2 className="mt-2 flex items-center gap-3 text-3xl font-semibold text-white">
          <ShieldCheck className="h-8 w-8 text-accent" /> Verification & Hallucination
        </h2>
        <p className="mt-2 text-slate-400">
          Measuring the gap between AI suggestions and deterministic evidence.
        </p>
      </header>

      <div className="grid gap-4 md:grid-cols-2">
        <div className="rounded-xl border border-rose-900/50 bg-rose-950/20 p-5">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-rose-400">AI Hallucination Rate</h3>
          <p className="mt-2 text-4xl font-bold text-white">{data.hallucinationRate.toFixed(1)}%</p>
          <p className="mt-2 text-sm text-slate-400">
            Findings rejected due to fake files, bad line numbers, or missing evidence.
          </p>
        </div>
        <div className="rounded-xl border border-emerald-900/50 bg-emerald-950/20 p-5">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-emerald-400">Evidence Confidence</h3>
          <p className="mt-2 text-4xl font-bold text-white">
            {data.totalFindings > 0 ? Math.round((data.verifiedFindings / data.totalFindings) * 100) : 0}%
          </p>
          <p className="mt-2 text-sm text-slate-400">
            Findings supported by deterministic verification rules.
          </p>
        </div>
      </div>

      <div className="grid gap-4 md:grid-cols-2">
        <Card title="Verification Status Breakdown">
          <div className="mt-4 h-64">
            {nonZeroVerificationData.length === 0 ? (
              <div className="flex h-full items-center justify-center text-sm text-slate-500">
                No verified findings recorded yet.
              </div>
            ) : (
              <ResponsiveContainer width="100%" height="100%">
                <PieChart>
                  <Pie
                    data={verificationData}
                    dataKey="value"
                    nameKey="name"
                    cx="50%"
                    cy="50%"
                    innerRadius={60}
                    outerRadius={80}
                    paddingAngle={5}
                  >
                    {verificationData.map((_, index) => (
                      <Cell key={index} fill={COLORS[index % COLORS.length]} />
                    ))}
                  </Pie>
                  <Tooltip contentStyle={{ backgroundColor: "#0f172a", borderColor: "#334155" }} />
                </PieChart>
              </ResponsiveContainer>
            )}
          </div>
        </Card>

        <Card title="AI vs. Evidence">
          <div className="mt-4 h-64">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={[
                  { name: "AI Suggested", count: data.totalFindings },
                  { name: "Evidence Verified", count: data.verifiedFindings },
                  { name: "Hallucinations Rejected", count: data.rejectedFindings },
                ]}
              >
                <XAxis dataKey="name" stroke="#94a3b8" fontSize={12} />
                <YAxis stroke="#94a3b8" fontSize={12} />
                <Tooltip contentStyle={{ backgroundColor: "#0f172a", borderColor: "#334155" }} />
                <Bar dataKey="count" fill="#3b82f6" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Card>
      </div>
    </div>
  );
}
