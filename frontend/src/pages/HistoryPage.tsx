import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { History, RefreshCw } from "lucide-react";
import { fetchReviewHistory, ReviewHistoryItem } from "../api/client";
import { Badge } from "../components/ui/Badge";

function verdictTone(decision: string | null): "success" | "warning" | "danger" | "neutral" {
  switch (decision) {
    case "MERGE":
      return "success";
    case "REVIEW":
      return "warning";
    case "BLOCK":
      return "danger";
    default:
      return "neutral";
  }
}

function jobStatusTone(status: string): "success" | "warning" | "danger" | "neutral" {
  switch (status) {
    case "COMPLETED":
      return "success";
    case "FAILED":
      return "danger";
    case "IN_PROGRESS":
    case "QUEUED":
      return "warning";
    default:
      return "neutral";
  }
}

export function HistoryPage() {
  const [rows, setRows] = useState<ReviewHistoryItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = () => {
    setLoading(true);
    setError(null);
    fetchReviewHistory()
      .then(setRows)
      .catch((err) => setError(err instanceof Error ? err.message : "Failed to load account review history"))
      .finally(() => setLoading(false));
  };

  useEffect(() => {
    load();
  }, []);

  return (
    <section className="space-y-6">
      <header className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <p className="font-mono text-xs uppercase tracking-[0.22em] text-slate-500">Audit Trail</p>
          <h2 className="mt-2 flex items-center gap-3 text-3xl font-semibold text-white">
            <History className="h-6 w-6 text-accent" /> Account History
          </h2>
        </div>
        <button
          onClick={load}
          disabled={loading}
          className="inline-flex items-center gap-2 rounded-lg border border-slate-700 bg-ink-800 px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-accent disabled:opacity-50"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          <span>Refresh</span>
        </button>
      </header>

      {error && (
        <div className="border border-rose-900/50 bg-rose-950/30 p-4 text-sm text-rose-300">
          {error}
        </div>
      )}

      {loading ? (
        <div className="flex h-48 items-center justify-center border border-slate-800 bg-ink-900 text-sm text-slate-400">
          <RefreshCw className="mr-2 h-4 w-4 animate-spin" /> Loading review history...
        </div>
      ) : rows.length === 0 ? (
        <div className="border border-slate-800 bg-ink-900 p-8 text-center text-sm text-slate-400">
          No review jobs found for your connected repositories yet.
        </div>
      ) : (
        <div className="overflow-x-auto border border-slate-800 bg-ink-900">
          <table className="w-full text-left text-sm">
            <thead className="border-b border-slate-800 bg-ink-950/60 font-mono text-xs uppercase tracking-wider text-slate-400">
              <tr>
                <th className="px-4 py-3">Repo / PR</th>
                <th className="px-4 py-3">Title</th>
                <th className="px-4 py-3">Verdict</th>
                <th className="px-4 py-3">Date</th>
                <th className="px-4 py-3">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-800">
              {rows.map((item) => (
                <tr key={item.jobId} className="hover:bg-ink-800/50 transition-colors">
                  <td className="px-4 py-3 font-mono text-xs text-slate-200 whitespace-nowrap">
                    <Link to={`/jobs/${item.jobId}`} className="text-accent hover:underline">
                      {item.repositoryFullName} #{item.prNumber}
                    </Link>
                  </td>
                  <td className="px-4 py-3 text-slate-200 max-w-md truncate">
                    <Link to={`/jobs/${item.jobId}`} className="hover:text-white">
                      {item.prTitle}
                    </Link>
                  </td>
                  <td className="px-4 py-3 whitespace-nowrap">
                    <Badge tone={verdictTone(item.riskDecision)}>
                      {item.riskDecision ?? "PENDING"}
                    </Badge>
                  </td>
                  <td className="px-4 py-3 font-mono text-xs text-slate-400 whitespace-nowrap">
                    {new Date(item.createdAt).toLocaleString()}
                  </td>
                  <td className="px-4 py-3 whitespace-nowrap">
                    <Badge tone={jobStatusTone(item.status)}>{item.status}</Badge>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
