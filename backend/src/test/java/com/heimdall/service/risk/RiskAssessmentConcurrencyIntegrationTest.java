package com.heimdall.service.risk;

import static org.assertj.core.api.Assertions.assertThat;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.JobStatus;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.RiskAssessmentEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.PullRequestContextRepository;
import com.heimdall.persistence.repository.PullRequestRepository;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.RiskAssessmentRepository;
import com.heimdall.persistence.repository.WebhookDeliveryRepository;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5433/heimdall",
        "spring.datasource.username=heimdall",
        "spring.datasource.password=heimdall"
})
@EnabledIf("composePostgresIsReachable")
class RiskAssessmentConcurrencyIntegrationTest {

    static boolean composePostgresIsReachable() {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://localhost:5433/heimdall", "heimdall", "heimdall")) {
            return connection.isValid(2);
        } catch (Exception ex) {
            return false;
        }
    }

    @Autowired
    private RiskAssessmentService riskAssessmentService;

    @Autowired
    private RiskAssessmentRepository riskAssessmentRepository;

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
    private JdbcTemplate jdbcTemplate;

    private ReviewJobEntity testJob;

    @BeforeEach
    void cleanAndSetup() {
        jdbcTemplate.execute("DELETE FROM risk_assessments");
        jdbcTemplate.execute("DELETE FROM agent_executions");
        jdbcTemplate.execute("DELETE FROM pull_request_contexts");
        jdbcTemplate.execute("DELETE FROM review_jobs");
        jdbcTemplate.execute("DELETE FROM pull_requests");
        jdbcTemplate.execute("DELETE FROM repositories");
        jdbcTemplate.execute("DELETE FROM webhook_deliveries");

        RepositoryEntity repo = new RepositoryEntity(100L, "owner", "concurrency-repo", "owner/concurrency-repo", 1L, "main");
        repo = repoRepository.save(repo);

        PullRequestEntity pr = new PullRequestEntity(
                repo, 1L, 10, "Feature PR", "alice", "main", "base-sha-1",
                "feature", "head-sha-1", "open", "https://github.com/owner/concurrency-repo/pull/10"
        );
        pr = prRepository.save(pr);

        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity("del-c1", "pull_request", "opened", "owner/concurrency-repo", "PROCESSED");
        delivery = deliveryRepository.save(delivery);

        ReviewJobEntity job = new ReviewJobEntity(repo, pr, 10, "head-sha-1", "base-sha-1", "pull_request.opened", delivery);
        job.setStatus(JobStatus.COMPLETED);
        job.setCompletedAt(Instant.now());
        testJob = jobRepository.save(job);

        PullRequestContextEntity ctx = new PullRequestContextEntity(testJob, repo, pr, 10, "base-sha-1", "head-sha-1");
        ctx.setTotalFilesChanged(1);
        ctx.setRetrievedFilesCount(1);
        ctx.setTotalContextBytes(256);
        ctx.setTruncated(false);
        contextRepository.save(ctx);

        AgentExecutionEntity bugExec = new AgentExecutionEntity();
        bugExec.setJob(testJob);
        bugExec.setAgentId("bug-detection-agent");
        bugExec.setAgentType(AgentType.BUG);
        bugExec.setStatus(AgentExecutionStatus.SUCCESS);
        bugExec.setStartedAt(Instant.now().minusSeconds(5));
        bugExec.setCompletedAt(Instant.now());
        bugExec.setDurationMs(1000L);
        bugExec.setFindingsCount(0);
        executionRepository.save(bugExec);

        AgentExecutionEntity secExec = new AgentExecutionEntity();
        secExec.setJob(testJob);
        secExec.setAgentId("security-review-agent");
        secExec.setAgentType(AgentType.SECURITY);
        secExec.setStatus(AgentExecutionStatus.SUCCESS);
        secExec.setStartedAt(Instant.now().minusSeconds(5));
        secExec.setCompletedAt(Instant.now());
        secExec.setDurationMs(1200L);
        secExec.setFindingsCount(0);
        executionRepository.save(secExec);
    }

    @Test
    void concurrentEvaluationsEnforceSingleCurrentAssessment() throws Exception {
        int threadCount = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(threadCount);

        List<Callable<RiskAssessmentEntity>> tasks = new ArrayList<>();
        for (int i = 0; i < threadCount; i++) {
            tasks.add(() -> {
                startLatch.await();
                try {
                    return riskAssessmentService.evaluateAndPersist(testJob.getId());
                } finally {
                    doneLatch.countDown();
                }
            });
        }

        List<Future<RiskAssessmentEntity>> futures = new ArrayList<>();
        for (Callable<RiskAssessmentEntity> task : tasks) {
            futures.add(executor.submit(task));
        }

        // Release all threads simultaneously to maximize contention
        startLatch.countDown();
        boolean completed = doneLatch.await(15, TimeUnit.SECONDS);
        assertThat(completed).isTrue();
        executor.shutdown();

        // Verify that every thread successfully got an assessment
        for (Future<RiskAssessmentEntity> future : futures) {
            RiskAssessmentEntity assessment = future.get();
            assertThat(assessment).isNotNull();
            assertThat(assessment.getDecision()).isEqualTo(RiskDecision.MERGE);
        }

        // Direct DB verification: EXACTLY ONE assessment has is_current = true
        Integer currentCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM risk_assessments WHERE job_id = ? AND is_current = true",
                Integer.class,
                testJob.getId()
        );
        assertThat(currentCount).isEqualTo(1);

        // Service returns the single current assessment
        Optional<RiskAssessmentEntity> currentOpt = riskAssessmentService.getCurrentAssessment(testJob.getId());
        assertThat(currentOpt).isPresent();
        assertThat(currentOpt.get().isCurrent()).isTrue();
    }
}
