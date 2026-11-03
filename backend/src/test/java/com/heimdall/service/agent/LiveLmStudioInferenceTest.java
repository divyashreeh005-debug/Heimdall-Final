package com.heimdall.service.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.ChangeType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.VerificationStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.service.llm.OpenAiCompatibleClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LIVE INFERENCE TEST SUITE (Milestone 2.4)
 * Executes genuine live model completions against local LM Studio running Qwen2.5-Coder-7B-Instruct.
 * Clearly separated from mocked unit test suites.
 */
@Tag("live-inference")
@EnabledIf("isLmStudioRunning")
class LiveLmStudioInferenceTest {

    private static final Logger log = LoggerFactory.getLogger(LiveLmStudioInferenceTest.class);
    private static final String LM_STUDIO_URL = "http://127.0.0.1:1234/v1";
    private static final String MODEL_ID = "qwen2.5-coder-7b-instruct";

    static boolean isLmStudioRunning() {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(LM_STUDIO_URL + "/models"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<Void> resp = client.send(req, HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() == 200;
        } catch (Exception ex) {
            return false;
        }
    }

    private HeimdallProperties properties;
    private ObjectMapper objectMapper;
    private OpenAiCompatibleClient liveClient;
    private BugDetectionAgent bugAgent;
    private SecurityReviewAgent securityAgent;

    @BeforeEach
    void setUp() {
        properties = new HeimdallProperties();
        properties.getLlm().setBaseUrl(LM_STUDIO_URL);
        properties.getLlm().setModel(MODEL_ID);
        properties.getLlm().setTimeoutSeconds(60);
        properties.getLlm().setTemperature(0.1);
        properties.getLlm().setMaxTokens(2048);

        objectMapper = new ObjectMapper();
        liveClient = new OpenAiCompatibleClient(properties, objectMapper);
        bugAgent = new BugDetectionAgent(liveClient, objectMapper);
        securityAgent = new SecurityReviewAgent(liveClient, objectMapper);
    }

    @Test
    void testLiveClientModelReachabilityAndLatency() {
        assertThat(liveClient.isAvailable()).isTrue();

        Instant start = Instant.now();
        String response = liveClient.chatCompletion(
                "You are an automated code analysis engine. Respond ONLY with a valid JSON object: {\"status\": \"READY\"}",
                "Ping health check"
        ).join();
        Duration latency = Duration.between(start, Instant.now());

        log.info("Live LM Studio ping response: '{}' (latency={}ms)", response, latency.toMillis());
        assertThat(response).contains("status");
        assertThat(latency.toMillis()).isLessThan(30000);
    }

    @Test
    void testLiveBugDetectionAgentOnRealOffByOneBug() {
        String bugSource = """
                package com.example.service;

                public class MetricCalculator {
                    // Calculates average score from array
                    public double calculateAverage(int[] values) {
                        if (values == null || values.length == 0) {
                            return 0.0;
                        }
                        int sum = 0;
                        for (int i = 0; i <= values.length; i++) {
                            sum += values[i];
                        }
                        return (double) sum / values.length;
                    }
                }
                """;

        String patchSnippet = """
                @@ -7,4 +7,6 @@
                 int sum = 0;
                -for (int i = 0; i < values.length; i++) {
                +for (int i = 0; i <= values.length; i++) {
                     sum += values[i];
                """;

        AgentContextFile contextFile = new AgentContextFile(
                "src/main/java/com/example/service/MetricCalculator.java",
                ChangeType.MODIFIED,
                "java",
                "8-12",
                "1-16",
                bugSource,
                patchSnippet,
                bugSource.length()
        );

        AgentInput input = new AgentInput(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "acme-corp/analytics-engine",
                UUID.randomUUID(),
                42,
                "commit-base-001",
                "commit-head-002",
                "pull_request.opened",
                List.of(contextFile),
                Duration.ofSeconds(60),
                50000,
                5
        );

        Instant start = Instant.now();
        AgentResult result = bugAgent.execute(input).join();
        Duration duration = Duration.between(start, Instant.now());

        log.info("BugDetectionAgent live execution completed in {}ms with status={}",
                duration.toMillis(), result.status());

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.agentType()).isEqualTo(AgentType.BUG);
        assertThat(result.agentId()).isEqualTo(BugDetectionAgent.AGENT_ID);

        log.info("Live findings identified by Qwen2.5-Coder: count={}", result.findings().size());
        for (ReviewFinding finding : result.findings()) {
            log.info("Finding: title='{}', severity={}, lines={}-{}, evidence='{}', confidence={}",
                    finding.title(), finding.severity(), finding.startLine(), finding.endLine(),
                    finding.evidenceSnippet(), finding.confidence());
        }

        // Qwen2.5-Coder should identify the off-by-one / ArrayIndexOutOfBoundsException
        assertThat(result.findings()).isNotEmpty();
        ReviewFinding bugFinding = result.findings().get(0);
        assertThat(bugFinding.filePath()).isEqualTo("src/main/java/com/example/service/MetricCalculator.java");
        assertThat(bugFinding.verificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(bugFinding.evidenceSnippet()).isNotEmpty();
        // Verify evidence is genuinely present in source (whitespace-normalized)
        assertThat(bugSource.replaceAll("\\s+", " ")).contains(bugFinding.evidenceSnippet().replaceAll("\\s+", " "));
    }

    @Test
    void testLiveSecurityReviewAgentOnRealSqlInjection() {
        String securitySource = """
                package com.example.repository;

                import org.springframework.jdbc.core.JdbcTemplate;
                import java.util.List;

                public class AccountRepository {
                    private final JdbcTemplate jdbcTemplate;

                    public AccountRepository(JdbcTemplate jdbcTemplate) {
                        this.jdbcTemplate = jdbcTemplate;
                    }

                    public List<String> findAccountOwner(String accountId) {
                        String rawQuery = "SELECT owner FROM accounts WHERE id = '" + accountId + "'";
                        return jdbcTemplate.queryForList(rawQuery, String.class);
                    }
                }
                """;

        String patchSnippet = """
                @@ -12,3 +12,4 @@
                 public List<String> findAccountOwner(String accountId) {
                +    String rawQuery = "SELECT owner FROM accounts WHERE id = '" + accountId + "'";
                +    return jdbcTemplate.queryForList(rawQuery, String.class);
                 }
                """;

        AgentContextFile contextFile = new AgentContextFile(
                "src/main/java/com/example/repository/AccountRepository.java",
                ChangeType.MODIFIED,
                "java",
                "12-15",
                "1-18",
                securitySource,
                patchSnippet,
                securitySource.length()
        );

        AgentInput input = new AgentInput(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "acme-corp/banking-core",
                UUID.randomUUID(),
                99,
                "commit-base-sec",
                "commit-head-sec",
                "pull_request.synchronize",
                List.of(contextFile),
                Duration.ofSeconds(60),
                50000,
                5
        );

        Instant start = Instant.now();
        AgentResult result = securityAgent.execute(input).join();
        Duration duration = Duration.between(start, Instant.now());

        log.info("SecurityReviewAgent live execution completed in {}ms with status={}",
                duration.toMillis(), result.status());

        assertThat(result.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(result.agentType()).isEqualTo(AgentType.SECURITY);
        assertThat(result.agentId()).isEqualTo(SecurityReviewAgent.AGENT_ID);

        log.info("Live security findings identified by Qwen2.5-Coder: count={}", result.findings().size());
        for (ReviewFinding finding : result.findings()) {
            log.info("Finding: title='{}', severity={}, lines={}-{}, evidence='{}', confidence={}",
                    finding.title(), finding.severity(), finding.startLine(), finding.endLine(),
                    finding.evidenceSnippet(), finding.confidence());
        }

        assertThat(result.findings()).isNotEmpty();
        ReviewFinding secFinding = result.findings().get(0);
        assertThat(secFinding.filePath()).isEqualTo("src/main/java/com/example/repository/AccountRepository.java");
        assertThat(secFinding.severity()).isIn(FindingSeverity.HIGH, FindingSeverity.CRITICAL);
        assertThat(secFinding.verificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(secFinding.evidenceSnippet()).isNotEmpty();
        assertThat(securitySource.replaceAll("\\s+", " ")).contains("SELECT owner FROM accounts");
    }

    @Test
    void testLiveCleanPullRequestReturnsZeroFindings() {
        String cleanSource = """
                package com.example.util;

                /**
                 * Utility helper for formatting currency strings.
                 */
                public final class CurrencyFormatter {
                    private CurrencyFormatter() {}

                    public static String formatUsd(long cents) {
                        return String.format("$%.2f", cents / 100.0);
                    }
                }
                """;

        String cleanPatch = """
                @@ -1,5 +1,6 @@
                 package com.example.util;
                +/**
                + * Utility helper for formatting currency strings.
                + */
                """;

        AgentContextFile contextFile = new AgentContextFile(
                "src/main/java/com/example/util/CurrencyFormatter.java",
                ChangeType.MODIFIED,
                "java",
                "1-6",
                "1-12",
                cleanSource,
                cleanPatch,
                cleanSource.length()
        );

        AgentInput input = new AgentInput(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "acme-corp/clean-pr",
                UUID.randomUUID(),
                105,
                "base-clean",
                "head-clean",
                "pull_request.opened",
                List.of(contextFile),
                Duration.ofSeconds(60),
                50000,
                5
        );

        AgentResult bugResult = bugAgent.execute(input).join();
        assertThat(bugResult.status()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(bugResult.findings()).isEmpty();
    }

    @Test
    void testLiveFailureHandlingOnInvalidModelEndpoint() {
        HeimdallProperties badProps = new HeimdallProperties();
        // Use closed port 1235 to test connection failure handling
        badProps.getLlm().setBaseUrl("http://127.0.0.1:1235/v1");
        badProps.getLlm().setModel("non-existent-model");
        badProps.getLlm().setTimeoutSeconds(2);

        OpenAiCompatibleClient badClient = new OpenAiCompatibleClient(badProps, objectMapper);
        BugDetectionAgent failingAgent = new BugDetectionAgent(badClient, objectMapper);

        AgentContextFile file = new AgentContextFile("src/Main.java", ChangeType.MODIFIED, "java", "1-2", "1-2", "int a = 1;", "+ int a = 1;", 10);
        AgentInput input = new AgentInput(UUID.randomUUID(), UUID.randomUUID(), "acme/repo", UUID.randomUUID(), 1, "b", "h", "pr", List.of(file), Duration.ofSeconds(2), 1000, 2);

        AgentResult result = failingAgent.execute(input).join();
        assertThat(result.status()).isEqualTo(AgentExecutionStatus.FAILED);
        assertThat(result.errorMessage()).isNotEmpty();
        log.info("Live failure handled cleanly: {}", result.errorMessage());
    }
}
