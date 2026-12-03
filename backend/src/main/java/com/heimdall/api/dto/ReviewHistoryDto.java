package com.heimdall.api.dto;

import java.time.Instant;
import java.util.UUID;

public record ReviewHistoryDto(
        UUID jobId,
        String repositoryFullName,
        int prNumber,
        String prTitle,
        String riskDecision,
        String status,
        Instant createdAt,
        Instant completedAt
) {
}
