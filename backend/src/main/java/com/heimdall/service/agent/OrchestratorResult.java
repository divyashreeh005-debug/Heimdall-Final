package com.heimdall.service.agent;

import com.heimdall.common.AgentExecutionStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record OrchestratorResult(
        UUID jobId,
        List<AgentResult> agentResults,
        Instant startedAt,
        Instant completedAt,
        Duration duration,
        int successfulAgents,
        int failedAgents,
        int timedOutAgents,
        int totalFindings
) {
    public OrchestratorResult {
        Objects.requireNonNull(jobId, "jobId must not be null");
        Objects.requireNonNull(startedAt, "startedAt must not be null");
        if (completedAt == null) {
            completedAt = Instant.now();
        }
        if (duration == null) {
            duration = Duration.between(startedAt, completedAt);
        }
        agentResults = agentResults == null ? List.of() : List.copyOf(agentResults);
    }

    public static OrchestratorResult of(UUID jobId, Instant startedAt, Instant completedAt, List<AgentResult> results) {
        int success = 0;
        int failed = 0;
        int timedOut = 0;
        int findings = 0;

        for (AgentResult r : results) {
            if (r.status() == AgentExecutionStatus.SUCCESS) {
                success++;
            } else if (r.status() == AgentExecutionStatus.TIMED_OUT) {
                timedOut++;
            } else {
                failed++;
            }
            findings += r.findings().size();
        }

        return new OrchestratorResult(
                jobId,
                results,
                startedAt,
                completedAt,
                Duration.between(startedAt, completedAt),
                success,
                failed,
                timedOut,
                findings
        );
    }
}
