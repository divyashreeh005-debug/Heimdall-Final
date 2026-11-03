import { ApiClientError, ConnectedRepository, ReviewFinding, ReviewJob, ReviewResult, RiskAssessment, SystemHealth, SystemReadiness } from "./types";
import type { ApiErrorBody } from "./types";

export function getApiBaseUrl(): string {
  const configured = import.meta.env.VITE_API_BASE_URL;
  return configured && configured.trim().length > 0 ? configured.replace(/\/$/, "") : "";
}

/* ------------------------------------------------------------------------------------------------
 * Transport
 *
 * Every call goes through request(), which gives the whole app one behaviour for:
 *  - session cookie (credentials: include)
 *  - CSRF: state-changing calls send X-XSRF-TOKEN; the token is cached and transparently refreshed
 *    once if the backend reports CSRF_INVALID (for example after the session cookie was cleared)
 *  - errors: the backend's ApiErrorResponse is parsed into ApiClientError (message, code, fieldErrors)
 *  - expired sessions: a 401 on a data call notifies the auth layer so the user is sent to sign in
 * ---------------------------------------------------------------------------------------------- */

type HttpMethod = "GET" | "POST" | "PUT" | "PATCH" | "DELETE";

interface RequestOptions {
  method?: HttpMethod;
  body?: unknown;
  /** Set for calls where a 401 is an expected answer (current user probe, sign-in, sign-out). */
  skipUnauthorizedHandler?: boolean;
}

let unauthorizedHandler: (() => void) | null = null;
let csrfTokenCache: string | null = null;

/** Registered once by the auth provider; invoked when an authenticated call comes back 401. */
export function setUnauthorizedHandler(handler: (() => void) | null): void {
  unauthorizedHandler = handler;
}

export function resetCsrfToken(): void {
  csrfTokenCache = null;
}

function fallbackMessage(status: number): string {
  if (status === 401) return "Your session has expired. Please sign in again.";
  if (status === 403) return "You do not have access to this resource.";
  if (status === 404) return "The requested resource was not found.";
  if (status === 429) return "Too many requests. Please wait a moment and try again.";
  if (status >= 500) return "The server ran into a problem. Please try again shortly.";
  return `Request failed with HTTP ${status}`;
}

async function toApiError(response: Response): Promise<ApiClientError> {
  let body: Partial<ApiErrorBody> | null = null;
  try {
    body = (await response.json()) as Partial<ApiErrorBody>;
  } catch {
    /* empty or non-JSON body */
  }
  const message = typeof body?.message === "string" && body.message.trim() ? body.message : fallbackMessage(response.status);
  const fieldErrors = body && typeof body.fieldErrors === "object" && body.fieldErrors !== null ? body.fieldErrors : undefined;
  return new ApiClientError(message, response.status, { code: typeof body?.error === "string" ? body.error : undefined, fieldErrors });
}

async function send(path: string, init: RequestInit): Promise<Response> {
  try {
    return await fetch(`${getApiBaseUrl()}${path}`, init);
  } catch {
    throw new ApiClientError("Cannot reach the HEIMDALL API. Check your connection and that the backend is running.", 0, { code: "NETWORK_ERROR" });
  }
}

async function fetchCsrfToken(forceRefresh: boolean): Promise<string> {
  if (csrfTokenCache && !forceRefresh) return csrfTokenCache;
  const response = await send("/api/v1/auth/csrf", { credentials: "include", headers: { Accept: "text/plain" } });
  if (!response.ok) throw await toApiError(response);
  const token = (await response.text()).trim();
  if (!token) throw new ApiClientError("Unable to initialize a secure session", 500);
  csrfTokenCache = token;
  return token;
}

async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = options.method ?? "GET";
  const changesState = method !== "GET";

  for (let attempt = 0; attempt < 2; attempt += 1) {
    const headers: Record<string, string> = { Accept: "application/json" };
    if (options.body !== undefined) headers["Content-Type"] = "application/json";
    if (changesState) headers["X-XSRF-TOKEN"] = await fetchCsrfToken(attempt > 0);

    const response = await send(path, {
      method,
      credentials: "include",
      headers,
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
    });

    if (response.ok) {
      return response.status === 204 ? (undefined as T) : ((await response.json()) as T);
    }

    const error = await toApiError(response);
    if (changesState && attempt === 0 && error.status === 403 && error.code === "CSRF_INVALID") {
      csrfTokenCache = null;
      continue;
    }
    if (error.status === 401 && !options.skipUnauthorizedHandler) unauthorizedHandler?.();
    throw error;
  }
  throw new ApiClientError("Unable to complete the request", 500);
}

const getJson = <T>(path: string, options: Omit<RequestOptions, "method" | "body"> = {}) => request<T>(path, options);
const postJson = <T>(path: string, body?: unknown, options: Omit<RequestOptions, "method" | "body"> = {}) =>
  request<T>(path, { ...options, method: "POST", body });

const seg = (value: string | number) => encodeURIComponent(String(value));

/* ------------------------------------------------------------------------------------------------
 * System
 * ---------------------------------------------------------------------------------------------- */

export function fetchSystemHealth(): Promise<SystemHealth> {
  return getJson<SystemHealth>("/api/v1/system/health");
}

export function fetchSystemReadiness(): Promise<SystemReadiness> {
  return getJson<SystemReadiness>("/api/v1/system/ready");
}

/* ------------------------------------------------------------------------------------------------
 * Review jobs
 * ---------------------------------------------------------------------------------------------- */

export function fetchReviewJobs(): Promise<ReviewJob[]> {
  return getJson<ReviewJob[]>("/api/v1/jobs");
}

export function fetchConnectedRepositories(): Promise<ConnectedRepository[]> {
  return getJson<ConnectedRepository[]>("/api/v1/repositories");
}

export function fetchReviewResult(jobId: string): Promise<ReviewResult> {
  return getJson<ReviewResult>(`/api/v1/jobs/${seg(jobId)}/review`);
}

export function fetchJobFindings(jobId: string, severity?: string, agentType?: string): Promise<ReviewFinding[]> {
  const params = new URLSearchParams();
  if (severity) params.append("severity", severity);
  if (agentType) params.append("agentType", agentType);
  const query = params.toString() ? `?${params.toString()}` : "";
  return getJson<ReviewFinding[]>(`/api/v1/jobs/${seg(jobId)}/findings${query}`);
}

export function fetchRiskAssessment(jobId: string): Promise<RiskAssessment> {
  return getJson<RiskAssessment>(`/api/v1/jobs/${seg(jobId)}/risk`);
}

export function fetchRiskAssessmentHistory(jobId: string): Promise<RiskAssessment[]> {
  return getJson<RiskAssessment[]>(`/api/v1/jobs/${seg(jobId)}/risk/history`);
}

/* ------------------------------------------------------------------------------------------------
 * Authentication
 * ---------------------------------------------------------------------------------------------- */

export interface SessionUser {
  userId: string;
  email: string;
  fullName: string;
  role: string;
  connectedInstallationsCount: number;
}

export function fetchCurrentUser(): Promise<SessionUser> {
  return getJson<SessionUser>("/api/v1/auth/me", { skipUnauthorizedHandler: true });
}

export function registerUser(input: { email: string; password: string; fullName: string }): Promise<SessionUser> {
  return postJson<SessionUser>("/api/v1/auth/register", input, { skipUnauthorizedHandler: true });
}

export function loginUser(input: { email: string; password: string }): Promise<SessionUser> {
  return postJson<SessionUser>("/api/v1/auth/login", input, { skipUnauthorizedHandler: true });
}

export async function logoutUser(): Promise<void> {
  try {
    await postJson<void>("/api/v1/auth/logout", undefined, { skipUnauthorizedHandler: true });
  } finally {
    // The backend clears the session and cookies on logout, so any cached CSRF token is now stale.
    resetCsrfToken();
  }
}

/* ------------------------------------------------------------------------------------------------
 * GitHub
 * ---------------------------------------------------------------------------------------------- */

export interface GitHubInstallation { id: number; accountLogin: string | null; accountType: string | null; targetType: string | null; repositorySelection: string | null }
export interface GitHubRepository { id: number; name: string; fullName: string; ownerLogin: string; description: string | null; htmlUrl: string | null; defaultBranch: string; privateRepository: boolean; fork: boolean }
export interface GitHubPullRequest { id: number; number: number; title: string; state: string; authorLogin: string; htmlUrl: string; baseRef: string; headRef: string; headSha: string; updatedAt: string | null; additions: number; deletions: number; changedFiles: number }
export interface GitHubPullRequestFile { filename: string; previousFilename: string | null; status: string; additions: number; deletions: number; changes: number; sha: string; patch: string | null }

export function fetchGitHubInstallations(): Promise<GitHubInstallation[]> {
  return getJson<GitHubInstallation[]>("/api/v1/github/installations");
}

export function fetchInstallationRepositories(installationId: number): Promise<GitHubRepository[]> {
  return getJson<GitHubRepository[]>(`/api/v1/github/installations/${seg(installationId)}/repositories`);
}

export function fetchPullRequests(owner: string, repo: string, installationId: number): Promise<GitHubPullRequest[]> {
  return getJson<GitHubPullRequest[]>(`/api/v1/github/repositories/${seg(owner)}/${seg(repo)}/pull-requests?installationId=${seg(installationId)}`);
}

export function fetchPullRequestFiles(owner: string, repo: string, number: number, installationId: number): Promise<GitHubPullRequestFile[]> {
  return getJson<GitHubPullRequestFile[]>(`/api/v1/github/repositories/${seg(owner)}/${seg(repo)}/pull-requests/${seg(number)}/files?installationId=${seg(installationId)}`);
}

export function connectGitHub(): Promise<{ installUrl: string; state: string }> {
  return getJson<{ installUrl: string; state: string }>("/api/v1/auth/github/connect");
}

export function startReview(input: { installationId: number; owner: string; repo: string; prNumber: number; selectedFiles: string[] }): Promise<ReviewJob> {
  return postJson<ReviewJob>("/api/v1/jobs/trigger", input);
}
