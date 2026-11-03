package com.heimdall.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record PullRequestContextDto(
        UUID id,
        UUID jobId,
        String repositoryFullName,
        int prNumber,
        String baseSha,
        String headSha,
        int totalFilesChanged,
        int retrievedFilesCount,
        int totalContextBytes,
        boolean truncated,
        String truncationReason,
        Instant createdAt,
        List<ContextFileEntryDto> files
) {
}
