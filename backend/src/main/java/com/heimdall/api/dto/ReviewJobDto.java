package com.heimdall.api.dto;

import java.time.Instant;
import java.util.UUID;

public record ReviewJobDto(
        UUID id,
        String repositoryFullName,
        int prNumber,
        String headSha,
        String baseSha,
        String triggerEvent,
        String status,
        int attemptCount,
        String errorMessage,
        Integer diffSizeBytes,
        boolean diffTruncated,
        Instant createdAt,
        Instant completedAt
) {
}
