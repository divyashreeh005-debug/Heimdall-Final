package com.heimdall.service.agent;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.JobStatus;
import com.heimdall.common.VerificationStatus;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.PullRequestRepository;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.WebhookDeliveryRepository;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5433/heimdall",
        "spring.datasource.username=heimdall",
        "spring.datasource.password=heimdall"
})
@EnabledIf("composePostgresIsReachable")
class AgentPersistenceIntegrationTest {

    static boolean composePostgresIsReachable() {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://localhost:5433/heimdall", "heimdall", "heimdall")) {
            return connection.isValid(2);
        } catch (Exception ex) {
            return false;
        }
    }

    @Autowired
    private AgentPersistenceService persistenceService;

    @Autowired
    private AgentExecutionRepository executionRepository;

    @Autowired
    private ReviewFindingRepository findingRepository;

    @Autowired
    private ReviewJobRepository jobRepository;

    @Autowired
    private PullRequestRepository prRepository;

    @Autowired
    private RepositoryRepository repoRepository;

    @Autowired
    private WebhookDeliveryRepository deliveryRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private ReviewJobEntity testJob;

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
                "heimdall-test/agent-test-repo",
                "RECEIVED"
        );
        deliveryRepository.saveAndFlush(delivery);

        RepositoryEntity repo = new RepositoryEntity();
        repo.setGithubRepoId(112233L);
        repo.setOwner("heimdall-test");
        repo.setName("agent-test-repo");
        repo.setFullName("heimdall-test/agent-test-repo");
        repo.setDefaultBranch("main");
        repo.setInstallationId(9999L);
        repoRepository.saveAndFlush(repo);

        PullRequestEntity pr = new PullRequestEntity();
        pr.setRepository(repo);
        pr.setGithubPrId(998877L);
        pr.setPrNumber(50);
        pr.setTitle("Test Agent Orchestrator PR");
        pr.setAuthorLogin("heimdall-bot");
        pr.setBaseRef("main");
        pr.setHeadRef("feature/agents");
        pr.setBaseSha("base-sha-000");
        pr.setHeadSha("head-sha-111");
        prRepository.saveAndFlush(pr);

        testJob = new ReviewJobEntity();
        testJob.setDelivery(delivery);
        testJob.setRepository(repo);
        testJob.setPullRequest(pr);
        testJob.setPrNumber(50);
        testJob.setBaseSha("base-sha-000");
        testJob.setHeadSha("head-sha-111");
        testJob.setStatus(JobStatus.IN_PROGRESS);
        testJob.setTriggerEvent("pull_request.opened");
        jobRepository.saveAndFlush(testJob);
    }

    @Test
    void persistsExecutionLifecycleFromQueuedToSuccessWithFindings() {
        // 1. Initialize
        AgentExecutionEntity execution = persistenceService.initializeExecution(testJob, "security-agent", AgentType.SECURITY);
        assertThat(execution.getId()).isNotNull();
        assertThat(execution.getStatus()).isEqualTo(AgentExecutionStatus.IN_PROGRESS);

        // 2. Complete with findings
        ReviewFinding finding = ReviewFinding.builder()
                .executionId(execution.getId())
                .agentType(AgentType.SECURITY)
                .title("Hardcoded Secret")
                .description("Potential AWS token in source")
                .severity(FindingSeverity.CRITICAL)
                .confidence(0.99)
                .filePath("src/main/resources/aws.properties")
                .lineRange(12, 12)
                .evidenceSnippet("aws.secret=AKIAIOSFODNN7EXAMPLE")
                .reasoningSummary("AWS access key pattern matches regex")
                .suggestedRemediation("Use environment variable or AWS Secrets Manager")
                .build();

        boolean updated = persistenceService.recordSuccess(
                execution.getId(),
                Instant.now(),
                Duration.ofMillis(350),
                List.of(finding)
        );

        assertThat(updated).isTrue();

        // 3. Verify execution in database
        AgentExecutionEntity loaded = executionRepository.findById(execution.getId()).orElseThrow();
        assertThat(loaded.getStatus()).isEqualTo(AgentExecutionStatus.SUCCESS);
        assertThat(loaded.getFindingsCount()).isEqualTo(1);
        assertThat(loaded.getDurationMs()).isEqualTo(350);

        // 4. Verify finding in database
        List<ReviewFindingEntity> findings = findingRepository.findByJobId(testJob.getId());
        assertThat(findings).hasSize(1);
        ReviewFindingEntity fe = findings.get(0);
        assertThat(fe.getTitle()).isEqualTo("Hardcoded Secret");
        assertThat(fe.getSeverity()).isEqualTo(FindingSeverity.CRITICAL);
        assertThat(fe.getConfidence().doubleValue()).isEqualTo(0.99);
        assertThat(fe.getVerificationStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
    }

    @Test
    void preventsDuplicateAgentExecutionForSameJobAndAgent() {
        persistenceService.initializeExecution(testJob, "bug-agent", AgentType.BUG);

        assertThatThrownBy(() -> persistenceService.initializeExecution(testJob, "bug-agent", AgentType.BUG))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Agent execution already exists");
    }

    @Test
    void lateCompletionDoesNotOverwriteTimedOutState() {
        AgentExecutionEntity execution = persistenceService.initializeExecution(testJob, "impact-agent", AgentType.IMPACT);

        // Mark TIMED_OUT
        boolean timeoutRecorded = persistenceService.recordTimeout(
                execution.getId(),
                Instant.now(),
                Duration.ofSeconds(30),
                "Timed out after 30000ms"
        );
        assertThat(timeoutRecorded).isTrue();

        // Late completion attempt
        boolean lateSuccess = persistenceService.recordSuccess(
                execution.getId(),
                Instant.now(),
                Duration.ofSeconds(32),
                List.of()
        );
        assertThat(lateSuccess).isFalse();

        // Assert database state remains TIMED_OUT
        AgentExecutionEntity reloaded = executionRepository.findById(execution.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(AgentExecutionStatus.TIMED_OUT);
    }

    @Test
    void cascadesDeleteWhenReviewJobIsDeleted() {
        AgentExecutionEntity execution = persistenceService.initializeExecution(testJob, "cleanup-agent", AgentType.CUSTOM);
        persistenceService.recordSuccess(execution.getId(), Instant.now(), Duration.ofMillis(100), List.of());

        assertThat(executionRepository.findByJobId(testJob.getId())).hasSize(1);

        // Delete parent job
        jobRepository.delete(testJob);
        jobRepository.flush();

        // Execution should be cascaded and deleted
        assertThat(executionRepository.findByJobId(testJob.getId())).isEmpty();
    }
}
