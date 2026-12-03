import { fireEvent, render, screen } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { ReviewDetailPage } from "./ReviewDetailPage";
import * as client from "../api/client";
import { ApiClientError, ReviewResult, RiskAssessment } from "../api/types";

const mockSampleResult: ReviewResult = {
  jobId: "00000000-0000-0000-0000-000000000001",
  repositoryFullName: "acme-corp/analytics",
  prNumber: 42,
  prTitle: "Optimize score aggregation loop",
  prAuthor: "alex-dev",
  prHtmlUrl: "https://github.com/acme-corp/analytics/pull/42",
  prState: "open",
  headSha: "head1234567890",
  baseSha: "base9876543210",
  triggerEvent: "pull_request.opened",
  jobStatus: "COMPLETED",
  reviewStatus: "COMPLETED",
  createdAt: "2026-10-30T10:00:00Z",
  completedAt: "2026-10-30T10:00:25Z",
  errorMessage: null,
  contextSummary: {
    totalFilesChanged: 2,
    retrievedFilesCount: 2,
    totalContextBytes: 4096,
    truncated: false,
    truncationReason: null
  },
  executions: [
    {
      id: "exec-1",
      jobId: "00000000-0000-0000-0000-000000000001",
      agentId: "bug-detection-agent",
      agentType: "BUG",
      status: "SUCCESS",
      startedAt: "2026-10-30T10:00:01Z",
      completedAt: "2026-10-30T10:00:15Z",
      durationMs: 14000,
      errorMessage: null,
      findingsCount: 1
    },
    {
      id: "exec-2",
      jobId: "00000000-0000-0000-0000-000000000001",
      agentId: "security-review-agent",
      agentType: "SECURITY",
      status: "SUCCESS",
      startedAt: "2026-10-30T10:00:01Z",
      completedAt: "2026-10-30T10:00:20Z",
      durationMs: 19000,
      errorMessage: null,
      findingsCount: 1
    }
  ],
  findings: [
    {
      id: "f-1",
      executionId: "exec-1",
      jobId: "00000000-0000-0000-0000-000000000001",
      agentType: "BUG",
      title: "Off-by-one array boundary error",
      description: "Loop index condition exceeds array bounds",
      severity: "CRITICAL",
      confidence: 0.95,
      filePath: "src/main/Calculator.java",
      startLine: 12,
      endLine: 13,
      evidenceSnippet: "for (int i = 0; i <= values.length; i++)",
      reasoningSummary: "Index access at length causes ArrayIndexOutOfBoundsException",
      suggestedRemediation: "Change <= to <",
      verificationStatus: "UNVERIFIED",
      createdAt: "2026-10-30T10:00:15Z"
    },
    {
      id: "f-2",
      executionId: "exec-2",
      jobId: "00000000-0000-0000-0000-000000000001",
      agentType: "SECURITY",
      title: "SQL Query Injection vulnerability",
      description: "Raw string concatenation in query",
      severity: "HIGH",
      confidence: 0.9,
      filePath: "src/main/AccountRepo.java",
      startLine: 24,
      endLine: 25,
      evidenceSnippet: "String q = 'SELECT * FROM u WHERE id = ' + id;",
      reasoningSummary: "Unsanitized user input concatenated to SQL statement",
      suggestedRemediation: "Use parameterized prepared statements",
      verificationStatus: "UNVERIFIED",
      createdAt: "2026-10-30T10:00:20Z"
    }
  ],
  metrics: {
    totalFindings: 2,
    criticalCount: 1,
    highCount: 1,
    mediumCount: 0,
    lowCount: 0,
    unverifiedCount: 2,
    verifiedCount: 0
  },
  affectedFiles: ["src/main/AccountRepo.java", "src/main/Calculator.java"],
  riskAssessment: null
};


describe("ReviewDetailPage", () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  const renderWithRoute = (jobId: string) => {
    return render(
      <MemoryRouter initialEntries={[`/jobs/${jobId}`]}>
        <Routes>
          <Route path="/jobs/:jobId" element={<ReviewDetailPage />} />
        </Routes>
      </MemoryRouter>
    );
  };

  it("renders 404 state when review job is not found", async () => {
    vi.spyOn(client, "fetchReviewResult").mockRejectedValue(new ApiClientError("Not Found", 404));

    renderWithRoute("non-existent-id");

    expect(await screen.findByText("Review job does not exist")).toBeInTheDocument();
    expect(screen.getByText(/could not be found in the database/i)).toBeInTheDocument();
    expect(screen.getByText("Return to review jobs")).toBeInTheDocument();
  });

  it("renders review overview, executions, and findings correctly", async () => {
    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(mockSampleResult);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    // Overview
    expect(await screen.findByText("acme-corp/analytics")).toBeInTheDocument();
    expect(screen.getByText("#42")).toBeInTheDocument();
    expect(screen.getByText("Optimize score aggregation loop")).toBeInTheDocument();
    expect(screen.getByText(/@alex-dev/)).toBeInTheDocument();

    // Executions
    expect(screen.getAllByText("Bug Detection Agent").length).toBeGreaterThanOrEqual(1);
    expect(screen.getAllByText("Security Review Agent").length).toBeGreaterThanOrEqual(1);

    // Findings
    expect(screen.getByText("Off-by-one array boundary error")).toBeInTheDocument();
    expect(screen.getByText("SQL Query Injection vulnerability")).toBeInTheDocument();
    expect(screen.getByText("for (int i = 0; i <= values.length; i++)")).toBeInTheDocument();
    expect(screen.getByText("Change <= to <")).toBeInTheDocument();
  });

  it("renders partial agent failure alert when one agent fails", async () => {
    const partialFailureResult: ReviewResult = {
      ...mockSampleResult,
      reviewStatus: "PARTIALLY_FAILED",
      executions: [
        mockSampleResult.executions[0],
        {
          ...mockSampleResult.executions[1],
          status: "FAILED",
          errorMessage: "Inference endpoint timed out after 30000ms",
          findingsCount: 0
        }
      ]
    };

    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(partialFailureResult);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("Partial Agent Execution Failure")).toBeInTheDocument();
    expect(screen.getByText("Inference endpoint timed out after 30000ms")).toBeInTheDocument();
    // Findings from successful agent are still rendered
    expect(screen.getByText("Off-by-one array boundary error")).toBeInTheDocument();
  });

  it("renders honest clean empty state when no findings were detected", async () => {
    const zeroFindingsResult: ReviewResult = {
      ...mockSampleResult,
      findings: [],
      metrics: {
        totalFindings: 0,
        criticalCount: 0,
        highCount: 0,
        mediumCount: 0,
        lowCount: 0,
        unverifiedCount: 0,
        verifiedCount: 0
      },
      affectedFiles: []
    };

    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(zeroFindingsResult);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("No review findings detected")).toBeInTheDocument();
  });

  it("filters findings by severity", async () => {
    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(mockSampleResult);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("Off-by-one array boundary error")).toBeInTheDocument();
    expect(screen.getByText("SQL Query Injection vulnerability")).toBeInTheDocument();

    const severitySelect = screen.getByLabelText("Filter by severity");
    fireEvent.change(severitySelect, { target: { value: "CRITICAL" } });

    // CRITICAL is shown, HIGH is filtered out
    expect(screen.getByText("Off-by-one array boundary error")).toBeInTheDocument();
    expect(screen.queryByText("SQL Query Injection vulnerability")).not.toBeInTheDocument();
  });

  it("filters findings by agent", async () => {
    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(mockSampleResult);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("Off-by-one array boundary error")).toBeInTheDocument();

    const agentSelect = screen.getByLabelText("Filter by agent");
    fireEvent.change(agentSelect, { target: { value: "SECURITY" } });

    // Only Security finding is shown
    expect(screen.queryByText("Off-by-one array boundary error")).not.toBeInTheDocument();
    expect(screen.getByText("SQL Query Injection vulnerability")).toBeInTheDocument();
  });

  it("renders error state when backend API fails", async () => {
    vi.spyOn(client, "fetchReviewResult").mockRejectedValue(new Error("Network connection dropped"));

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("Unable to retrieve review results")).toBeInTheDocument();
    expect(screen.getByText("Retry connection")).toBeInTheDocument();
  });

  it("renders BLOCK risk decision card with reasons and rules", async () => {
    const blockResult: ReviewResult = {
      ...mockSampleResult,
      riskAssessment: {
        id: "risk-1",
        jobId: mockSampleResult.jobId,
        repositoryId: "repo-1",
        decision: "BLOCK",
        riskLevel: "CRITICAL",
        riskScore: 85,
        decisionReasons: [
          "Verified critical defect in src/main/Calculator.java:L12-L13 (Off-by-one array boundary error)."
        ],
        contributingFindingIds: ["f-1"],
        appliedRuleIdentifiers: ["RULE_BLOCK_VERIFIED_CRITICAL"],
        commitSha: mockSampleResult.headSha,
        engineVersion: "1.0.0",
        isCurrent: true,
        assessedAt: "2026-10-30T10:00:25Z"
      }
    };

    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(blockResult);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("BLOCK")).toBeInTheDocument();
    expect(screen.getByText("Level: CRITICAL")).toBeInTheDocument();
    expect(screen.getByText("Score: 85/100")).toBeInTheDocument();
    expect(screen.getByText("RULE_BLOCK_VERIFIED_CRITICAL")).toBeInTheDocument();
    expect(
      screen.getByText(
        "Verified critical defect in src/main/Calculator.java:L12-L13 (Off-by-one array boundary error)."
      )
    ).toBeInTheDocument();
  });

  it("renders REVIEW risk decision card when unverified findings exist", async () => {
    const reviewResult: ReviewResult = {
      ...mockSampleResult,
      riskAssessment: {
        id: "risk-2",
        jobId: mockSampleResult.jobId,
        repositoryId: "repo-1",
        decision: "REVIEW",
        riskLevel: "MEDIUM",
        riskScore: 45,
        decisionReasons: [
          "Unverified critical candidate finding in src/main/Calculator.java:L12-L13. Engineering review required."
        ],
        contributingFindingIds: ["f-1"],
        appliedRuleIdentifiers: ["RULE_REVIEW_UNVERIFIED_HIGH_RISK"],
        commitSha: mockSampleResult.headSha,
        engineVersion: "1.0.0",
        isCurrent: true,
        assessedAt: "2026-10-30T10:00:25Z"
      }
    };

    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(reviewResult);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("REVIEW")).toBeInTheDocument();
    expect(screen.getByText("Level: MEDIUM")).toBeInTheDocument();
    expect(screen.getByText("Score: 45/100")).toBeInTheDocument();
    expect(screen.getByText("RULE_REVIEW_UNVERIFIED_HIGH_RISK")).toBeInTheDocument();
  });

  it("renders MERGE risk decision card when review is clean and verified", async () => {
    const mergeResult: ReviewResult = {
      ...mockSampleResult,
      findings: [],
      riskAssessment: {
        id: "risk-3",
        jobId: mockSampleResult.jobId,
        repositoryId: "repo-1",
        decision: "MERGE",
        riskLevel: "LOW",
        riskScore: 0,
        decisionReasons: [
          "All required review agents completed successfully, context is complete, and no blocking or unverified issues were detected. Merge permitted under policy."
        ],
        contributingFindingIds: [],
        appliedRuleIdentifiers: ["RULE_MERGE_CLEAN_VERIFIED"],
        commitSha: mockSampleResult.headSha,
        engineVersion: "1.0.0",
        isCurrent: true,
        assessedAt: "2026-10-30T10:00:25Z"
      }
    };

    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(mergeResult);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("MERGE")).toBeInTheDocument();
    expect(screen.getByText("Level: LOW")).toBeInTheDocument();
    expect(screen.getByText("Score: 0/100")).toBeInTheDocument();
    expect(screen.getByText(/RULE_MERGE_CLEAN_VERIFIED/)).toBeInTheDocument();
  });

  it("renders contributing findings breakdown and rule explainability", async () => {
    const reviewResult: ReviewResult = {
      ...mockSampleResult,
      riskAssessment: {
        id: "risk-4",
        jobId: mockSampleResult.jobId,
        repositoryId: "repo-1",
        decision: "BLOCK",
        riskLevel: "CRITICAL",
        riskScore: 90,
        decisionReasons: [
          "Verified critical defect in src/main/Calculator.java:L12-L13. Merge blocked under policy."
        ],
        contributingFindingIds: ["f-1"],
        appliedRuleIdentifiers: ["RULE_BLOCK_VERIFIED_CRITICAL"],
        commitSha: mockSampleResult.headSha,
        engineVersion: "1.0.0",
        isCurrent: true,
        assessedAt: "2026-10-30T10:00:25Z"
      }
    };

    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(reviewResult);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("BLOCK")).toBeInTheDocument();
    expect(screen.getByText("Contributing Findings (1)")).toBeInTheDocument();
    expect(screen.getByText("Deterministic Rule Explainability")).toBeInTheDocument();
    expect(screen.getByText("Verified Critical Defect Guard")).toBeInTheDocument();
  });

  it("toggles assessment history timeline and shows comparison diff", async () => {
    const reviewResult: ReviewResult = {
      ...mockSampleResult,
      riskAssessment: {
        id: "risk-curr",
        jobId: mockSampleResult.jobId,
        repositoryId: "repo-1",
        decision: "REVIEW",
        riskLevel: "MEDIUM",
        riskScore: 35,
        decisionReasons: ["Pending review."],
        contributingFindingIds: [],
        appliedRuleIdentifiers: ["RULE_REVIEW_UNVERIFIED_LOW_RISK"],
        commitSha: mockSampleResult.headSha,
        engineVersion: "1.0.0",
        isCurrent: true,
        assessedAt: "2026-10-30T10:05:00Z"
      }
    };

    const historyMock: RiskAssessment[] = [
      reviewResult.riskAssessment!,
      {
        id: "risk-prev",
        jobId: mockSampleResult.jobId,
        repositoryId: "repo-1",
        decision: "BLOCK",
        riskLevel: "CRITICAL",
        riskScore: 85,
        decisionReasons: ["Previous blocking defect."],
        contributingFindingIds: ["f-1"],
        appliedRuleIdentifiers: ["RULE_BLOCK_VERIFIED_CRITICAL"],
        commitSha: "head0000000000",
        engineVersion: "1.0.0",
        isCurrent: false,
        assessedAt: "2026-10-30T10:00:00Z"
      }
    ];

    vi.spyOn(client, "fetchReviewResult").mockResolvedValue(reviewResult);
    const historySpy = vi.spyOn(client, "fetchRiskAssessmentHistory").mockResolvedValue(historyMock);

    renderWithRoute("00000000-0000-0000-0000-000000000001");

    expect(await screen.findByText("Assessment History")).toBeInTheDocument();
    fireEvent.click(screen.getByText("Assessment History"));

    expect(historySpy).toHaveBeenCalledWith("00000000-0000-0000-0000-000000000001");
    expect(await screen.findByText("Immutable Assessment History Timeline")).toBeInTheDocument();
    expect(screen.getByText("CURRENT")).toBeInTheDocument();
    expect(screen.getByText("HISTORICAL")).toBeInTheDocument();

    // Click compare on the historical assessment
    fireEvent.click(screen.getByText("Compare"));
    expect(screen.getByText("Assessment Comparison vs Current")).toBeInTheDocument();
  });
});
