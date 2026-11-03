package com.heimdall.service.risk;

import static org.assertj.core.api.Assertions.assertThat;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.ChangeType;
import com.heimdall.common.ContextFileStatus;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.JobStatus;
import com.heimdall.common.VerificationStatus;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.ContextFileEntryEntity;
import com.heimdall.persistence.entity.FindingVerificationEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.RiskAssessmentEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.ContextFileEntryRepository;
import com.heimdall.persistence.repository.FindingVerificationRepository;
import com.heimdall.persistence.repository.PullRequestContextRepository;
import com.heimdall.persistence.repository.PullRequestRepository;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.RiskAssessmentRepository;
import com.heimdall.persistence.repository.WebhookDeliveryRepository;
import com.heimdall.service.verification.VerificationMethod;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
class RiskAssessmentPersistenceIntegrationTest {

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
    private ContextFileEntryRepository fileEntryRepository;

    @Autowired
    private AgentExecutionRepository executionRepository;

    @Autowired
    private ReviewFindingRepository findingRepository;

    @Autowired
    private FindingVerificationRepository verificationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private RepositoryEntity testRepo;
    private PullRequestEntity testPr;
    private ReviewJobEntity testJob;
    private PullRequestContextEntity testContext;

    @BeforeEach
    void cleanAndSetup() {
        jdbcTemplate.execute("DELETE FROM risk_assessments");
        jdbcTemplate.execute("DELETE FROM verification_audit_log");
        jdbcTemplate.execute("DELETE FROM finding_verifications");
        jdbcTemplate.execute("DELETE FROM review_findings");
        jdbcTemplate.execute("DELETE FROM agent_executions");
        jdbcTemplate.execute("DELETE FROM context_file_entries");
        jdbcTemplate.execute("DELETE FROM pull_request_contexts");
        jdbcTemplate.execute("DELETE FROM review_jobs");
        jdbcTemplate.execute("DELETE FROM pull_requests");
        jdbcTemplate.execute("DELETE FROM repositories");
        jdbcTemplate.execute("DELETE FROM webhook_deliveries");

        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                "del-" + UUID.randomUUID(), "pull_request", "opened", "heimdall/risk-repo", "RECEIVED"
        );
        deliveryRepository.saveAndFlush(delivery);

        testRepo = new RepositoryEntity(2001L, "heimdall", "risk-repo", "heimdall/risk-repo", 999L, "main");
        testRepo = repoRepository.saveAndFlush(testRepo);

        testPr = new PullRequestEntity(
                testRepo, 7001L, 55, "Feature PR", "developer", "main",
                "base-sha-100", "feature", "head-sha-200", "open", "https://github.com/heimdall/risk-repo/pull/55"
        );
        testPr = prRepository.saveAndFlush(testPr);

        testJob = new ReviewJobEntity(testRepo, testPr, 55, "head-sha-200", "base-sha-100", "pull_request.opened", delivery);
        testJob.setStatus(JobStatus.COMPLETED);
        testJob = jobRepository.saveAndFlush(testJob);

        testContext = new PullRequestContextEntity(testJob, testRepo, testPr, 55, "base-sha-100", "head-sha-200");
        testContext.setTotalFilesChanged(1);
        testContext.setRetrievedFilesCount(1);
        testContext.setTotalContextBytes(100);
        testContext.setTruncated(false);
        testContext = contextRepository.saveAndFlush(testContext);

        ContextFileEntryEntity fileEntry = new ContextFileEntryEntity("src/App.java", null, ChangeType.MODIFIED, "java");
        fileEntry.setContext(testContext);
        fileEntry.setSourceContent("public class App {}");
        fileEntry.setChangedLineRanges("1-1");
        fileEntry.setRetrievedLineRanges("1-1");
        fileEntry.setStatus(ContextFileStatus.RETRIEVED);
        fileEntry.setByteSize(19);
        fileEntryRepository.saveAndFlush(fileEntry);

        // Required agents
        AgentExecutionEntity bugExec = new AgentExecutionEntity();
        bugExec.setJob(testJob);
        bugExec.setAgentId("bug-detection-agent");
        bugExec.setAgentType(AgentType.BUG);
        bugExec.setStatus(AgentExecutionStatus.SUCCESS);
        bugExec.setStartedAt(Instant.now());
        bugExec.setCompletedAt(Instant.now());
        bugExec.setFindingsCount(0);
        executionRepository.saveAndFlush(bugExec);

        AgentExecutionEntity secExec = new AgentExecutionEntity();
        secExec.setJob(testJob);
        secExec.setAgentId("security-review-agent");
        secExec.setAgentType(AgentType.SECURITY);
        secExec.setStatus(AgentExecutionStatus.SUCCESS);
        secExec.setStartedAt(Instant.now());
        secExec.setCompletedAt(Instant.now());
        secExec.setFindingsCount(0);
        executionRepository.saveAndFlush(secExec);
    }

    @Test
    void cleanReviewProducesAndPersistsMergeRiskAssessment() {
        RiskAssessmentEntity assessment = riskAssessmentService.evaluateAndPersist(testJob.getId());

        assertThat(assessment.getDecision()).isEqualTo(RiskDecision.MERGE);
        assertThat(assessment.getRiskLevel()).isEqualTo(RiskLevel.LOW);
        assertThat(assessment.getRiskScore()).isEqualTo(0);
        assertThat(assessment.isCurrent()).isTrue();
        assertThat(assessment.getCommitSha()).isEqualTo("head-sha-200");
        assertThat(assessment.getAppliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_MERGE_CLEAN_VERIFIED);

        Optional<RiskAssessmentEntity> currentOpt = riskAssessmentService.getCurrentAssessment(testJob.getId());
        assertThat(currentOpt).isPresent();
        assertThat(currentOpt.get().getId()).isEqualTo(assessment.getId());
    }

    @Test
    void reAssessmentWithIdenticalInputsIsIdempotent() {
        RiskAssessmentEntity first = riskAssessmentService.evaluateAndPersist(testJob.getId());
        RiskAssessmentEntity second = riskAssessmentService.evaluateAndPersist(testJob.getId());

        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(riskAssessmentRepository.findByJobIdOrderByAssessedAtDesc(testJob.getId())).hasSize(1);
    }

    @Test
    void verifiedCriticalDefectProducesBlockAndArchivesPreviousAssessment() {
        // First assessment: clean -> MERGE
        RiskAssessmentEntity first = riskAssessmentService.evaluateAndPersist(testJob.getId());
        assertThat(first.getDecision()).isEqualTo(RiskDecision.MERGE);

        // Add a verified critical finding
        AgentExecutionEntity bugExec = executionRepository.findByJobId(testJob.getId()).get(0);
        bugExec.setFindingsCount(1);
        executionRepository.saveAndFlush(bugExec);

        ReviewFindingEntity finding = new ReviewFindingEntity();
        finding.setId(UUID.randomUUID());
        finding.setJob(testJob);
        finding.setExecution(bugExec);
        finding.setAgentType(AgentType.BUG);
        finding.setTitle("Critical logic defect");
        finding.setDescription("Array index out of bounds");
        finding.setSeverity(FindingSeverity.CRITICAL);
        finding.setConfidence(BigDecimal.valueOf(0.99));
        finding.setFilePath("src/App.java");
        finding.setStartLine(1);
        finding.setEndLine(1);
        finding.setEvidenceSnippet("public class App {}");
        finding.setReasoningSummary("Out of bounds");
        finding.setSuggestedRemediation("Fix index");
        finding.setVerificationStatus(VerificationStatus.VERIFIED);
        finding = findingRepository.saveAndFlush(finding);

        FindingVerificationEntity ver = new FindingVerificationEntity(
                finding, testJob, VerificationStatus.VERIFIED,
                VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION,
                "Confirmed defect", "src/App.java:1", "head-sha-200", "1.0.0",
                true, false, Instant.now()
        );
        verificationRepository.saveAndFlush(ver);

        // Re-assess
        RiskAssessmentEntity second = riskAssessmentService.evaluateAndPersist(testJob.getId());

        assertThat(second.getDecision()).isEqualTo(RiskDecision.BLOCK);
        assertThat(second.getRiskLevel()).isEqualTo(RiskLevel.CRITICAL);
        assertThat(second.isCurrent()).isTrue();
        assertThat(second.getAppliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_BLOCK_VERIFIED_CRITICAL);

        // History contains both assessments: first is archived (isCurrent=false), second is current
        List<RiskAssessmentEntity> history = riskAssessmentService.getAssessmentHistory(testJob.getId());
        assertThat(history).hasSize(2);
        assertThat(history.get(0).getId()).isEqualTo(second.getId());
        assertThat(history.get(0).isCurrent()).isTrue();
        assertThat(history.get(1).getId()).isEqualTo(first.getId());
        assertThat(history.get(1).isCurrent()).isFalse();
    }

    @Test
    void queryEnforcesJobBoundaries() {
        riskAssessmentService.evaluateAndPersist(testJob.getId());

        assertThat(riskAssessmentService.getCurrentAssessment(UUID.randomUUID())).isEmpty();
        assertThat(riskAssessmentService.getAssessmentHistory(UUID.randomUUID())).isEmpty();
    }
}
