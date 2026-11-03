package com.heimdall.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ReviewResultDto(
        UUID jobId,
        String repositoryFullName,
        int prNumber,
        String prTitle,
        String prAuthor,
        String prHtmlUrl,
        String prState,
        String headSha,
        String baseSha,
        String triggerEvent,
        String jobStatus,
        String reviewStatus,
        Instant createdAt,
        Instant completedAt,
        String errorMessage,
        ContextSummaryDto contextSummary,
        List<AgentExecutionDto> executions,
        List<ReviewFindingDto> findings,
        ReviewMetricsDto metrics,
        List<String> affectedFiles,
        RiskAssessmentDto riskAssessment
) {
}
