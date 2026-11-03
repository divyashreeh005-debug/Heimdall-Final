package com.heimdall.api.dto;

import java.time.Instant;
import java.util.UUID;

public record ReviewFindingDto(
        UUID id,
        UUID executionId,
        UUID jobId,
        String agentType,
        String title,
        String description,
        String severity,
        double confidence,
        String filePath,
        int startLine,
        int endLine,
        String evidenceSnippet,
        String reasoningSummary,
        String suggestedRemediation,
        String verificationStatus,
        Instant createdAt
) {
}
