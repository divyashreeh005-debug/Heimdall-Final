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

class SecurityReviewAgentTest {

    private LlmProvider mockLlm;
    private ObjectMapper objectMapper;
    private SecurityReviewAgent agent;

    @BeforeEach
    void setUp() {
        mockLlm = Mockito.mock(LlmProvider.class);
        objectMapper = new ObjectMapper();
        agent = new SecurityReviewAgent(mockLlm, objectMapper);
    }

    private AgentInput createSampleInput(List<AgentContextFile> files) {
        return new AgentInput(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "acme/web-service",
                UUID.randomUUID(),
                7,
                "base-sha-aaa",
                "head-sha-bbb",
                "pull_request.opened",
                files,
                Duration.ofSeconds(30),
                100000,
                10
        );
    }

    @Test
    void parsesValidFindingsResponse() {
        // Source content that the evidence must be found within
        String sourceContent =
                "String query = buildQuery(userId);\n"
              + "Statement stmt = connection.createStatement();\n"
              + "ResultSet rs = stmt.executeQuery(query);\n";

        // Patch snippet that contains the evidence verbatim
        String patchSnippet = "+ String query = buildQuery(userId);";

        AgentContextFile file = new AgentContextFile(
                "src/main/java/UserDao.java",
                ChangeType.MODIFIED,
                "java",
                "20-24",
                "20-24",
                sourceContent,
                patchSnippet,
                sourceContent.length()
        );

        AgentInput input = createSampleInput(List.of(file));

        // The evidenceSnippet must be a verbatim substring of sourceContent or patchSnippet
        String modelResponse = """
                {
                  "findings": [
                    {
                      "title": "Unsafe dynamic query construction",
                      "description": "User-controlled userId is passed to buildQuery without sanitisation",
                      "severity": "CRITICAL",
                      "confidence": 0.95,
                      "filePath": "src/main/java/UserDao.java",
                      "startLine": 20,
                      "endLine": 22,
                      "evidenceSnippet": "String query = buildQuery(userId);",
                      "reasoningSummary": "Dynamic query construction with user input enables injection attacks",
                      "suggestedRemediation": "Use a PreparedStatement with parameterised placeholders"
                    }
                  ]
                }
                """;

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(modelResponse));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.agentType()).isEqualTo(AgentType.SECURITY);
        assertThat(result.agentId()).isEqualTo(SecurityReviewAgent.AGENT_ID);
        assertThat(result.findings()).hasSize(1);

        ReviewFinding finding = result.findings().get(0);
        assertThat(finding.title()).isEqualTo("Unsafe dynamic query construction");
        assertThat(finding.severity()).isEqualTo(FindingSeverity.CRITICAL);
        assertThat(finding.confidence()).isEqualTo(0.95);
        assertThat(finding.filePath()).isEqualTo("src/main/java/UserDao.java");
        assertThat(finding.startLine()).isEqualTo(20);
        assertThat(finding.endLine()).isEqualTo(22);
        assertThat(finding.evidenceSnippet()).isEqualTo("String query = buildQuery(userId);");
        assertThat(finding.verificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
    }

    @Test
    void handlesEmptyFindingsResponse() {
        AgentContextFile file = new AgentContextFile(
                "src/main/java/SafeService.java",
                ChangeType.MODIFIED,
                "java",
                "1-5",
                "1-5",
                "int x = 1;",
                "+ int x = 1;",
                10
        );

        AgentInput input = createSampleInput(List.of(file));

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture("{\"findings\": []}"));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.agentType()).isEqualTo(AgentType.SECURITY);
        assertThat(result.agentId()).isEqualTo(SecurityReviewAgent.AGENT_ID);
        assertThat(result.findings()).isEmpty();
        assertThat(result.errorMessage()).isNull();
    }

    @Test
    void propagatesTimeoutFailure() {
        // AbstractLlmReviewAgent maps all throwables — including timeout / deadline
        // exceptions — to AgentResult.failure() with status FAILED.  There is no
        // ErrorKind enum; LlmException is a plain RuntimeException.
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
        assertThat(result.agentType()).isEqualTo(AgentType.SECURITY);
        assertThat(result.agentId()).isEqualTo(SecurityReviewAgent.AGENT_ID);
        assertThat(result.errorMessage()).contains("DEADLINE_EXCEEDED");
        assertThat(result.findings()).isEmpty();
    }
}
