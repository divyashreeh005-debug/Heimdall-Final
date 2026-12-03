import { useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { fetchReviewResult, fetchRiskAssessmentHistory, retryReviewJob } from "../api/client";
import {
  ApiClientError,
  FindingSeverity,
  ReviewFinding,
  ReviewResult,
  ReviewStatus,
  RiskAssessment,
} from "../api/types";
import { Badge } from "../components/ui/Badge";
import { Card } from "../components/ui/Card";
import {
  AlertCircle,
  AlertTriangle,
  ArrowLeft,
  Bot,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Clock,
  ExternalLink,
  FileCode,
  Filter,
  GitCommit,
  GitPullRequest,
  History,
  RefreshCw,
  Shield,
  ShieldAlert,
  ShieldCheck,
  Terminal,
} from "lucide-react";

type LoadState = "loading" | "success" | "error" | "not_found";

interface RuleExplanation {
  title: string;
  category: "BLOCK" | "REVIEW" | "MERGE";
  description: string;
}

const RULE_EXPLANATIONS: Record<string, RuleExplanation> = {
  RULE_BLOCK_STALE_COMMIT: {
    title: "Stale Commit SHA Guard",
    category: "BLOCK",
    description: "The evaluated commit does not match the active PR head commit. Review is stale; merge is blocked until re-evaluated against PR head.",
  },
  RULE_BLOCK_STALE_FINDING_VERIFICATION: {
    title: "Stale Finding Verification Guard",
    category: "BLOCK",
    description: "A candidate finding's verification was executed against a different commit SHA than the review job head. Re-verification required.",
  },
  RULE_BLOCK_VERIFIED_CRITICAL: {
    title: "Verified Critical Defect Guard",
    category: "BLOCK",
    description: "At least one critical defect has been independently verified in repository pull request changes.",
  },
  RULE_BLOCK_VERIFIED_SECURITY: {
    title: "Verified Security Vulnerability Guard",
    category: "BLOCK",
    description: "At least one high-severity security vulnerability has been verified in repository pull request changes.",
  },
  RULE_REVIEW_VERIFIED_DEFECT: {
    title: "Verified Non-Blocking Defect",
    category: "REVIEW",
    description: "Verified defects of medium or non-security high severity detected. Engineering review required prior to merge.",
  },
  RULE_REVIEW_UNVERIFIED_HIGH_RISK: {
    title: "Unverified High-Risk Candidate",
    category: "REVIEW",
    description: "Critical or high-severity candidate findings could not be verified automatically. Human inspection required.",
  },
  RULE_REVIEW_UNVERIFIED_MEDIUM_RISK: {
    title: "Unverified Medium-Risk Candidate",
    category: "REVIEW",
    description: "Medium-severity candidate findings pending verification. Engineering review recommended.",
  },
  RULE_REVIEW_UNVERIFIED_LOW_RISK: {
    title: "Unverified Low-Risk Candidate (Fail-Closed)",
    category: "REVIEW",
    description: "Low-severity candidate finding detected without verification confirmation. Fails closed to engineering review.",
  },
  RULE_REVIEW_MISSING_VERIFICATION: {
    title: "Missing Finding Verification (Fail-Closed)",
    category: "REVIEW",
    description: "One or more findings lack verification records. Fails closed to engineering review.",
  },
  RULE_REVIEW_INVALID_SEVERITY: {
    title: "Invalid Severity (Fail-Closed)",
    category: "REVIEW",
    description: "Finding severity is missing or invalid. Integrity check failed; engineering review required.",
  },
  RULE_REVIEW_CONTEXT_TRUNCATED: {
    title: "Context Completeness Guard",
    category: "REVIEW",
    description: "Repository context was missing or truncated. Complete verification coverage cannot be guaranteed.",
  },
  RULE_REVIEW_AGENT_INCOMPLETE: {
    title: "Agent Execution Integrity Guard",
    category: "REVIEW",
    description: "One or more required agents failed, timed out, or reported inconsistent findings count.",
  },
  RULE_MERGE_CLEAN_VERIFIED: {
    title: "Clean Verified Pull Request",
    category: "MERGE",
    description: "All required review agents completed successfully, context is complete, and no blocking or unverified issues were detected.",
  },
};

export function ReviewDetailPage() {
  const { jobId } = useParams<{ jobId: string }>();

  const [state, setState] = useState<LoadState>("loading");
  const [result, setResult] = useState<ReviewResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [isRefreshing, setIsRefreshing] = useState(false);
  const [isRetrying, setIsRetrying] = useState(false);

  const [severityFilter, setSeverityFilter] = useState<string>("ALL");
  const [agentFilter, setAgentFilter] = useState<string>("ALL");
  const [fileFilter, setFileFilter] = useState<string>("ALL");

  const [riskHistory, setRiskHistory] = useState<RiskAssessment[]>([]);
  const [showRiskHistory, setShowRiskHistory] = useState(false);
  const [isLoadingHistory, setIsLoadingHistory] = useState(false);
  const [selectedHistoricalAssessment, setSelectedHistoricalAssessment] =
    useState<RiskAssessment | null>(null);
  const [expandedRules, setExpandedRules] = useState<Record<string, boolean>>({});

  const getAgentName = (type: string) => {
    switch (type) {
      case "BUG": return "Bug Detection Agent";
      case "SECURITY": return "Security Review Agent";
      case "TEST_ADEQUACY": return "Test Adequacy Agent";
      case "IMPACT": return "Impact Analysis Agent";
      default: return type;
    }
  };

  const toggleRuleExpand = (ruleId: string) => {
    setExpandedRules((prev) => ({ ...prev, [ruleId]: !prev[ruleId] }));
  };

  const toggleRiskHistory = async () => {
    if (!showRiskHistory && riskHistory.length === 0 && jobId) {
      setIsLoadingHistory(true);
      try {
        const history = await fetchRiskAssessmentHistory(jobId);
        setRiskHistory(history);
      } catch (err) {
        console.error("Failed to load risk assessment history", err);
      } finally {
        setIsLoadingHistory(false);
      }
    }
    setShowRiskHistory((prev) => !prev);
  };

  const loadData = async (background = false) => {
    if (!jobId) {
      setError("No review job ID provided in route");
      setState("error");
      return;
    }

    if (background) {
      setIsRefreshing(true);
    } else {
      setState("loading");
    }
    setError(null);

    try {
      const data = await fetchReviewResult(jobId);
      setResult(data);
      setState("success");
    } catch (cause) {
      if (cause instanceof ApiClientError && cause.status === 404) {
        setState("not_found");
      } else {
        const message =
          cause instanceof ApiClientError
            ? cause.message
            : "Failed to connect to review service. Please verify backend availability.";
        setError(message);
        setState("error");
      }
    } finally {
      setIsRefreshing(false);
    }
  };

  useEffect(() => {
    void loadData(false);
  }, [jobId]);

  useEffect(() => {
    if (!result) return;
    if (result.jobStatus === "IN_PROGRESS" || result.jobStatus === "QUEUED") {
      const timer = setTimeout(() => {
        void loadData(true);
      }, 4000);
      return () => clearTimeout(timer);
    }
  }, [result]);

  const handleRetry = async () => {
    if (!result) return;
    setIsRetrying(true);
    try {
      await retryReviewJob(result.jobId);
      await loadData(false);
    } catch (err) {
      console.error("Retry failed", err);
    } finally {
      setIsRetrying(false);
    }
  };

  const severityTone = (
    severity: FindingSeverity
  ): "danger" | "warning" | "neutral" => {
    switch (severity) {
      case "CRITICAL":
      case "HIGH":
        return "danger";
      case "MEDIUM":
        return "warning";
      default:
        return "neutral";
    }
  };

  const reviewStatusTone = (status: ReviewStatus) => {
    switch (status) {
      case "COMPLETED":
        return "success";
      case "PARTIALLY_FAILED":
      case "IN_PROGRESS":
      case "QUEUED":
        return "warning";
      default:
        return "danger";
    }
  };

  const verificationStatusTone = (status: string) => {
    switch (status) {
      case "VERIFIED":
        return "success";
      case "UNVERIFIED":
        return "warning";
      case "REJECTED":
        return "danger";
      default:
        return "neutral";
    }
  };

  const filteredFindings = (result?.findings || []).filter((f: ReviewFinding) => {
    if (severityFilter !== "INFO" && f.severity === "INFO") return false;
    if (severityFilter !== "ALL" && f.severity !== severityFilter) return false;
    if (agentFilter !== "ALL" && f.agentType !== agentFilter) return false;
    if (fileFilter !== "ALL" && f.filePath !== fileFilter) return false;
    return true;
  });

  const resetFilters = () => {
    setSeverityFilter("ALL");
    setAgentFilter("ALL");
    setFileFilter("ALL");
  };

  const hasActiveFilters =
    severityFilter !== "ALL" || agentFilter !== "ALL" || fileFilter !== "ALL";

  const currentRisk = result?.riskAssessment;
  const canRetry =
    result &&
    (result.reviewStatus === "FAILED" || result.reviewStatus === "PARTIALLY_FAILED");

  return (
    <div className="space-y-6 max-w-7xl">
      <div className="flex items-center justify-between">
        <Link
          to="/jobs"
          className="inline-flex items-center gap-1.5 text-xs font-mono uppercase tracking-wider text-slate-400 hover:text-white transition-colors"
        >
          <ArrowLeft className="h-3.5 w-3.5" />
          <span>Back to review jobs</span>
        </Link>
        {result && (
          <div className="flex items-center gap-2">
            {canRetry && (
              <button
                onClick={handleRetry}
                disabled={isRetrying}
                className="inline-flex items-center gap-1.5 rounded-lg border border-accent bg-accent/10 px-3 py-1.5 text-xs font-medium text-accent hover:bg-accent/20 transition-colors disabled:opacity-50"
              >
                <RefreshCw
                  className={`h-3.5 w-3.5 ${isRetrying ? "animate-spin" : ""}`}
                />
                <span>{isRetrying ? "Re-running..." : "Re-run Review"}</span>
              </button>
            )}
            <button
              onClick={() => void loadData(true)}
              disabled={isRefreshing}
              className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-ink-800 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-ink-700 transition-colors disabled:opacity-50"
            >
              <RefreshCw
                className={`h-3.5 w-3.5 ${isRefreshing ? "animate-spin text-accent" : "text-slate-400"}`}
              />
              <span>{isRefreshing ? "Refreshing..." : "Refresh"}</span>
            </button>
          </div>
        )}
      </div>

      {state === "loading" && (
        <Card title="Review Status">
          <div className="flex flex-col items-center justify-center py-12 text-center space-y-3">
            <RefreshCw className="h-8 w-8 animate-spin text-accent" />
            <div>
              <p className="text-sm font-medium text-white">Loading review findings…</p>
              <p className="text-xs text-slate-400 mt-1">
                Querying persisted agent executions and code evidence from database.
              </p>
            </div>
          </div>
        </Card>
      )}

      {state === "not_found" && (
        <Card title="Job Not Found" action={<Badge tone="danger">404</Badge>}>
          <div className="rounded-lg border border-dashed border-slate-800 p-8 text-center space-y-3">
            <AlertCircle className="mx-auto h-8 w-8 text-rose-400" />
            <h3 className="text-base font-semibold text-white">Review job does not exist</h3>
            <p className="text-sm text-slate-400 max-w-md mx-auto">
              The review job ID <code className="font-mono text-slate-300">{jobId}</code> could not be found in the database.
              It may have been deleted, or the identifier is invalid.
            </p>
            <div className="pt-2">
              <Link
                to="/jobs"
                className="inline-flex items-center gap-1.5 rounded-lg bg-ink-700 px-4 py-2 text-xs font-medium text-white hover:bg-ink-600 transition-colors"
              >
                <span>Return to review jobs</span>
              </Link>
            </div>
          </div>
        </Card>
      )}

      {state === "error" && (
        <Card title="Review Load Error" action={<Badge tone="danger">ERROR</Badge>}>
          <div className="rounded-lg border border-rose-900/40 bg-rose-950/20 p-6 space-y-3">
            <div className="flex items-center gap-2 text-rose-300 font-medium text-sm">
              <AlertCircle className="h-5 w-5 text-rose-400 shrink-0" />
              <span>Unable to retrieve review results</span>
            </div>
            <p className="text-xs text-rose-200/80 font-mono">{error}</p>
            <div className="pt-2">
              <button
                onClick={() => void loadData(false)}
                className="inline-flex items-center gap-1.5 rounded-lg border border-slate-700 bg-ink-800 px-3 py-1.5 text-xs font-medium text-slate-200 hover:bg-ink-700 transition-colors"
              >
                <RefreshCw className="h-3 w-3" />
                <span>Retry connection</span>
              </button>
            </div>
          </div>
        </Card>
      )}

      {state === "success" && result && (
        <>
          <div className="rounded-xl border border-slate-800 bg-ink-900 p-6 space-y-4">
            <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 border-b border-slate-800/80 pb-4">
              <div>
                <div className="flex items-center gap-2">
                  <GitPullRequest className="h-5 w-5 text-accent" />
                  <span className="font-mono text-sm font-semibold text-slate-300">
                    {result.repositoryFullName}
                  </span>
                  <span className="text-sm font-semibold text-white">#{result.prNumber}</span>
                  {result.prHtmlUrl && (
                    <a
                      href={result.prHtmlUrl}
                      target="_blank"
                      rel="noreferrer"
                      className="text-slate-400 hover:text-white transition-colors ml-1"
                      title="View Pull Request on GitHub"
                    >
                      <ExternalLink className="h-3.5 w-3.5" />
                    </a>
                  )}
                </div>
                <h2 className="mt-1 text-2xl font-semibold text-white">{result.prTitle}</h2>
                <p className="mt-1 text-xs text-slate-400">
                  Opened by <span className="font-mono text-slate-300">@{result.prAuthor}</span> · Event:{" "}
                  <span className="font-mono text-slate-300">{result.triggerEvent}</span>
                </p>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <Badge tone={reviewStatusTone(result.reviewStatus)}>
                  {result.reviewStatus.replace("_", " ")}
                </Badge>
                <span className="text-xs text-slate-500 font-mono">
                  Job ID: {result.jobId.substring(0, 8)}
                </span>
              </div>
            </div>

            <div className="grid grid-cols-2 md:grid-cols-4 gap-4 text-xs font-mono">
              <div className="space-y-1">
                <span className="text-slate-500 uppercase tracking-wider text-[10px]">Head Commit</span>
                <div className="flex items-center gap-1.5 text-slate-300">
                  <GitCommit className="h-3.5 w-3.5 text-accent" />
                  <span>{result.headSha.substring(0, 8)}</span>
                </div>
              </div>
              <div className="space-y-1">
                <span className="text-slate-500 uppercase tracking-wider text-[10px]">Base Commit</span>
                <div className="flex items-center gap-1.5 text-slate-300">
                  <GitCommit className="h-3.5 w-3.5 text-slate-500" />
                  <span>{result.baseSha.substring(0, 8)}</span>
                </div>
              </div>
              <div className="space-y-1">
                <span className="text-slate-500 uppercase tracking-wider text-[10px]">Created At</span>
                <div className="flex items-center gap-1.5 text-slate-300">
                  <Clock className="h-3.5 w-3.5 text-slate-500" />
                  <span>{new Date(result.createdAt).toLocaleTimeString()}</span>
                </div>
              </div>
              <div className="space-y-1">
                <span className="text-slate-500 uppercase tracking-wider text-[10px]">Completed At</span>
                <div className="flex items-center gap-1.5 text-slate-300">
                  <CheckCircle2 className="h-3.5 w-3.5 text-slate-500" />
                  <span>
                    {result.completedAt
                      ? new Date(result.completedAt).toLocaleTimeString()
                      : "In progress…"}
                  </span>
                </div>
              </div>
            </div>
          </div>

          {result.riskAssessment ? (
            <div
              className={`rounded-xl border p-5 space-y-4 ${result.riskAssessment.decision === "BLOCK"
                ? "border-rose-800/80 bg-rose-950/20"
                : result.riskAssessment.decision === "REVIEW"
                  ? "border-amber-700/80 bg-amber-950/20"
                  : "border-emerald-700/80 bg-emerald-950/20"
                }`}
            >
              <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-slate-800/80 pb-3">
                <div className="flex items-center gap-3">
                  <div
                    className={`p-2 rounded-lg border ${result.riskAssessment.decision === "BLOCK"
                      ? "bg-rose-900/40 border-rose-700 text-rose-300"
                      : result.riskAssessment.decision === "REVIEW"
                        ? "bg-amber-900/40 border-amber-700 text-amber-300"
                        : "bg-emerald-900/40 border-emerald-700 text-emerald-300"
                      }`}
                  >
                    {result.riskAssessment.decision === "BLOCK" ? (
                      <ShieldAlert className="h-5 w-5" />
                    ) : result.riskAssessment.decision === "REVIEW" ? (
                      <AlertTriangle className="h-5 w-5" />
                    ) : (
                      <ShieldCheck className="h-5 w-5" />
                    )}
                  </div>
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="text-xs font-mono uppercase tracking-wider text-slate-400">
                        Risk Decision
                      </span>
                      <span className="text-xs font-mono text-slate-500">
                        v{result.riskAssessment.engineVersion}
                      </span>
                    </div>
                    <div className="flex items-center gap-2.5 mt-0.5">
                      <h3
                        className={`text-xl font-bold tracking-tight ${result.riskAssessment.decision === "BLOCK"
                          ? "text-rose-300"
                          : result.riskAssessment.decision === "REVIEW"
                            ? "text-amber-300"
                            : "text-emerald-300"
                          }`}
                      >
                        {result.riskAssessment.decision}
                      </h3>
                      <span className="text-xs font-mono px-2 py-0.5 rounded bg-ink-800 border border-slate-700 text-slate-300">
                        Level: {result.riskAssessment.riskLevel}
                      </span>
                      <span className="text-xs font-mono px-2 py-0.5 rounded bg-ink-800 border border-slate-700 text-slate-300">
                        Score: {result.riskAssessment.riskScore}/100
                      </span>
                    </div>
                  </div>
                </div>

                <div className="flex flex-col sm:items-end gap-1.5 text-xs font-mono text-slate-400">
                  <div className="flex items-center gap-2">
                    <button
                      onClick={() => void toggleRiskHistory()}
                      className="inline-flex items-center gap-1.5 rounded-md border border-slate-700 bg-ink-800 px-2.5 py-1 text-xs text-slate-300 hover:text-white hover:bg-ink-700 transition-colors"
                    >
                      <History className="h-3.5 w-3.5 text-accent" />
                      <span>{showRiskHistory ? "Hide History" : "Assessment History"}</span>
                      {riskHistory.length > 0 && (
                        <span className="text-[10px] text-slate-400">({riskHistory.length})</span>
                      )}
                    </button>
                  </div>
                  <div className="text-[11px] text-slate-500">
                    Assessed commit:{" "}
                    <span className="text-slate-200">
                      {result.riskAssessment.commitSha.substring(0, 8)}
                    </span>
                    {" · "}
                    {new Date(result.riskAssessment.assessedAt).toLocaleString()}
                  </div>
                </div>
              </div>

              <div className="space-y-1.5">
                <span className="text-[11px] font-mono uppercase tracking-wider text-slate-400">
                  Decision Rationale & Triggers
                </span>
                <ul className="space-y-1 text-xs">
                  {result.riskAssessment.decisionReasons.map((reason, idx) => (
                    <li key={idx} className="flex items-start gap-2 text-slate-200">
                      <span className="text-slate-500 font-mono select-none">•</span>
                      <span>{reason}</span>
                    </li>
                  ))}
                </ul>
              </div>

              {result.riskAssessment.appliedRuleIdentifiers.length > 0 && (
                <div className="space-y-2 pt-2 border-t border-slate-800/60">
                  <span className="text-[11px] font-mono uppercase tracking-wider text-slate-400">
                    Deterministic Rule Explainability
                  </span>
                  <div className="grid grid-cols-1 md:grid-cols-2 gap-2 text-xs">
                    {result.riskAssessment.appliedRuleIdentifiers.map((ruleId) => {
                      const exp = RULE_EXPLANATIONS[ruleId];
                      const isExpanded = !!expandedRules[ruleId];
                      return (
                        <div
                          key={ruleId}
                          className="rounded-lg border border-slate-800 bg-ink-950/60 p-2.5 space-y-1"
                        >
                          <div className="flex items-center justify-between gap-2">
                            <div className="flex items-center gap-1.5 font-mono text-[11px]">
                              <Badge
                                tone={
                                  exp?.category === "BLOCK"
                                    ? "danger"
                                    : exp?.category === "REVIEW"
                                      ? "warning"
                                      : "success"
                                }
                              >
                                RULE
                              </Badge>
                              <span className="text-slate-200 font-medium truncate">
                                {exp?.title || ruleId}
                              </span>
                              <span className="text-slate-500 font-mono text-[10px]">
                                {ruleId}
                              </span>
                            </div>
                            <button
                              onClick={() => toggleRuleExpand(ruleId)}
                              className="text-slate-400 hover:text-white p-0.5"
                              title="Toggle rule explanation"
                            >
                              {isExpanded ? (
                                <ChevronUp className="h-3.5 w-3.5" />
                              ) : (
                                <ChevronDown className="h-3.5 w-3.5" />
                              )}
                            </button>
                          </div>
                          <p className={`text-[11px] text-slate-400 ${isExpanded ? "" : "line-clamp-2"}`}>
                            {exp?.description || "Deterministic rule applied during review job risk evaluation."}
                          </p>
                        </div>
                      );
                    })}
                  </div>
                </div>
              )}

              {result.riskAssessment.contributingFindingIds.length > 0 && (
                <div className="space-y-2 pt-2 border-t border-slate-800/60">
                  <div className="flex items-center justify-between">
                    <span className="text-[11px] font-mono uppercase tracking-wider text-slate-400">
                      Contributing Findings ({result.riskAssessment.contributingFindingIds.length})
                    </span>
                    <span className="text-[11px] text-slate-500 font-mono">
                      Directly impacted deterministic risk calculation
                    </span>
                  </div>
                  <div className="space-y-1.5">
                    {result.findings
                      .filter((f) => result.riskAssessment?.contributingFindingIds.includes(f.id))
                      .map((finding) => (
                        <div
                          key={finding.id}
                          className="flex flex-col sm:flex-row sm:items-center justify-between gap-2 p-2 rounded-lg border border-slate-800 bg-ink-900/80 text-xs"
                        >
                          <div className="flex flex-wrap items-center gap-2">
                            <Badge tone={severityTone(finding.severity)}>{finding.severity}</Badge>
                            <Badge tone={verificationStatusTone(finding.verificationStatus)}>
                              {finding.verificationStatus}
                            </Badge>
                            <span className="font-medium text-white">{finding.title}</span>
                            <span className="text-slate-400 font-mono text-[11px]">
                              {finding.filePath}:{finding.startLine}-{finding.endLine}
                            </span>
                          </div>
                          <button
                            onClick={() => {
                              const el = document.getElementById(`finding-${finding.id}`);
                              if (el) el.scrollIntoView({ behavior: "smooth" });
                            }}
                            className="inline-flex items-center gap-1 text-[11px] text-accent hover:underline font-mono self-end sm:self-auto"
                          >
                            <span>Inspect</span>
                            <ChevronDown className="h-3 w-3" />
                          </button>
                        </div>
                      ))}
                  </div>
                </div>
              )}

              {showRiskHistory && (
                <div className="pt-3 border-t border-slate-800/80 space-y-3">
                  <div className="flex items-center justify-between">
                    <div className="flex items-center gap-2">
                      <History className="h-4 w-4 text-accent" />
                      <span className="text-xs font-mono font-semibold text-white uppercase tracking-wider">
                        Immutable Assessment History Timeline
                      </span>
                    </div>
                    {isLoadingHistory && (
                      <span className="text-xs text-slate-400 flex items-center gap-1.5">
                        <RefreshCw className="h-3 w-3 animate-spin text-accent" />
                        Loading history…
                      </span>
                    )}
                  </div>

                  {riskHistory.length === 0 && !isLoadingHistory ? (
                    <p className="text-xs text-slate-400 italic py-2">
                      No historical assessments recorded for this review job.
                    </p>
                  ) : (
                    <div className="space-y-2">
                      {riskHistory.map((hist, idx) => {
                        const isCurrent = hist.isCurrent;
                        const isSelectedForCompare = selectedHistoricalAssessment?.id === hist.id;
                        return (
                          <div
                            key={hist.id}
                            className={`p-3 rounded-lg border text-xs font-mono transition-colors ${isCurrent
                              ? "border-accent/40 bg-ink-900"
                              : isSelectedForCompare
                                ? "border-amber-500/50 bg-ink-900"
                                : "border-slate-800 bg-ink-950/70 hover:border-slate-700"
                              }`}
                          >
                            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-2">
                              <div className="flex items-center gap-2">
                                <span className="text-slate-500">#{riskHistory.length - idx}</span>
                                <Badge tone={isCurrent ? "success" : "neutral"}>
                                  {isCurrent ? "CURRENT" : "HISTORICAL"}
                                </Badge>
                                <span
                                  className={`font-bold ${hist.decision === "BLOCK"
                                    ? "text-rose-300"
                                    : hist.decision === "REVIEW"
                                      ? "text-amber-300"
                                      : "text-emerald-300"
                                    }`}
                                >
                                  {hist.decision}
                                </span>
                                <span className="text-slate-400">Score: {hist.riskScore}/100</span>
                                <span className="text-slate-500">Level: {hist.riskLevel}</span>
                              </div>

                              <div className="flex items-center gap-3 text-[11px] text-slate-400">
                                <span>Commit: {hist.commitSha.substring(0, 8)}</span>
                                <span>{new Date(hist.assessedAt).toLocaleString()}</span>
                                {!isCurrent && (
                                  <button
                                    onClick={() =>
                                      setSelectedHistoricalAssessment(
                                        isSelectedForCompare ? null : hist
                                      )
                                    }
                                    className="text-accent hover:underline text-[11px]"
                                  >
                                    {isSelectedForCompare ? "Close diff" : "Compare"}
                                  </button>
                                )}
                              </div>
                            </div>

                            {isSelectedForCompare && (
                              <div className="mt-3 p-3 rounded border border-slate-700 bg-ink-900 space-y-2 text-xs">
                                <div className="text-slate-300 font-semibold text-[11px] uppercase tracking-wider">
                                  Assessment Comparison vs Current
                                </div>
                                <div className="grid grid-cols-2 md:grid-cols-4 gap-2 text-[11px]">
                                  <div>
                                    <span className="text-slate-500">Decision: </span>
                                    <span className="text-slate-300">{hist.decision}</span>
                                    <span className="text-slate-500"> → </span>
                                    <span className="text-white font-semibold">
                                      {currentRisk?.decision}
                                    </span>
                                  </div>
                                  <div>
                                    <span className="text-slate-500">Score: </span>
                                    <span className="text-slate-300">{hist.riskScore}</span>
                                    <span className="text-slate-500"> → </span>
                                    <span className="text-white font-semibold">
                                      {currentRisk?.riskScore}
                                    </span>
                                    {currentRisk && (
                                      <span className="text-slate-400 ml-1">
                                        ({currentRisk.riskScore - hist.riskScore >= 0 ? "+" : ""}
                                        {currentRisk.riskScore - hist.riskScore})
                                      </span>
                                    )}
                                  </div>
                                  <div>
                                    <span className="text-slate-500">Commit: </span>
                                    <span className="text-slate-300">{hist.commitSha.substring(0, 7)}</span>
                                    <span className="text-slate-500"> → </span>
                                    <span className="text-white">{currentRisk?.commitSha.substring(0, 7)}</span>
                                  </div>
                                  <div>
                                    <span className="text-slate-500">Rules Applied: </span>
                                    <span className="text-slate-300">{hist.appliedRuleIdentifiers.length}</span>
                                    <span className="text-slate-500"> → </span>
                                    <span className="text-white">{currentRisk?.appliedRuleIdentifiers.length}</span>
                                  </div>
                                </div>
                              </div>
                            )}
                          </div>
                        );
                      })}
                    </div>
                  )}
                </div>
              )}
            </div>
          ) : result.jobStatus === "COMPLETED" ? (
            <div className="rounded-xl border border-slate-800 bg-ink-900/60 p-4 text-xs font-mono text-slate-400 flex items-center justify-between">
              <span>Risk assessment pending deterministic evaluation.</span>
              <button
                onClick={() => void loadData(true)}
                className="text-accent hover:underline"
              >
                Evaluate now
              </button>
            </div>
          ) : null}

          {(result.jobStatus === "IN_PROGRESS" || result.jobStatus === "QUEUED") && (
            <div className="rounded-lg border border-amber-500/40 bg-amber-950/20 p-4 flex items-center justify-between">
              <div className="flex items-center gap-3">
                <RefreshCw className="h-5 w-5 text-amber-400 animate-spin" />
                <div>
                  <p className="text-sm font-medium text-amber-200">
                    Review execution is currently running
                  </p>
                  <p className="text-xs text-amber-300/70 mt-0.5">
                    Specialized review agents are querying LLM inference and verifying context. This view updates automatically.
                  </p>
                </div>
              </div>
              <Badge tone="warning">RUNNING</Badge>
            </div>
          )}

          {result.reviewStatus === "PARTIALLY_FAILED" && (
            <div className="rounded-lg border border-amber-500/40 bg-amber-950/20 p-4 space-y-2">
              <div className="flex items-center gap-2 text-amber-200 font-medium text-sm">
                <AlertTriangle className="h-4 w-4 text-amber-400" />
                <span>Partial Agent Execution Failure</span>
              </div>
              <p className="text-xs text-amber-300/80">
                One or more specialized review agents encountered an error or reached execution timeout.
                Grounded findings identified by healthy agents are displayed below.
              </p>
            </div>
          )}

          <div className="grid gap-4 md:grid-cols-2">
            {result.executions.map((exec) => {
              const isSuccess = exec.status === "SUCCESS";
              const isFailed = exec.status === "FAILED" || exec.status === "TIMED_OUT";

              return (
                <div
                  key={exec.id}
                  className={`rounded-xl border p-4 space-y-3 bg-ink-900 ${isFailed ? "border-rose-900/50" : "border-slate-800"
                    }`}
                >
                  <div className="flex items-start justify-between">
                    <div className="flex items-center gap-2.5">
                      <div className="p-2 rounded-lg bg-ink-800 border border-slate-700/60">
                        {exec.agentType === "BUG" ? (
                          <Bot className="h-4 w-4 text-accent" />
                        ) : (
                          <Shield className="h-4 w-4 text-cyan-400" />
                        )}
                      </div>
                      <div>
                        <h3 className="text-sm font-medium text-white">
                          {getAgentName(exec.agentType)}
                        </h3>
                        <p className="text-xs font-mono text-slate-400">{exec.agentId}</p>
                      </div>
                    </div>
                    <Badge tone={isSuccess ? "success" : isFailed ? "danger" : "warning"}>
                      {exec.status}
                    </Badge>
                  </div>

                  <div className="flex items-center justify-between text-xs font-mono text-slate-400 border-t border-slate-800/80 pt-2.5">
                    <span>
                      Duration: {exec.durationMs !== null ? `${(exec.durationMs / 1000).toFixed(2)}s` : "-"}
                    </span>
                    <span>Findings: {exec.findingsCount}</span>
                  </div>

                  {exec.errorMessage && (
                    <div className="rounded bg-rose-950/40 border border-rose-900/50 p-2 text-xs font-mono text-rose-300">
                      {exec.errorMessage}
                    </div>
                  )}
                </div>
              );
            })}
          </div>

          <div className="rounded-xl border border-slate-800 bg-ink-900 p-4 flex flex-wrap items-center justify-between gap-4 text-xs font-mono text-slate-400">
            <div className="flex items-center gap-4">
              <span>Files Changed: {result.contextSummary.totalFilesChanged}</span>
              <span>Retrieved: {result.contextSummary.retrievedFilesCount}</span>
              <span>
                Context Size: {(result.contextSummary.totalContextBytes / 1024).toFixed(1)} KB
              </span>
            </div>
            {result.contextSummary.truncated && (
              <Badge tone="warning">
                Truncated: {result.contextSummary.truncationReason || "Budget exceeded"}
              </Badge>
            )}
          </div>

          <div className="space-y-4">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-slate-800 pb-3">
              <div>
                <h3 className="text-lg font-semibold text-white flex items-center gap-2">
                  <span>Candidate Review Findings</span>
                  <Badge tone={result.metrics.totalFindings > 0 ? "danger" : "neutral"}>
                    {result.metrics.totalFindings}
                  </Badge>
                </h3>
                <p className="text-xs text-slate-400 mt-0.5">
                  Extracted by specialized agents and grounded against PR diff context. All candidates remain{" "}
                  <code className="text-slate-300">UNVERIFIED</code> until Phase 3 Verification Engine.
                </p>
              </div>

              <div className="flex items-center gap-2 font-mono text-xs">
                {result.metrics.criticalCount > 0 && (
                  <span className="rounded bg-rose-950/40 border border-rose-800/50 px-2 py-0.5 text-rose-300">
                    {result.metrics.criticalCount} Critical
                  </span>
                )}
                {result.metrics.highCount > 0 && (
                  <span className="rounded bg-amber-950/40 border border-amber-800/50 px-2 py-0.5 text-amber-300">
                    {result.metrics.highCount} High
                  </span>
                )}
                {result.metrics.mediumCount > 0 && (
                  <span className="rounded bg-slate-800 px-2 py-0.5 text-slate-300">
                    {result.metrics.mediumCount} Medium
                  </span>
                )}
                {result.metrics.lowCount > 0 && (
                  <span className="rounded bg-slate-800 px-2 py-0.5 text-slate-400">
                    {result.metrics.lowCount} Low
                  </span>
                )}
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-3 bg-ink-900/60 border border-slate-800/80 rounded-lg p-3 text-xs">
              <div className="flex items-center gap-1.5 text-slate-400 font-medium">
                <Filter className="h-3.5 w-3.5 text-slate-500" />
                <span>Filter:</span>
              </div>

              <select
                aria-label="Filter by severity"
                value={severityFilter}
                onChange={(e) => setSeverityFilter(e.target.value)}
                className="rounded-md border border-slate-700 bg-ink-800 px-2.5 py-1 text-slate-200 text-xs focus:border-accent focus:outline-none"
              >
                <option value="ALL">All Severities</option>
                <option value="CRITICAL">Critical</option>
                <option value="HIGH">High</option>
                <option value="MEDIUM">Medium</option>
                <option value="LOW">Low</option>
                <option value="INFO">Info</option>
              </select>

              <select
                aria-label="Filter by agent"
                value={agentFilter}
                onChange={(e) => setAgentFilter(e.target.value)}
                className="rounded-md border border-slate-700 bg-ink-800 px-2.5 py-1 text-slate-200 text-xs focus:border-accent focus:outline-none"
              >
                <option value="ALL">All Agents</option>
                <option value="BUG">Bug Detection Agent</option>
                <option value="SECURITY">Security Review Agent</option>
                <option value="TEST_ADEQUACY">Test Adequacy Agent</option>
                <option value="IMPACT">Impact Analysis Agent</option>
              </select>

              {result.affectedFiles.length > 0 && (
                <select
                  aria-label="Filter by file"
                  value={fileFilter}
                  onChange={(e) => setFileFilter(e.target.value)}
                  className="rounded-md border border-slate-700 bg-ink-800 px-2.5 py-1 text-slate-200 text-xs focus:border-accent focus:outline-none max-w-xs truncate"
                >
                  <option value="ALL">All Affected Files ({result.affectedFiles.length})</option>
                  {result.affectedFiles.map((path) => (
                    <option key={path} value={path}>
                      {path}
                    </option>
                  ))}
                </select>
              )}

              {hasActiveFilters && (
                <button
                  onClick={resetFilters}
                  className="text-xs text-accent hover:underline ml-auto"
                >
                  Clear filters
                </button>
              )}
            </div>

            {result.findings.length === 0 && (
              <div className="rounded-xl border border-dashed border-slate-800 bg-ink-900/40 p-10 text-center space-y-2">
                <CheckCircle2 className="mx-auto h-8 w-8 text-emerald-400" />
                <h4 className="text-base font-semibold text-white">No review findings detected</h4>
                <p className="text-sm text-slate-400 max-w-lg mx-auto">
                  Specialized agents analysed the visible diff and repository context without detecting logic bugs
                  or security vulnerabilities.
                </p>
              </div>
            )}

            {result.findings.length > 0 && filteredFindings.length === 0 && (
              <div className="rounded-xl border border-dashed border-slate-800 bg-ink-900/40 p-8 text-center space-y-2">
                <Filter className="mx-auto h-6 w-6 text-slate-600" />
                <h4 className="text-sm font-semibold text-slate-300">
                  No findings match selected filters
                </h4>
                <p className="text-xs text-slate-500">
                  Try adjusting the severity or agent filters to view remaining candidate findings.
                </p>
                <button
                  onClick={resetFilters}
                  className="mt-2 text-xs font-medium text-accent hover:underline"
                >
                  Reset filters
                </button>
              </div>
            )}

            <div className="space-y-4">
              {filteredFindings.map((finding) => (
                <div
                  key={finding.id}
                  id={`finding-${finding.id}`}
                  className="rounded-xl border border-slate-800 bg-ink-900 overflow-hidden shadow-sm hover:border-slate-700 transition-colors"
                >
                  <div className="p-4 border-b border-slate-800/80 flex flex-col md:flex-row md:items-center justify-between gap-3">
                    <div className="space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <Badge tone={severityTone(finding.severity)}>{finding.severity}</Badge>
                        <Badge tone="neutral">
                          {finding.agentType === "BUG"
                            ? "BUG DETECTION"
                            : finding.agentType.replace("_", " ")}
                        </Badge>
                        <Badge tone={verificationStatusTone(finding.verificationStatus)}>
                          {finding.verificationStatus}
                        </Badge>
                        <span className="font-mono text-xs text-slate-500">
                          {(finding.confidence * 100).toFixed(0)}% confidence
                        </span>
                      </div>
                      <h4 className="text-base font-semibold text-white">{finding.title}</h4>
                    </div>

                    <div className="flex items-center gap-1.5 font-mono text-xs text-slate-400 bg-ink-800/80 px-2.5 py-1.5 rounded-lg border border-slate-800 shrink-0">
                      <FileCode className="h-3.5 w-3.5 text-accent" />
                      <span>{finding.filePath}</span>
                      <span className="text-slate-500">:L{finding.startLine}–L{finding.endLine}</span>
                    </div>
                  </div>

                  <div className="p-4 space-y-4 text-sm">
                    <div>
                      <p className="text-slate-200">{finding.description}</p>
                      {finding.reasoningSummary && finding.reasoningSummary !== finding.description && (
                        <p className="mt-2 text-xs text-slate-400 leading-relaxed">
                          <span className="font-medium text-slate-300">Analysis: </span>
                          {finding.reasoningSummary}
                        </p>
                      )}
                    </div>

                    {finding.evidenceSnippet && (
                      <div className="space-y-1">
                        <div className="flex items-center gap-1 text-[11px] font-mono uppercase tracking-wider text-slate-500">
                          <Terminal className="h-3 w-3" />
                          <span>Grounded Source Evidence</span>
                        </div>
                        <pre className="rounded-lg border border-slate-800/90 bg-ink-950 p-3 font-mono text-xs text-emerald-300/90 overflow-x-auto whitespace-pre-wrap leading-relaxed">
                          {finding.evidenceSnippet}
                        </pre>
                      </div>
                    )}

                    {finding.suggestedRemediation && (
                      <div className="rounded-lg border border-accent/20 bg-accent/5 p-3 space-y-1">
                        <div className="flex items-center gap-1 text-xs font-semibold text-accent">
                          <ShieldAlert className="h-3.5 w-3.5" />
                          <span>Suggested Remediation</span>
                        </div>
                        <p className="text-xs text-slate-300 leading-relaxed">
                          {finding.suggestedRemediation}
                        </p>
                      </div>
                    )}
                  </div>
                </div>
              ))}
            </div>
          </div>
        </>
      )}
    </div>
  );
}