import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { fetchConnectedRepositories, fetchReviewJobs } from "../api/client";
import { ApiClientError, ConnectedRepository, ReviewJob } from "../api/types";
import { Badge } from "../components/ui/Badge";
import { Card } from "../components/ui/Card";
import { GitPullRequest, GitBranch, AlertCircle, RefreshCw, ArrowRight } from "lucide-react";

type LoadState = "loading" | "success" | "error";

export function JobsPage() {
  const [state, setState] = useState<LoadState>("loading");
  const [jobs, setJobs] = useState<ReviewJob[]>([]);
  const [repositories, setRepositories] = useState<ConnectedRepository[]>([]);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;

    async function load() {
      setState("loading");
      setError(null);
      try {
        const [jobsResponse, reposResponse] = await Promise.all([
          fetchReviewJobs(),
          fetchConnectedRepositories()
        ]);
        if (cancelled) {
          return;
        }
        setJobs(jobsResponse);
        setRepositories(reposResponse);
        setState("success");
      } catch (cause) {
        if (cancelled) {
          return;
        }
        const message =
          cause instanceof ApiClientError
            ? cause.message
            : "Unable to load review jobs. Confirm backend is running.";
        setError(message);
        setState("error");
      }
    }

    void load();
    return () => {
      cancelled = true;
    };
  }, []);

  const jobBadgeTone = (status: ReviewJob["status"]) => {
    switch (status) {
      case "COMPLETED":
        return "success";
      case "FAILED":
        return "danger";
      case "IN_PROGRESS":
        return "warning";
      default:
        return "neutral";
    }
  };

  return (
    <div className="space-y-6">
      <header>
        <p className="font-mono text-xs uppercase tracking-[0.22em] text-slate-500">Pull request activity</p>
        <h2 className="mt-2 text-3xl font-semibold text-white">Review activity</h2>
        <p className="mt-2 max-w-3xl text-sm text-slate-400">
          Real pull request webhook deliveries received and ingested by HEIMDALL. This console never fabricates sample
          repositories or synthetic review activity.
        </p>
      </header>

      {state === "loading" && (
        <div className="flex items-center gap-2 text-sm text-slate-400">
          <RefreshCw className="h-4 w-4 animate-spin text-accent" />
          <span>Loading jobs and repository connections…</span>
        </div>
      )}

      {state === "error" && (
        <Card title="Failed to load jobs" action={<AlertCircle className="h-4 w-4 text-rose-400" />}>
          <p className="text-sm text-rose-300">{error}</p>
        </Card>
      )}

      {state === "success" && (
        <>
          {/* Connected Repositories Section */}
          <Card
            title="Connected repositories"
            action={
              <Badge tone={repositories.length > 0 ? "success" : "neutral"}>
                {repositories.length} {repositories.length === 1 ? "repository" : "repositories"}
              </Badge>
            }
          >
            {repositories.length === 0 ? (
              <div className="rounded-lg border border-dashed border-slate-800 p-6 text-center">
                <GitBranch className="mx-auto h-6 w-6 text-slate-600 mb-2" />
                <p className="text-sm font-medium text-slate-300">No repositories connected</p>
                <p className="mt-1 text-xs text-slate-500 max-w-lg mx-auto">
                  Install your GitHub App on a repository and configure webhook deliveries to{" "}
                  <code className="font-mono text-slate-400">/api/v1/webhooks/github</code> to start receiving pull
                  requests.
                </p>
              </div>
            ) : (
              <div className="divide-y divide-slate-800">
                {repositories.map((repo) => (
                  <div key={repo.id} className="py-3 first:pt-0 last:pb-0 flex items-center justify-between">
                    <div>
                      <p className="font-mono text-sm font-medium text-white">{repo.fullName}</p>
                      <p className="text-xs text-slate-400 mt-0.5">
                        Branch: <span className="font-mono">{repo.defaultBranch}</span> · Installation ID:{" "}
                        <span className="font-mono">{repo.installationId}</span>
                      </p>
                    </div>
                    <Badge tone="neutral">Connected</Badge>
                  </div>
                ))}
              </div>
            )}
          </Card>

          {/* Ingested Review Jobs Section */}
          <Card
            title="Ingestion jobs"
            action={
              <Badge tone={jobs.length > 0 ? "neutral" : "neutral"}>
                {jobs.length} {jobs.length === 1 ? "job" : "jobs"}
              </Badge>
            }
          >
            {jobs.length === 0 ? (
              <div className="rounded-lg border border-dashed border-slate-800 p-6 text-center">
                <GitPullRequest className="mx-auto h-6 w-6 text-slate-600 mb-2" />
                <p className="text-sm font-medium text-slate-300">No review jobs recorded</p>
                <p className="mt-1 text-xs text-slate-500 max-w-lg mx-auto">
                  When pull requests are opened or synchronized in connected repositories, asynchronous ingestion jobs
                  will be listed here with truthful status and diff metrics.
                </p>
              </div>
            ) : (
              <div className="divide-y divide-slate-800">
                {jobs.map((job) => (
                  <div key={job.id} className="py-3.5 first:pt-0 last:pb-0 space-y-1.5">
                    <div className="flex items-start justify-between gap-4">
                      <div>
                        <div className="flex items-center gap-2">
                          <GitPullRequest className="h-4 w-4 text-accent" />
                          <span className="font-medium text-white">
                            {job.repositoryFullName} #{job.prNumber}
                          </span>
                          <span className="text-xs text-slate-500">· {job.triggerEvent}</span>
                        </div>
                        <p className="mt-1 font-mono text-xs text-slate-400">
                          commit {job.headSha.substring(0, 8)} · base {job.baseSha.substring(0, 8)}
                        </p>
                      </div>
                      <Badge tone={jobBadgeTone(job.status)}>{job.status}</Badge>
                    </div>

                    <div className="flex items-center gap-4 text-xs text-slate-500 font-mono">
                      <span>Attempts: {job.attemptCount}</span>
                      {job.diffSizeBytes !== null && (
                        <span>
                          Diff: {(job.diffSizeBytes / 1024).toFixed(1)} KB
                          {job.diffTruncated && " (truncated)"}
                        </span>
                      )}
                      <span>Created: {new Date(job.createdAt).toLocaleTimeString()}</span>
                    </div>

                    {job.errorMessage && (
                      <div className="rounded bg-rose-950/30 border border-rose-900/40 p-2 text-xs text-rose-300">
                        {job.errorMessage}
                      </div>
                    )}

                    <div className="pt-1">
                      <Link
                        to={`/jobs/${job.id}`}
                        className="inline-flex items-center gap-1.5 text-xs font-medium text-accent hover:underline transition-colors"
                      >
                        <span>Inspect review & findings</span>
                        <ArrowRight className="h-3 w-3" />
                      </Link>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>
        </>
      )}
    </div>
  );
}
