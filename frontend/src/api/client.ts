export * from "./types";

import {
  ApiClientError,
  AuthResponse,
  ConnectedRepository,
  ConnectGitHubResponse,
  CurrentUser,
  GitHubInstallation,
  GitHubPullRequest,
  GitHubPullRequestFile,
  GitHubRepository,
  LoginRequest,
  ReviewJob,
  ReviewResult,
  RiskAssessment,
  SystemHealth,
  SystemReadiness,
  TriggerReviewRequest,
} from "./types";

// ============================================================================
// CSRF / Unauthorized Handlers
// ============================================================================

let csrfToken: string | null = null;
let unauthorizedHandler: (() => void) | null = null;

export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

export function resetCsrfToken(): void {
  csrfToken = null;
}

export async function refreshCsrfToken(): Promise<string> {
  // Force a fresh fetch, ignoring any cached token
  const res = await fetch("/api/v1/auth/csrf", { credentials: "include" });
  if (!res.ok) {
    throw new ApiClientError("Failed to fetch CSRF token", res.status);
  }
  const newToken = await res.text();
  csrfToken = newToken;
  return newToken;
}

export async function fetchCsrfToken(): Promise<string> {
  return refreshCsrfToken();
}

function buildRequestHeaders(
  baseHeaders: HeadersInit | undefined,
  body: BodyInit | null | undefined
): Headers {
  const headers = new Headers(baseHeaders);
  if (csrfToken) {
    headers.set("X-XSRF-TOKEN", csrfToken);
  }
  if (body && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
  }
  return headers;
}

// ============================================================================
// Core Request Wrapper
// ============================================================================

export async function apiRequest<T = unknown>(
  endpoint: string,
  options: RequestInit = {}
): Promise<T> {
  const method = (options.method ?? "GET").toUpperCase();
  const isStateChanging = ["POST", "PUT", "PATCH", "DELETE"].includes(method);

  if (isStateChanging && !csrfToken) {
    await fetchCsrfToken();
  }

  let response: Response;
  try {
    response = await fetch(`/api/v1${endpoint}`, {
      ...options,
      headers: buildRequestHeaders(options.headers, options.body),
      credentials: "include",
    });
  } catch {
    throw new ApiClientError("Unable to reach the HEIMDALL backend.", 0, {
      code: "NETWORK_ERROR",
    });
  }

  // On 403 for state-changing requests, refresh CSRF token once and retry
  if (response.status === 403 && isStateChanging) {
    await refreshCsrfToken();
    try {
      response = await fetch(`/api/v1${endpoint}`, {
        ...options,
        headers: buildRequestHeaders(options.headers, options.body),
        credentials: "include",
      });
    } catch {
      throw new ApiClientError("Unable to reach the HEIMDALL backend.", 0, {
        code: "NETWORK_ERROR",
      });
    }
  }

  if (
    response.status === 401 &&
    endpoint !== "/auth/login" &&
    endpoint !== "/auth/me"
  ) {
    unauthorizedHandler?.();
  }

  if (response.status === 204) {
    return {} as T;
  }

  const contentType = response.headers.get("content-type") ?? "";
  const isJson = contentType.includes("application/json");
  const body = isJson ? await response.json() : await response.text();

  if (!response.ok) {
    if (isJson && body && typeof body === "object") {
      const b = body as {
        message?: string;
        error?: string;
        fieldErrors?: Record<string, string>;
      };
      throw new ApiClientError(
        b.message ?? b.error ?? "Request failed",
        response.status,
        { code: b.error, fieldErrors: b.fieldErrors }
      );
    }
    throw new ApiClientError(
      typeof body === "string" && body.length > 0 ? body : "Request failed",
      response.status
    );
  }

  return body as T;
}

// ============================================================================
// Auth
// ============================================================================

export function fetchCurrentUser(): Promise<CurrentUser> {
  return apiRequest<CurrentUser>("/auth/me");
}

export function loginUser(credentials: LoginRequest): Promise<AuthResponse> {
  return apiRequest<AuthResponse>("/auth/login", {
    method: "POST",
    body: JSON.stringify(credentials),
  });
}

export async function logoutUser(): Promise<void> {
  try {
    await apiRequest<void>("/auth/logout", { method: "POST" });
  } finally {
    resetCsrfToken();
  }
}

export function registerUser(payload: {
  email: string;
  password: string;
  fullName: string;
}): Promise<AuthResponse> {
  return apiRequest<AuthResponse>("/auth/register", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

// ============================================================================
// System
// ============================================================================

export function fetchSystemHealth(): Promise<SystemHealth> {
  return apiRequest<SystemHealth>("/system/health");
}

export function fetchSystemReadiness(): Promise<SystemReadiness> {
  return apiRequest<SystemReadiness>("/system/ready");
}

// ============================================================================
// Jobs & Repositories
// ============================================================================

export function fetchReviewJobs(): Promise<ReviewJob[]> {
  return apiRequest<ReviewJob[]>("/jobs");
}

export function fetchConnectedRepositories(): Promise<ConnectedRepository[]> {
  return apiRequest<ConnectedRepository[]>("/repositories");
}

export function fetchReviewResult(jobId: string): Promise<ReviewResult> {
  return apiRequest<ReviewResult>(`/jobs/${jobId}/review`);
}

export function fetchRiskAssessmentHistory(
  jobId: string
): Promise<RiskAssessment[]> {
  return apiRequest<RiskAssessment[]>(`/jobs/${jobId}/risk/history`);
}

export function startReview(payload: TriggerReviewRequest): Promise<ReviewJob> {
  return apiRequest<ReviewJob>("/jobs/trigger", {
    method: "POST",
    body: JSON.stringify(payload),
  });
}

export function retryReviewJob(jobId: string): Promise<ReviewJob> {
  return apiRequest<ReviewJob>(`/jobs/${jobId}/retry`, {
    method: "POST",
  });
}

// ============================================================================
// GitHub Integration
// ============================================================================

export function connectGitHub(): Promise<ConnectGitHubResponse> {
  return apiRequest<ConnectGitHubResponse>("/auth/github/connect");
}

export function disconnectGitHubInstallation(
  installationId: number
): Promise<void> {
  return apiRequest<void>(`/auth/installations/${installationId}`, {
    method: "DELETE",
  });
}

export function fetchGitHubInstallations(): Promise<GitHubInstallation[]> {
  return apiRequest<GitHubInstallation[]>("/github/installations");
}

export function fetchInstallationRepositories(
  installationId: number
): Promise<GitHubRepository[]> {
  return apiRequest<GitHubRepository[]>(
    `/github/installations/${installationId}/repositories`
  );
}

export function fetchPullRequests(
  owner: string,
  repo: string,
  installationId: number
): Promise<GitHubPullRequest[]> {
  return apiRequest<GitHubPullRequest[]>(
    `/github/repositories/${owner}/${repo}/pull-requests?installationId=${installationId}`
  );
}

export function fetchPullRequestFiles(
  owner: string,
  repo: string,
  pullNumber: number,
  installationId: number
): Promise<GitHubPullRequestFile[]> {
  return apiRequest<GitHubPullRequestFile[]>(
    `/github/repositories/${owner}/${repo}/pull-requests/${pullNumber}/files?installationId=${installationId}`
  );
}

export interface ReviewHistoryItem {
  jobId: string;
  repositoryFullName: string;
  prNumber: number;
  prTitle: string;
  riskDecision: string | null;
  status: string;
  createdAt: string;
  completedAt: string | null;
}

export function fetchReviewHistory(): Promise<ReviewHistoryItem[]> {
  return apiRequest<ReviewHistoryItem[]>("/jobs/history");
}

// ============================================================================
// Analytics
// ============================================================================

export interface AgentPerformanceMetric {
  totalRuns: number;
  successRuns: number;
  avgDurationMs: number;
}

export interface AnalyticsSummary {
  totalJobs: number;
  completedJobs: number;
  failedJobs: number;
  averageDurationMs: number;
  findingsBySeverity: Record<string, number>;
  findingsByAgent: Record<string, number>;
  activityHistory: { date: string; jobsCreated: number; findingsCount: number }[];
  totalFindings: number;
  verifiedFindings: number;
  unverifiedFindings: number;
  rejectedFindings: number;
  hallucinationRate: number;
  agentPerformance: Record<string, AgentPerformanceMetric>;
  riskDecisions: Record<string, number>;
}

export function fetchAnalyticsSummary(): Promise<AnalyticsSummary> {
  return apiRequest<AnalyticsSummary>("/analytics/summary");
}