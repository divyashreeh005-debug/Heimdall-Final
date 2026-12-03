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

class BugDetectionAgentTest {

    private LlmProvider mockLlm;
    private ObjectMapper objectMapper;
    private BugDetectionAgent agent;

    @BeforeEach
    void setUp() {
        mockLlm = Mockito.mock(LlmProvider.class);
        objectMapper = new ObjectMapper();
        agent = new BugDetectionAgent(mockLlm, objectMapper);
    }

    private AgentInput createSampleInput(List<AgentContextFile> files) {
        return new AgentInput(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "acme/order-service",
                UUID.randomUUID(),
                12,
                "base-sha-1",
                "head-sha-2",
                "pull_request.opened",
                files,
                Duration.ofSeconds(30),
                100000,
                10
        );
    }

    @Test
    void extractsAndValidatesGroundedBugFinding() {
        String sourceContent = """
                L10: public int calculateDiscount(int price, int quantity) {
                L11:     if (quantity > 10) {
                L12:         return price * 0.1; // loss of precision bug
                L13:     }
                L14:     return 0;
                L15: }
                """;

        AgentContextFile file = new AgentContextFile(
                "src/main/OrderCalculator.java",
                ChangeType.MODIFIED,
                "java",
                "10-15",
                "10-15",
                sourceContent,
                "+ return price * 0.1;",
                sourceContent.length()
        );

        AgentInput input = createSampleInput(List.of(file));

        String modelResponse = """
                {
                  "findings": [
                    {
                      "title": "Integer division precision loss",
                      "description": "Multiplication with 0.1 casts to integer unexpectedly truncating discount",
                      "severity": "HIGH",
                      "confidence": 0.90,
                      "filePath": "src/main/OrderCalculator.java",
                      "startLine": 12,
                      "endLine": 12,
                      "evidenceSnippet": "return price * 0.1;",
                      "reasoningSummary": "Multiplying price by 0.1 and returning int causes unintended truncation",
                      "suggestedRemediation": "Return BigDecimal or double for monetary discount calculations"
                    }
                  ]
                }
                """;

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(modelResponse));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.agentType()).isEqualTo(AgentType.BUG);
        assertThat(result.agentId()).isEqualTo(BugDetectionAgent.AGENT_ID);
        assertThat(result.findings()).hasSize(1);

        ReviewFinding finding = result.findings().get(0);
        assertThat(finding.title()).isEqualTo("Integer division precision loss");
        assertThat(finding.severity()).isEqualTo(FindingSeverity.HIGH);
        assertThat(finding.confidence()).isEqualTo(0.90);
        assertThat(finding.filePath()).isEqualTo("src/main/OrderCalculator.java");
        assertThat(finding.startLine()).isEqualTo(12);
        assertThat(finding.evidenceSnippet()).isEqualTo("return price * 0.1;");
        assertThat(finding.verificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
    }

    @Test
    void capturesHallucinatedFileNotPresentInContextAsRejected() {
        AgentContextFile file = new AgentContextFile(
                "src/main/OrderCalculator.java",
                ChangeType.MODIFIED,
                "java",
                "1-5",
                "1-5",
                "int a = 1;",
                "+ int a = 1;",
                10
        );

        AgentInput input = createSampleInput(List.of(file));

        // Model returns finding for a non-existent file
        String hallucinatedResponse = """
                {
                  "findings": [
                    {
                      "title": "Bug in imaginary file",
                      "description": "Null check missing",
                      "severity": "MEDIUM",
                      "confidence": 0.8,
                      "filePath": "src/main/ImaginaryFile.java",
                      "startLine": 10,
                      "endLine": 10,
                      "evidenceSnippet": "int a = 1;",
                      "reasoningSummary": "Reason",
                      "suggestedRemediation": "Fix"
                    }
                  ]
                }
                """;

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(hallucinatedResponse));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        // Hallucinated finding is captured as REJECTED for hallucination rate metrics
        assertThat(result.findings()).hasSize(1);
        ReviewFinding rejected = result.findings().get(0);
        assertThat(rejected.verificationStatus()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(rejected.severity()).isEqualTo(FindingSeverity.INFO);
        assertThat(rejected.filePath()).isEqualTo("src/main/ImaginaryFile.java");
        assertThat(rejected.title()).contains("Hallucinated File");
    }

    @Test
    void capturesUngroundedEvidenceSnippetAsRejected() {
        AgentContextFile file = new AgentContextFile(
                "src/main/OrderCalculator.java",
                ChangeType.MODIFIED,
                "java",
                "1-5",
                "1-5",
                "int total = 100;",
                "+ int total = 100;",
                20
        );

        AgentInput input = createSampleInput(List.of(file));

        // Model returns evidence that is not present anywhere in the code
        String ungroundedResponse = """
                {
                  "findings": [
                    {
                      "title": "Fabricated evidence bug",
                      "description": "Ghost code",
                      "severity": "LOW",
                      "confidence": 0.5,
                      "filePath": "src/main/OrderCalculator.java",
                      "startLine": 1,
                      "endLine": 1,
                      "evidenceSnippet": "ghostMethodInvocation(nowhere);",
                      "reasoningSummary": "Reason",
                      "suggestedRemediation": "Fix"
                    }
                  ]
                }
                """;

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(ungroundedResponse));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.findings()).hasSize(1);
        ReviewFinding rejected = result.findings().get(0);
        assertThat(rejected.verificationStatus()).isEqualTo(VerificationStatus.REJECTED);
        assertThat(rejected.severity()).isEqualTo(FindingSeverity.INFO);
        assertThat(rejected.reasoningSummary()).contains("Hallucination");
    }

    @Test
    void handlesLlmProviderExceptionGracefully() {
        AgentContextFile file = new AgentContextFile("src/App.java", ChangeType.MODIFIED, "java", "1-2", "1-2", "code", "code", 4);
        AgentInput input = createSampleInput(List.of(file));

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new LlmException("Inference server timeout")));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.FAILED);
        assertThat(result.errorMessage()).contains("Inference server timeout");
        assertThat(result.findings()).isEmpty();
    }
}
