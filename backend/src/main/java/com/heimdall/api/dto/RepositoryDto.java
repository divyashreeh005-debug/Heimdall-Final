package com.heimdall.api.dto;

import java.time.Instant;
import java.util.UUID;

public record RepositoryDto(
        UUID id,
        Long githubRepoId,
        String fullName,
        String defaultBranch,
        Long installationId,
        Instant createdAt
) {
}
