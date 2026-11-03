package com.heimdall.service.agent;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentResultTest {

    @Test
    void successResultConstructsCorrectly() {
        UUID executionId = UUID.randomUUID();
        Instant start = Instant.now().minusMillis(200);
        Instant end = Instant.now();

        AgentResult result = AgentResult.success(
                executionId,
                "bug-agent",
                AgentType.BUG,
                start,
                end,
                List.of()
        );

        assertThat(result.executionId()).isEqualTo(executionId);
        assertThat(result.agentId()).isEqualTo("bug-agent");
        assertThat(result.agentType()).isEqualTo(AgentType.BUG);
        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.duration()).isPositive();
        assertThat(result.errorMessage()).isNull();
    }

    @Test
    void failureResultSanitizesSensitiveTokensInErrorMessage() {
        UUID executionId = UUID.randomUUID();
        Instant start = Instant.now().minusMillis(100);
        Instant end = Instant.now();

        String rawError = "Failed to connect to API with token Bearer ghp_1234567890abcdefghijklmnopqrstuvwxyz and secret";
        AgentResult result = AgentResult.failure(
                executionId,
                "security-agent",
                AgentType.SECURITY,
                start,
                end,
                rawError
        );

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.FAILED);
        assertThat(result.errorMessage()).doesNotContain("ghp_1234567890abcdefghijklmnopqrstuvwxyz");
        assertThat(result.errorMessage()).contains("[REDACTED]");
    }

    @Test
    void timedOutResultFormatsCleanly() {
        UUID executionId = UUID.randomUUID();
        Instant start = Instant.now().minusSeconds(30);
        Instant end = Instant.now();

        AgentResult result = AgentResult.timedOut(
                executionId,
                "impact-agent",
                AgentType.IMPACT,
                start,
                end,
                Duration.ofSeconds(30)
        );

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.TIMED_OUT);
        assertThat(result.errorMessage()).contains("timed out after 30000ms");
    }
}
