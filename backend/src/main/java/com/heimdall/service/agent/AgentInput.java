package com.heimdall.service.agent;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record AgentInput(
        UUID reviewJobId,
        UUID repositoryId,
        String repositoryFullName,
        UUID pullRequestId,
        int prNumber,
        String baseSha,
        String headSha,
        String triggerEvent,
        List<AgentContextFile> contextFiles,
        Duration executionTimeout,
        long byteBudget,
        int maxFiles
) {
    public AgentInput {
        Objects.requireNonNull(reviewJobId, "reviewJobId must not be null");
        Objects.requireNonNull(repositoryId, "repositoryId must not be null");
        Objects.requireNonNull(repositoryFullName, "repositoryFullName must not be null");
        Objects.requireNonNull(pullRequestId, "pullRequestId must not be null");
        Objects.requireNonNull(baseSha, "baseSha must not be null");
        Objects.requireNonNull(headSha, "headSha must not be null");

        if (executionTimeout == null || executionTimeout.isNegative() || executionTimeout.isZero()) {
            executionTimeout = Duration.ofSeconds(30);
        }

        contextFiles = contextFiles == null ? List.of() : List.copyOf(contextFiles);
    }
}
