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

class ImpactAgentTest {

    private LlmProvider mockLlm;
    private ObjectMapper objectMapper;
    private ImpactAgent agent;

    @BeforeEach
    void setUp() {
        mockLlm = Mockito.mock(LlmProvider.class);
        objectMapper = new ObjectMapper();
        agent = new ImpactAgent(mockLlm, objectMapper);
    }

    private AgentInput createSampleInput(List<AgentContextFile> files) {
        return new AgentInput(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "acme/billing-service",
                UUID.randomUUID(),
                21,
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
                "public UserProfile findUser(String userId) {\n"
              + "    return userRepository.findById(userId).orElse(null);\n"
              + "}\n";

        String patchSnippet = "+ return userRepository.findById(userId).orElse(null);";

        AgentContextFile file = new AgentContextFile(
                "src/main/java/UserLookupService.java",
                ChangeType.MODIFIED,
                "java",
                "12-15",
                "12-15",
                sourceContent,
                patchSnippet,
                sourceContent.length()
        );

        AgentInput input = createSampleInput(List.of(file));

        String modelResponse = """
                {
                  "findings": [
                    {
                      "title": "Nullable return value breaks existing callers",
                      "description": "findUser now returns null instead of throwing when missing, risking NullPointerException in callers",
                      "severity": "HIGH",
                      "confidence": 0.91,
                      "filePath": "src/main/java/UserLookupService.java",
                      "startLine": 13,
                      "endLine": 13,
                      "evidenceSnippet": "return userRepository.findById(userId).orElse(null);",
                      "reasoningSummary": "Changing return contract from non-null to nullable breaks callers expecting non-null UserProfile",
                      "suggestedRemediation": "Return Optional<UserProfile> or keep throwing an explicit NotFoundException"
                    }
                  ]
                }
                """;

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(modelResponse));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.agentType()).isEqualTo(AgentType.IMPACT);
        assertThat(result.agentId()).isEqualTo(ImpactAgent.AGENT_ID);
        assertThat(result.findings()).hasSize(1);

        ReviewFinding finding = result.findings().get(0);
        assertThat(finding.title()).isEqualTo("Nullable return value breaks existing callers");
        assertThat(finding.severity()).isEqualTo(FindingSeverity.HIGH);
        assertThat(finding.confidence()).isEqualTo(0.91);
        assertThat(finding.filePath()).isEqualTo("src/main/java/UserLookupService.java");
        assertThat(finding.startLine()).isEqualTo(13);
        assertThat(finding.endLine()).isEqualTo(13);
        assertThat(finding.evidenceSnippet()).isEqualTo("return userRepository.findById(userId).orElse(null);");
        assertThat(finding.verificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
    }

    @Test
    void handlesEmptyFindingsResponse() {
        AgentContextFile file = new AgentContextFile(
                "src/main/java/InternalHelper.java",
                ChangeType.MODIFIED,
                "java",
                "1-5",
                "1-5",
                "private int compute(int x) { return x + 1; }",
                "+ private int compute(int x) { return x + 1; }",
                42
        );

        AgentInput input = createSampleInput(List.of(file));

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture("{\"findings\": []}"));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.agentType()).isEqualTo(AgentType.IMPACT);
        assertThat(result.agentId()).isEqualTo(ImpactAgent.AGENT_ID);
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
        assertThat(result.agentType()).isEqualTo(AgentType.IMPACT);
        assertThat(result.agentId()).isEqualTo(ImpactAgent.AGENT_ID);
        assertThat(result.errorMessage()).contains("DEADLINE_EXCEEDED");
        assertThat(result.findings()).isEmpty();
    }
}
