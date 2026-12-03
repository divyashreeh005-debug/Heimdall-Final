// ============================================================================
// System / Health Contracts
// ============================================================================

export type ComponentStatus = "UP" | "DOWN";

export interface HealthCheck {
  name: string;
  status: ComponentStatus;
  detail: string;
}

export interface UpcomingCapability {
  id: string;
  title: string;
  phase: string;
  status: string;
  description: string;
}

export interface SystemHealth {
  application: string;
  version: string;
  phase: string;
  status: ComponentStatus;
  timestamp: string;
  checks: HealthCheck[];
  upcomingCapabilities: UpcomingCapability[];
}

export interface SystemReadiness {
  status: ComponentStatus;
  timestamp: string;
  checks: HealthCheck[];
}

// ============================================================================
// Auth & User Contracts
// ============================================================================

export interface CurrentUser {
  userId: string;
  email: string;
  fullName: string;
  role: string;
  connectedInstallationsCount: number;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export type AuthResponse = CurrentUser;

// ============================================================================
// Repository & Job Contracts
// ============================================================================

export type JobStatus = "QUEUED" | "IN_PROGRESS" | "COMPLETED" | "FAILED";

export interface ConnectedRepository {
  id: string;
  githubRepoId: number;
  fullName: string;
  defaultBranch: string;
  installationId: number;
  createdAt: string;
}

export interface ReviewJob {
  id: string;
  repositoryFullName: string;
  prNumber: number;
  headSha: string;
  baseSha: string;
  triggerEvent: string;
  status: JobStatus;
  attemptCount: number;
  errorMessage: string | null;
  diffSizeBytes: number | null;
  diffTruncated: boolean;
  createdAt: string;
  completedAt: string | null;
}

// ============================================================================
// Review Result Contracts
// ============================================================================

export type FindingSeverity = "CRITICAL" | "HIGH" | "MEDIUM" | "LOW" | "INFO";
export type AgentType = "BUG" | "SECURITY" | "TEST_ADEQUACY" | "IMPACT" | "CUSTOM";
export type AgentExecutionStatus =
  | "QUEUED"
  | "IN_PROGRESS"
  | "SUCCESS"
  | "FAILED"
  | "TIMED_OUT"
  | "CANCELLED";
export type VerificationStatus = "UNVERIFIED" | "VERIFIED" | "REJECTED";
export type ReviewStatus =
  | "QUEUED"
  | "IN_PROGRESS"
  | "COMPLETED"
  | "PARTIALLY_FAILED"
  | "FAILED";

export interface AgentExecution {
  id: string;
  jobId: string;
  agentId: string;
  agentType: AgentType;
  status: AgentExecutionStatus;
  startedAt: string;
  completedAt: string | null;
  durationMs: number | null;
  errorMessage: string | null;
  findingsCount: number;
}

export interface ReviewFinding {
  id: string;
  executionId: string;
  jobId: string;
  agentType: AgentType;
  title: string;
  description: string;
  severity: FindingSeverity;
  confidence: number;
  filePath: string;
  startLine: number;
  endLine: number;
  evidenceSnippet: string;
  reasoningSummary: string;
  suggestedRemediation: string;
  verificationStatus: VerificationStatus;
  createdAt: string;
}

export interface ContextSummary {
  totalFilesChanged: number;
  retrievedFilesCount: number;
  totalContextBytes: number;
  truncated: boolean;
  truncationReason: string | null;
}

export interface ReviewMetrics {
  totalFindings: number;
  criticalCount: number;
  highCount: number;
  mediumCount: number;
  lowCount: number;
  unverifiedCount: number;
  verifiedCount: number;
}

// ============================================================================
// Risk Assessment Contracts
// ============================================================================

export type RiskDecision = "MERGE" | "REVIEW" | "BLOCK";
export type RiskLevel = "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";

export interface RiskAssessment {
  id: string;
  jobId: string;
  repositoryId: string;
  decision: RiskDecision;
  riskLevel: RiskLevel;
  riskScore: number;
  decisionReasons: string[];
  contributingFindingIds: string[];
  appliedRuleIdentifiers: string[];
  commitSha: string;
  engineVersion: string;
  isCurrent: boolean;
  assessedAt: string;
}

// ============================================================================
// Full Review Result
// ============================================================================

export interface ReviewResult {
  jobId: string;
  repositoryFullName: string;
  prNumber: number;
  prTitle: string;
  prAuthor: string;
  prHtmlUrl: string | null;
  prState: string;
  headSha: string;
  baseSha: string;
  triggerEvent: string;
  jobStatus: JobStatus;
  reviewStatus: ReviewStatus;
  createdAt: string;
  completedAt: string | null;
  errorMessage: string | null;
  contextSummary: ContextSummary;
  executions: AgentExecution[];
  findings: ReviewFinding[];
  metrics: ReviewMetrics;
  affectedFiles: string[];
  riskAssessment: RiskAssessment | null;
}

// ============================================================================
// GitHub Integration Contracts
// ============================================================================

export interface GitHubInstallation {
  id: number;
  accountLogin: string;
  accountType: string;
  targetType: string;
  repositorySelection: string;
}

export interface GitHubRepository {
  id: number;
  name: string;
  fullName: string;
  ownerLogin: string;
  description: string | null;
  htmlUrl: string | null;
  defaultBranch: string;
  privateRepository: boolean;
  fork: boolean;
}

export interface GitHubPullRequest {
  id: number;
  number: number;
  title: string;
  state: string;
  authorLogin: string;
  htmlUrl: string;
  baseRef: string;
  headRef: string;
  headSha: string;
  updatedAt: string | null;
  additions: number;
  deletions: number;
  changedFiles: number;
}

export interface GitHubPullRequestFile {
  filename: string;
  previousFilename: string | null;
  status: string;
  additions: number;
  deletions: number;
  changes: number;
  sha: string;
  patch: string | null;
}

export interface TriggerReviewRequest {
  installationId: number;
  owner: string;
  repo: string;
  prNumber: number;
  selectedFiles: string[];
  selectedAgents?: string[];
}

export interface ConnectGitHubResponse {
  installUrl: string;
  state: string;
}

// ============================================================================
// Error Contract
// ============================================================================

export interface ApiClientErrorOptions {
  code?: string;
  fieldErrors?: Record<string, string>;
}

export class ApiClientError extends Error {
  readonly status: number;
  readonly code?: string;
  readonly fieldErrors: Record<string, string>;

  constructor(
    message: string,
    status: number,
    options: ApiClientErrorOptions = {}
  ) {
    super(message);
    this.name = "ApiClientError";
    this.status = status;
    this.code = options.code;
    this.fieldErrors = options.fieldErrors ?? {};
  }
}