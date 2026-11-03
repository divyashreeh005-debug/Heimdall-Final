package com.heimdall.service.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.ChangeType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.VerificationStatus;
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
                "acme/auth-service",
                UUID.randomUUID(),
                88,
                "base-sha-sec",
                "head-sha-sec",
                "pull_request.synchronize",
                files,
                Duration.ofSeconds(30),
                100000,
                10
        );
    }

    @Test
    void extractsAndValidatesGroundedSecurityVulnerability() {
        String sourceContent = """
                L20: public User findByUsername(String username) {
                L21:     String query = "SELECT * FROM users WHERE name = '" + username + "'";
                L22:     return jdbcTemplate.queryForObject(query, User.class);
                L23: }
                """;

        AgentContextFile file = new AgentContextFile(
                "src/main/UserRepository.java",
                ChangeType.MODIFIED,
                "java",
                "20-23",
                "20-23",
                sourceContent,
                "+ String query = \"SELECT * FROM users WHERE name = '\" + username + \"'\";",
                sourceContent.length()
        );

        AgentInput input = createSampleInput(List.of(file));

        String modelResponse = """
                {
                  "findings": [
                    {
                      "title": "SQL Injection in findByUsername",
                      "description": "Untrusted username variable concatenated directly into dynamic SQL query statement",
                      "severity": "CRITICAL",
                      "confidence": 0.98,
                      "filePath": "src/main/UserRepository.java",
                      "startLine": 21,
                      "endLine": 21,
                      "evidenceSnippet": "String query = \\"SELECT * FROM users WHERE name = '\\" + username + \\"'\\";",
                      "reasoningSummary": "Direct string concatenation allows an attacker to alter the query logic and bypass authentication",
                      "suggestedRemediation": "Use parameterized queries with prepared statements: SELECT * FROM users WHERE name = ?"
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
        assertThat(finding.title()).isEqualTo("SQL Injection in findByUsername");
        assertThat(finding.severity()).isEqualTo(FindingSeverity.CRITICAL);
        assertThat(finding.confidence()).isEqualTo(0.98);
        assertThat(finding.filePath()).isEqualTo("src/main/UserRepository.java");
        assertThat(finding.startLine()).isEqualTo(21);
        assertThat(finding.evidenceSnippet()).contains("SELECT * FROM users WHERE name = '");
        assertThat(finding.verificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
    }

    @Test
    void cleanPullRequestReturnsZeroFindingsCleanly() {
        AgentContextFile file = new AgentContextFile(
                "src/main/Readme.md",
                ChangeType.MODIFIED,
                "markdown",
                "1-2",
                "1-2",
                "# Documentation update",
                "+ # Documentation update",
                25
        );

        AgentInput input = createSampleInput(List.of(file));

        when(mockLlm.chatCompletion(anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture("{\"findings\": []}"));

        AgentResult result = agent.execute(input).join();

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.findings()).isEmpty();
    }
}
