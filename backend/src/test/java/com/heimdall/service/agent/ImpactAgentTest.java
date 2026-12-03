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

    @Test
    void includesRepositoryWideContextInPromptAndGroundsCrossFileFindings() {
        AgentContextFile changedFile = new AgentContextFile(
                "utils.py",
                ChangeType.MODIFIED,
                "Python",
                "1-2",
                "1-2",
                "def run_query(user_id):\n    return f\"SELECT * FROM users WHERE id = {user_id}\"\n",
                "+ return f\"SELECT * FROM users WHERE id = {user_id}\"",
                80,
                false
        );
        AgentContextFile repoFile = new AgentContextFile(
                "main.py",
                ChangeType.UNKNOWN,
                "Python",
                null,
                "1-3",
                "   1 | from utils import run_query\n   2 | def handle(req):\n   3 |     return run_query(req.id)\n",
                null,
                90,
                true
        );

        AgentInput input = createSampleInput(List.of(changedFile, repoFile));

        String modelResponse = """
                {
                  "findings": [
                    {
                      "title": "Caller invokes modified unsafe query helper",
                      "description": "main.py calls run_query with request input",
                      "severity": "HIGH",
                      "confidence": 0.90,
                      "filePath": "main.py",
                      "startLine": 3,
                      "endLine": 3,
                      "evidenceSnippet": "return run_query(req.id)",
                      "reasoningSummary": "Cross-file caller propagates tainted input",
                      "suggestedRemediation": "Pass parameterized query inputs"
                    }
                  ]
                }
                """;

        org.mockito.ArgumentCaptor<String> userPromptCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        when(mockLlm.chatCompletion(anyString(), userPromptCaptor.capture()))
                .thenReturn(CompletableFuture.completedFuture(modelResponse));

        AgentResult result = agent.execute(input).join();

        assertThat(userPromptCaptor.getValue()).contains("### Repository-Wide Context");
        assertThat(userPromptCaptor.getValue()).contains("--- REPOSITORY FILE: main.py");
        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.findings()).hasSize(1);
        assertThat(result.findings().get(0).filePath()).isEqualTo("main.py");
    }

    @Test
    void enforcesPromptBudgetAndRetriesWithoutRepoContextOnContextOverflow() {
        AgentContextFile changedFile = new AgentContextFile(
                "utils.py",
                ChangeType.MODIFIED,
                "Python",
                "1-2",
                "1-2",
                "def add(a):\n    return a\n",
                "+ def add(a):",
                25,
                false
        );
        AgentContextFile repoFile = new AgentContextFile(
                "caller.py",
                ChangeType.UNKNOWN,
                "Python",
                null,
                "1-2",
                "   1 | from utils import add\n   2 | add(1, 2)\n",
                null,
                50,
                true,
                "Related caller"
        );
        AgentContextFile hugeRepoFile = new AgentContextFile(
                "huge_caller.py",
                ChangeType.UNKNOWN,
                "Python",
                null,
                "1-500",
                "x = 1\n".repeat(3500),
                null,
                21000,
                true,
                "Related caller"
        );

        AgentInput input = createSampleInput(List.of(changedFile, repoFile, hugeRepoFile));

        org.mockito.ArgumentCaptor<String> userPromptCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        when(mockLlm.chatCompletion(anyString(), userPromptCaptor.capture()))
                .thenReturn(CompletableFuture.failedFuture(new LlmException(
                        "Inference server returned HTTP 400: {\"error\":{\"type\":\"exceed_context_size_error\",\"n_ctx\":8192}}")))
                .thenReturn(CompletableFuture.completedFuture("{\"findings\": []}"));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(userPromptCaptor.getAllValues()).hasSize(2);
        // First attempt included caller.py within budget but excluded hugeRepoFile over 16k chars
        assertThat(userPromptCaptor.getAllValues().get(0)).contains("--- REPOSITORY FILE: caller.py");
        assertThat(userPromptCaptor.getAllValues().get(0)).doesNotContain("--- REPOSITORY FILE: huge_caller.py");
        // Retry attempt dropped repository-wide context completely
        assertThat(userPromptCaptor.getAllValues().get(1)).doesNotContain("### Repository-Wide Context");
        assertThat(userPromptCaptor.getAllValues().get(1)).contains("--- FILE: utils.py");
    }
}
