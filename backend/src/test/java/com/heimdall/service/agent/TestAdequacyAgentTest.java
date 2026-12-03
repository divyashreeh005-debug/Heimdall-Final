package com.heimdall.service.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.ChangeType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.VerificationStatus;
import com.heimdall.service.llm.LlmException;
import com.heimdall.service.llm.LlmProvider;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class TestAdequacyAgentTest {

    private LlmProvider mockLlm;
    private ObjectMapper objectMapper;
    private TestAdequacyAgent agent;

    @BeforeEach
    void setUp() {
        mockLlm = Mockito.mock(LlmProvider.class);
        objectMapper = new ObjectMapper();
        agent = new TestAdequacyAgent(mockLlm, objectMapper);
    }

    private AgentInput createSampleInput(List<AgentContextFile> files) {
        return new AgentInput(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "acme/billing-service",
                UUID.randomUUID(),
                15,
                "base-sha-111",
                "head-sha-222",
                "pull_request.opened",
                files,
                Duration.ofSeconds(30),
                100000,
                10
        );
    }

    @Test
    void parsesValidFindingsResponse() {
        String sourceContent =
                "public BigDecimal applyDiscount(BigDecimal total, int percent) {\n"
              + "    if (percent < 0 || percent > 100) {\n"
              + "        throw new IllegalArgumentException(\"Invalid percent\");\n"
              + "    }\n"
              + "    return total.subtract(total.multiply(BigDecimal.valueOf(percent)).divide(BigDecimal.valueOf(100)));\n"
              + "}\n";

        String patchSnippet = "+ if (percent < 0 || percent > 100) {";

        AgentContextFile file = new AgentContextFile(
                "src/main/java/DiscountCalculator.java",
                ChangeType.MODIFIED,
                "java",
                "10-16",
                "10-16",
                sourceContent,
                patchSnippet,
                sourceContent.length()
        );

        AgentInput input = createSampleInput(List.of(file));

        String modelResponse = """
                {
                  "findings": [
                    {
                      "title": "Untested invalid discount percentage boundary",
                      "description": "No unit test covers negative or >100 percent inputs throwing IllegalArgumentException",
                      "severity": "MEDIUM",
                      "confidence": 0.92,
                      "filePath": "src/main/java/DiscountCalculator.java",
                      "startLine": 11,
                      "endLine": 13,
                      "evidenceSnippet": "if (percent < 0 || percent > 100) {",
                      "reasoningSummary": "Boundary validation branch was added without corresponding unit tests",
                      "suggestedRemediation": "Add unit tests verifying IllegalArgumentException for percent < 0 and percent > 100"
                    }
                  ]
                }
                """;

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(modelResponse));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.agentType()).isEqualTo(AgentType.TEST_ADEQUACY);
        assertThat(result.agentId()).isEqualTo(TestAdequacyAgent.AGENT_ID);
        assertThat(result.findings()).hasSize(1);

        ReviewFinding finding = result.findings().get(0);
        assertThat(finding.title()).isEqualTo("Untested invalid discount percentage boundary");
        assertThat(finding.severity()).isEqualTo(FindingSeverity.MEDIUM);
        assertThat(finding.confidence()).isEqualTo(0.92);
        assertThat(finding.filePath()).isEqualTo("src/main/java/DiscountCalculator.java");
        assertThat(finding.startLine()).isEqualTo(11);
        assertThat(finding.endLine()).isEqualTo(13);
        assertThat(finding.evidenceSnippet()).isEqualTo("if (percent < 0 || percent > 100) {");
        assertThat(finding.verificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
    }

    @Test
    void handlesEmptyFindingsResponse() {
        AgentContextFile file = new AgentContextFile(
                "src/test/java/DiscountCalculatorTest.java",
                ChangeType.MODIFIED,
                "java",
                "1-10",
                "1-10",
                "@Test void appliesDiscount() {}",
                "+ @Test void appliesDiscount() {}",
                30
        );

        AgentInput input = createSampleInput(List.of(file));

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture("{\"findings\": []}"));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.agentType()).isEqualTo(AgentType.TEST_ADEQUACY);
        assertThat(result.agentId()).isEqualTo(TestAdequacyAgent.AGENT_ID);
        assertThat(result.findings()).isEmpty();
        assertThat(result.errorMessage()).isNull();
    }

    @Test
    void propagatesTimeoutFailure() {
        AgentContextFile file = new AgentContextFile(
                "src/main/java/App.java",
                ChangeType.MODIFIED,
                "java",
                "1-2",
                "1-2",
                "code",
                "code",
                4
        );

        AgentInput input = createSampleInput(List.of(file));

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(
                        new LlmException("DEADLINE_EXCEEDED: inference timed out after 30000ms")));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.FAILED);
        assertThat(result.agentType()).isEqualTo(AgentType.TEST_ADEQUACY);
        assertThat(result.agentId()).isEqualTo(TestAdequacyAgent.AGENT_ID);
        assertThat(result.errorMessage()).contains("DEADLINE_EXCEEDED");
        assertThat(result.findings()).isEmpty();
    }
}
