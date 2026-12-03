package com.heimdall.service.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.api.ReviewJobController;
import com.heimdall.api.dto.AgentExecutionDto;
import com.heimdall.api.dto.ReviewFindingDto;
import com.heimdall.common.AgentType;
import com.heimdall.common.ChangeType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.JobStatus;
import com.heimdall.common.VerificationStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.ContextFileEntryEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.PullRequestContextRepository;
import com.heimdall.persistence.repository.PullRequestRepository;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.WebhookDeliveryRepository;
import com.heimdall.service.llm.LlmProvider;
import com.heimdall.service.llm.OpenAiCompatibleClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5433/heimdall",
        "spring.datasource.username=heimdall",
        "spring.datasource.password=heimdall"
})
@EnabledIf("composePostgresIsReachable")
class SpecializedReviewAgentsIntegrationTest {

    static boolean composePostgresIsReachable() {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://localhost:5433/heimdall", "heimdall", "heimdall")) {
            return connection.isValid(2);
        } catch (Exception ex) {
            return false;
        }
    }

    static boolean isLmStudioReachable() {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:1234/v1/models"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<Void> resp = client.send(request, HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() == 200;
        } catch (Exception ex) {
            return false;
        }
    }

    @MockBean
    private LlmProvider llmProvider;

    @Autowired
    private AgentOrchestrator orchestrator;

    @Autowired
    private ReviewJobController reviewJobController;

    @Autowired
    private ReviewJobRepository jobRepository;

    @Autowired
    private PullRequestRepository prRepository;

    @Autowired
    private RepositoryRepository repoRepository;

    @Autowired
    private WebhookDeliveryRepository deliveryRepository;

    @Autowired
    private PullRequestContextRepository contextRepository;

    @Autowired
    private AgentExecutionRepository executionRepository;

    @Autowired
    private ReviewFindingRepository findingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private ReviewJobEntity testJob;
    private PullRequestContextEntity testContext;

    @BeforeEach
    void cleanAndSetup() {
        jdbcTemplate.execute("DELETE FROM review_jobs");
        jdbcTemplate.execute("DELETE FROM pull_requests");
        jdbcTemplate.execute("DELETE FROM repositories");
        jdbcTemplate.execute("DELETE FROM webhook_deliveries");

        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                "del-" + UUID.randomUUID(),
                "pull_request",
                "opened",
                "heimdall/review-demo",
                "RECEIVED"
        );
        deliveryRepository.saveAndFlush(delivery);

        RepositoryEntity repo = new RepositoryEntity();
        repo.setGithubRepoId(554433L);
        repo.setOwner("heimdall");
        repo.setName("review-demo");
        repo.setFullName("heimdall/review-demo");
        repo.setDefaultBranch("main");
        repo.setInstallationId(777L);
        repoRepository.saveAndFlush(repo);

        PullRequestEntity pr = new PullRequestEntity();
        pr.setRepository(repo);
        pr.setGithubPrId(101L);
        pr.setPrNumber(101);
        pr.setTitle("Add payment processor and database query");
        pr.setAuthorLogin("dev-user");
        pr.setBaseRef("main");
        pr.setHeadRef("feature/payments");
        pr.setBaseSha("base-111");
        pr.setHeadSha("head-222");
        prRepository.saveAndFlush(pr);

        testJob = new ReviewJobEntity();
        testJob.setDelivery(delivery);
        testJob.setRepository(repo);
        testJob.setPullRequest(pr);
        testJob.setPrNumber(101);
        testJob.setBaseSha("base-111");
        testJob.setHeadSha("head-222");
        testJob.setStatus(JobStatus.IN_PROGRESS);
        testJob.setTriggerEvent("pull_request.opened");
        jobRepository.saveAndFlush(testJob);

        testContext = new PullRequestContextEntity();
        testContext.setJob(testJob);
        testContext.setRepository(repo);
        testContext.setPullRequest(pr);
        testContext.setPrNumber(101);
        testContext.setBaseSha("base-111");
        testContext.setHeadSha("head-222");
        testContext.setTotalFilesChanged(1);
        testContext.setRetrievedFilesCount(1);
        testContext.setFileEntries(new ArrayList<>());

        ContextFileEntryEntity fileEntry = new ContextFileEntryEntity();
        fileEntry.setContext(testContext);
        fileEntry.setFilePath("src/main/PaymentService.java");
        fileEntry.setChangeType(ChangeType.MODIFIED);
        fileEntry.setLanguage("java");
        fileEntry.setChangedLineRanges("15-20");
        fileEntry.setSourceContent("""
                L15: public void executePayment(String accountId, double amount) {
                L16:     if (amount <= 0) return;
                L17:     String sql = "UPDATE accounts SET balance = balance - " + amount + " WHERE id = '" + accountId + "'";
                L18:     jdbcTemplate.execute(sql);
                L19:     double fee = amount * 0.05;
                L20: }
                """);
        fileEntry.setPatchSnippet("+ String sql = \"UPDATE accounts SET balance = balance - \" + amount + \" WHERE id = '\" + accountId + \"'\";");
        testContext.getFileEntries().add(fileEntry);

        contextRepository.saveAndFlush(testContext);
    }

      @Test
    void bothBugAndSecurityAgentsExecuteAndPersistRealFindings() {
        String bugResponse = """
                {
                  "findings": [
                    {
                      "title": "Unused fee calculation",
                      "description": "Calculated fee variable is unused before exiting method",
                      "severity": "LOW",
                      "confidence": 0.85,
                      "filePath": "src/main/PaymentService.java",
                      "startLine": 19,
                      "endLine": 19,
                      "evidenceSnippet": "double fee = amount * 0.05;",
                      "reasoningSummary": "Variable fee computed but not stored or deducted",
                      "suggestedRemediation": "Apply fee to transaction total or remove variable"
                    }
                  ]
                }
                """;

        String securityResponse = """
                {
                  "findings": [
                    {
                      "title": "SQL Injection in executePayment",
                      "description": "Direct concatenation of accountId into SQL update statement allows unauthorized manipulation",
                      "severity": "CRITICAL",
                      "confidence": 0.99,
                      "filePath": "src/main/PaymentService.java",
                      "startLine": 17,
                      "endLine": 17,
                      "evidenceSnippet": "String sql = \\"UPDATE accounts SET balance = balance - \\" + amount + \\" WHERE id = '\\" + accountId + \\"'\\";",
                      "reasoningSummary": "accountId is not sanitized or parameterized",
                      "suggestedRemediation": "Use jdbcTemplate.update(\\"UPDATE accounts SET balance = balance - ? WHERE id = ?\\", amount, accountId)"
                    }
                  ]
                }
                """;

        when(llmProvider.chatCompletion(contains("Bug Detection Agent"), Mockito.anyString()))
                .thenReturn(CompletableFuture.completedFuture(bugResponse));
        when(llmProvider.chatCompletion(contains("Security Review Agent"), Mockito.anyString()))
                .thenReturn(CompletableFuture.completedFuture(securityResponse));

        OrchestratorResult result = orchestrator.orchestrate(testJob, testContext);

        assertThat(result.successfulAgents()).isGreaterThanOrEqualTo(2);
        assertThat(result.failedAgents()).isEqualTo(0);
        assertThat(result.totalFindings()).isEqualTo(2);

        // Query repositories directly. Calling the controller here requires a
        // SecurityContext which is not part of this integration test's scope.
        List<com.heimdall.persistence.entity.AgentExecutionEntity> executions =
                executionRepository.findByJobId(testJob.getId());
        assertThat(executions).isNotNull();
        assertThat(executions).hasSizeGreaterThanOrEqualTo(2);
        assertThat(executions).allMatch(e -> "SUCCESS".equals(e.getStatus().name()));

        List<com.heimdall.persistence.entity.ReviewFindingEntity> findings =
                findingRepository.findByJobId(testJob.getId());
        assertThat(findings).isNotNull();
        assertThat(findings).hasSize(2);

        com.heimdall.persistence.entity.ReviewFindingEntity bugFinding = findings.stream()
                .filter(f -> f.getAgentType() == com.heimdall.common.AgentType.BUG)
                .findFirst().orElseThrow();
        assertThat(bugFinding.getTitle()).isEqualTo("Unused fee calculation");
        assertThat(bugFinding.getSeverity()).isEqualTo(com.heimdall.common.FindingSeverity.LOW);
        assertThat(bugFinding.getVerificationStatus())
                .isEqualTo(com.heimdall.common.VerificationStatus.UNVERIFIED);

        com.heimdall.persistence.entity.ReviewFindingEntity secFinding = findings.stream()
                .filter(f -> f.getAgentType() == com.heimdall.common.AgentType.SECURITY)
                .findFirst().orElseThrow();
        assertThat(secFinding.getTitle()).isEqualTo("SQL Injection in executePayment");
        assertThat(secFinding.getSeverity()).isEqualTo(com.heimdall.common.FindingSeverity.CRITICAL);
        assertThat(secFinding.getConfidence().doubleValue()).isEqualTo(0.99);
        assertThat(secFinding.getVerificationStatus())
                .isEqualTo(com.heimdall.common.VerificationStatus.UNVERIFIED);
    }

    @Test
    @EnabledIf("isLmStudioReachable")
    void liveInferenceAgainstLocalLmStudio() {
        // This test only executes if a live LM Studio instance is running locally on port 1234
        HeimdallProperties liveProps = new HeimdallProperties();
        liveProps.getLlm().setBaseUrl("http://localhost:1234/v1");
        OpenAiCompatibleClient liveClient = new OpenAiCompatibleClient(liveProps, new ObjectMapper());

        BugDetectionAgent liveBugAgent = new BugDetectionAgent(liveClient, new ObjectMapper());
        AgentContextFile file = new AgentContextFile(
                "src/main/PaymentService.java",
                ChangeType.MODIFIED,
                "java",
                "1-5",
                "1-5",
                "String s = null; s.length();",
                "+ s.length();",
                30
        );

        AgentInput input = new AgentInput(
                testJob.getId(),
                testJob.getRepository().getId(),
                testJob.getRepository().getFullName(),
                testJob.getPullRequest().getId(),
                testJob.getPullRequest().getPrNumber(),
                "base",
                "head",
                "pull_request.opened",
                List.of(file),
                Duration.ofSeconds(30),
                100000,
                10
        );

        AgentResult liveResult = liveBugAgent.execute(input).join();
        assertThat(liveResult).isNotNull();
    }
}
