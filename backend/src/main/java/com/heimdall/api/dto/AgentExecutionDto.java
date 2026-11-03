package com.heimdall.api.dto;

import java.time.Instant;
import java.util.UUID;

public record AgentExecutionDto(
        UUID id,
        UUID jobId,
        String agentId,
        String agentType,
        String status,
        Instant startedAt,
        Instant completedAt,
        Long durationMs,
        String errorMessage,
        int findingsCount
) {
}
