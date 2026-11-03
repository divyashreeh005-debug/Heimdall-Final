package com.heimdall.service.agent;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public record AgentResult(
        UUID executionId,
        String agentId,
        AgentType agentType,
        AgentExecutionStatus status,
        Instant startedAt,
        Instant completedAt,
        Duration duration,
        List<ReviewFinding> findings,
        String errorMessage,
        Map<String, Object> metadata
) {
    public AgentResult {
        Objects.requireNonNull(executionId, "executionId must not be null");
        Objects.requireNonNull(agentId, "agentId must not be null");
        Objects.requireNonNull(agentType, "agentType must not be null");
        Objects.requireNonNull(status, "status must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");

        if (completedAt == null) {
            completedAt = Instant.now();
        }
        if (duration == null) {
            duration = Duration.between(startedAt, completedAt);
        }

        findings = findings == null ? List.of() : List.copyOf(findings);
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);

        // Sanitize error message to ensure no secrets or stack traces with raw tokens leak
        if (errorMessage != null) {
            errorMessage = sanitizeErrorMessage(errorMessage);
        }
    }

    private static String sanitizeErrorMessage(String msg) {
        if (msg == null) {
            return null;
        }
        // Truncate overly long error messages to reasonable length
        String sanitized = msg.length() > 2000 ? msg.substring(0, 2000) + "... [truncated]" : msg;
        // Strip common sensitive token patterns if any
        return sanitized.replaceAll("(?i)(ghp_[a-zA-Z0-9]{36}|github_pat_[a-zA-Z0-9_]{82}|bearer\\s+[a-zA-Z0-9._-]+)", "[REDACTED]");
    }

    public static AgentResult success(UUID executionId, String agentId, AgentType agentType,
                                      Instant startedAt, Instant completedAt, List<ReviewFinding> findings) {
        return new AgentResult(
                executionId,
                agentId,
                agentType,
                AgentExecutionStatus.SUCCESS,
                startedAt,
                completedAt,
                Duration.between(startedAt, completedAt),
                findings,
                null,
                Map.of()
        );
    }

    public static AgentResult failure(UUID executionId, String agentId, AgentType agentType,
                                      Instant startedAt, Instant completedAt, String errorMessage) {
        return new AgentResult(
                executionId,
                agentId,
                agentType,
                AgentExecutionStatus.FAILED,
                startedAt,
                completedAt,
                Duration.between(startedAt, completedAt),
                List.of(),
                errorMessage,
                Map.of()
        );
    }

    public static AgentResult timedOut(UUID executionId, String agentId, AgentType agentType,
                                       Instant startedAt, Instant completedAt, Duration timeoutLimit) {
        return new AgentResult(
                executionId,
                agentId,
                agentType,
                AgentExecutionStatus.TIMED_OUT,
                startedAt,
                completedAt,
                Duration.between(startedAt, completedAt),
                List.of(),
                "Agent execution timed out after " + timeoutLimit.toMillis() + "ms",
                Map.of("timeoutMs", timeoutLimit.toMillis())
        );
    }

    public static AgentResult cancelled(UUID executionId, String agentId, AgentType agentType,
                                         Instant startedAt, Instant completedAt, String reason) {
        return new AgentResult(
                executionId,
                agentId,
                agentType,
                AgentExecutionStatus.CANCELLED,
                startedAt,
                completedAt,
                Duration.between(startedAt, completedAt),
                List.of(),
                reason,
                Map.of()
        );
    }
}
