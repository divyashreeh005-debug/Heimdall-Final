package com.heimdall.service.verification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.heimdall.persistence.entity.VerificationAuditLogEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.ContextFileEntryRepository;
import com.heimdall.persistence.repository.FindingVerificationRepository;
import com.heimdall.persistence.repository.PullRequestContextRepository;
import com.heimdall.persistence.repository.PullRequestRepository;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.VerificationAuditLogRepository;
import com.heimdall.persistence.repository.WebhookDeliveryRepository;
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
class VerificationPersistenceIntegrationTest {

    static boolean composePostgresIsReachable() {
        try (Connection connection = DriverManager.getConnection(
                "jdbc:postgresql://localhost:5433/heimdall", "heimdall", "heimdall")) {
            return connection.isValid(2);
        } catch (Exception ex) {
            return false;
        }
    }

    @Autowired
    private VerificationPersistenceService persistenceService;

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
    private VerificationAuditLogRepository auditLogRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private RepositoryEntity testRepo;
    private PullRequestEntity testPr;
    private ReviewJobEntity testJob;
    private PullRequestContextEntity testContext;
    private AgentExecutionEntity testExecution;
    private ReviewFindingEntity testFinding;

    @BeforeEach
    void cleanAndSetup() {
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
                "del-" + UUID.randomUUID(),
                "pull_request",
                "opened",
                "heimdall/verification-repo",
                "RECEIVED"
        );
        deliveryRepository.saveAndFlush(delivery);

        testRepo = new RepositoryEntity(1001L, "heimdall", "verification-repo", "heimdall/verification-repo", 888L, "main");
        testRepo = repoRepository.saveAndFlush(testRepo);

        testPr = new PullRequestEntity(
                testRepo, 5001L, 99, "Add user search feature", "octocat",
                "main", "base-sha-111", "search-feature", "head-sha-222", "open", "https://github.com/heimdall/verification-repo/pull/99"
        );
        testPr = prRepository.saveAndFlush(testPr);

        testJob = new ReviewJobEntity(testRepo, testPr, 99, "head-sha-222", "base-sha-111", "pull_request.opened", delivery);
        testJob.setStatus(JobStatus.IN_PROGRESS);
        testJob = jobRepository.saveAndFlush(testJob);

        testContext = new PullRequestContextEntity(testJob, testRepo, testPr, 99, "base-sha-111", "head-sha-222");
        testContext.setTotalFilesChanged(1);
        testContext.setRetrievedFilesCount(1);
        testContext.setTotalContextBytes(250);
        testContext = contextRepository.saveAndFlush(testContext);

        String fileContent = """
                package com.example;
                public class Calculator {
                    public int sum(int[] arr) {
                        int s = 0;
                        for (int i = 0; i <= arr.length; i++) {
                            s += arr[i];
                        }
                        return s;
                    }
                }
                """;

        ContextFileEntryEntity fileEntry = new ContextFileEntryEntity("src/main/Calculator.java", null, ChangeType.MODIFIED, "java");
        fileEntry.setContext(testContext);
        fileEntry.setSourceContent(fileContent);
        fileEntry.setChangedLineRanges("5-8");
        fileEntry.setRetrievedLineRanges("1-11");
        fileEntry.setStatus(ContextFileStatus.RETRIEVED);
        fileEntry.setByteSize(fileContent.length());
        fileEntry.setTruncated(false);
        fileEntryRepository.saveAndFlush(fileEntry);

        testExecution = new AgentExecutionEntity();
        testExecution.setJob(testJob);
        testExecution.setAgentId("bug-detection-agent");
        testExecution.setAgentType(AgentType.BUG);
        testExecution.setStatus(AgentExecutionStatus.SUCCESS);
        testExecution.setStartedAt(Instant.now());
        testExecution.setDurationMs(800L);
        testExecution.setFindingsCount(1);
        testExecution = executionRepository.saveAndFlush(testExecution);

        testFinding = new ReviewFindingEntity();
        testFinding.setId(UUID.randomUUID());
        testFinding.setJob(testJob);
        testFinding.setExecution(testExecution);
        testFinding.setAgentType(AgentType.BUG);
        testFinding.setTitle("Off-by-one array boundary condition");
        testFinding.setDescription("Loop index accesses <= arr.length");
        testFinding.setSeverity(FindingSeverity.CRITICAL);
        testFinding.setConfidence(BigDecimal.valueOf(0.95));
        testFinding.setFilePath("src/main/Calculator.java");
        testFinding.setStartLine(5);
        testFinding.setEndLine(7);
        testFinding.setEvidenceSnippet("for (int i = 0; i <= arr.length; i++)");
        testFinding.setReasoningSummary("Index will throw ArrayIndexOutOfBoundsException");
        testFinding.setSuggestedRemediation("Change <= to <");
        testFinding.setVerificationStatus(VerificationStatus.UNVERIFIED);
        testFinding = findingRepository.saveAndFlush(testFinding);
    }

    @Test
    void initialVerificationPersistsOutcomeAndCreatesAuditLog() {
        List<VerificationResult> results = persistenceService.verifyAndPersistJobFindings(testJob.getId());

        assertThat(results).hasSize(1);
        VerificationResult result = results.get(0);
        assertThat(result.status()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(result.method()).isEqualTo(VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION);

        // Verify finding_verifications entity
        Optional<FindingVerificationEntity> verOpt = verificationRepository.findByFindingId(testFinding.getId());
        assertThat(verOpt).isPresent();
        FindingVerificationEntity ver = verOpt.get();
        assertThat(ver.getStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(ver.getVerificationMethod()).isEqualTo(VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION);
        assertThat(ver.getCommitSha()).isEqualTo("head-sha-222");
        assertThat(ver.getVerifierVersion()).isEqualTo("1.0.0");
        assertThat(ver.isChangedLineOverlap()).isTrue();
        assertThat(ver.isContextTruncated()).isFalse();

        // Verify finding's denormalized status
        ReviewFindingEntity updatedFinding = findingRepository.findById(testFinding.getId()).orElseThrow();
        assertThat(updatedFinding.getVerificationStatus()).isEqualTo(VerificationStatus.VERIFIED);

        // Verify audit log
        List<VerificationAuditLogEntity> auditLog = auditLogRepository.findByFindingIdOrderByRecordedAtDesc(testFinding.getId());
        assertThat(auditLog).hasSize(1);
        VerificationAuditLogEntity audit = auditLog.get(0);
        assertThat(audit.getAction()).isEqualTo("INITIAL_VERIFICATION");
        assertThat(audit.getPreviousStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(audit.getNewStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(audit.getVerificationMethod()).isEqualTo(VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION);
        assertThat(audit.getCommitSha()).isEqualTo("head-sha-222");
        assertThat(audit.getVerifierVersion()).isEqualTo("1.0.0");
    }

    @Test
    void reVerificationIsIdempotentAndDoesNotDuplicateAuditLog() {
        // Run first time
        persistenceService.verifyAndPersistJobFindings(testJob.getId());
        assertThat(auditLogRepository.findByFindingIdOrderByRecordedAtDesc(testFinding.getId())).hasSize(1);

        // Run second time with identical context
        List<VerificationResult> secondResults = persistenceService.verifyAndPersistJobFindings(testJob.getId());
        assertThat(secondResults).hasSize(1);
        assertThat(secondResults.get(0).status()).isEqualTo(VerificationStatus.VERIFIED);

        // Audit log must NOT contain duplicate entries
        List<VerificationAuditLogEntity> auditAfterSecond = auditLogRepository.findByFindingIdOrderByRecordedAtDesc(testFinding.getId());
        assertThat(auditAfterSecond).hasSize(1);
    }

    @Test
    void statusTransitionAppendsAuditLogEntry() {
        // First verification: initial outcome is VERIFIED
        persistenceService.verifyAndPersistJobFindings(testJob.getId());
        assertThat(auditLogRepository.findByFindingIdOrderByRecordedAtDesc(testFinding.getId())).hasSize(1);

        // Update finding to valid code that passes line range & existence checks but lacks deterministic bug pattern
        testFinding.setStartLine(4);
        testFinding.setEndLine(4);
        testFinding.setEvidenceSnippet("int s = 0;");
        findingRepository.saveAndFlush(testFinding);

        // Re-run verification
        List<VerificationResult> secondResults = persistenceService.verifyAndPersistJobFindings(testJob.getId());
        assertThat(secondResults).hasSize(1);
        assertThat(secondResults.get(0).status()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(secondResults.get(0).method()).isEqualTo(VerificationMethod.STRUCTURAL_EVIDENCE_UNCONFIRMED_DEFECT);

        // Verification entity updated
        FindingVerificationEntity updatedVer = verificationRepository.findByFindingId(testFinding.getId()).orElseThrow();
        assertThat(updatedVer.getStatus()).isEqualTo(VerificationStatus.UNVERIFIED);

        // Audit log has two records: INITIAL_VERIFICATION then STATUS_TRANSITION
        List<VerificationAuditLogEntity> auditTrail = auditLogRepository.findByFindingIdOrderByRecordedAtDesc(testFinding.getId());
        assertThat(auditTrail).hasSize(2);

        VerificationAuditLogEntity latest = auditTrail.get(0);
        assertThat(latest.getAction()).isEqualTo("STATUS_TRANSITION");
        assertThat(latest.getPreviousStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(latest.getNewStatus()).isEqualTo(VerificationStatus.UNVERIFIED);
        assertThat(latest.getVerificationMethod()).isEqualTo(VerificationMethod.STRUCTURAL_EVIDENCE_UNCONFIRMED_DEFECT);

        VerificationAuditLogEntity initial = auditTrail.get(1);
        assertThat(initial.getAction()).isEqualTo("INITIAL_VERIFICATION");
        assertThat(initial.getNewStatus()).isEqualTo(VerificationStatus.VERIFIED);
    }

    @Test
    void materialFieldUpdateWithoutStatusChangeAppendsVerificationUpdateAuditLog() {
        // Initial verification
        persistenceService.verifyAndPersistJobFindings(testJob.getId());
        assertThat(auditLogRepository.findByFindingIdOrderByRecordedAtDesc(testFinding.getId())).hasSize(1);

        // Manually update finding verification's reason to simulate an algorithm/verifier update
        FindingVerificationEntity ver = verificationRepository.findByFindingId(testFinding.getId()).orElseThrow();
        ver.setReason("Old reason before update");
        verificationRepository.saveAndFlush(ver);

        // Re-run verification: status stays VERIFIED, but reason changes -> VERIFICATION_UPDATE
        List<VerificationResult> results = persistenceService.verifyAndPersistJobFindings(testJob.getId());
        assertThat(results.get(0).status()).isEqualTo(VerificationStatus.VERIFIED);

        List<VerificationAuditLogEntity> auditTrail = auditLogRepository.findByFindingIdOrderByRecordedAtDesc(testFinding.getId());
        assertThat(auditTrail).hasSize(2);
        assertThat(auditTrail.get(0).getAction()).isEqualTo("VERIFICATION_UPDATE");
        assertThat(auditTrail.get(0).getPreviousStatus()).isEqualTo(VerificationStatus.VERIFIED);
        assertThat(auditTrail.get(0).getNewStatus()).isEqualTo(VerificationStatus.VERIFIED);
    }

    @Test
    void staleCommitShaMismatchThrowsIllegalStateException() {
        // Corrupt context headSha to simulate stale context
        testContext.setHeadSha("stale-sha-999");
        contextRepository.saveAndFlush(testContext);

        assertThatThrownBy(() -> persistenceService.verifyAndPersistJobFindings(testJob.getId()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Stale commit SHA detected");
    }

    @Test
    void queriesEnforceJobAndFindingBoundaries() {
        persistenceService.verifyAndPersistJobFindings(testJob.getId());

        // Verifications for this job exist
        List<FindingVerificationEntity> jobVerifications = persistenceService.getJobVerifications(testJob.getId());
        assertThat(jobVerifications).hasSize(1);

        // Verifications for an arbitrary other job ID return empty
        List<FindingVerificationEntity> otherJobVerifications = persistenceService.getJobVerifications(UUID.randomUUID());
        assertThat(otherJobVerifications).isEmpty();

        // Finding audit log for unknown finding is empty
        List<VerificationAuditLogEntity> unknownAudit = persistenceService.getFindingAuditLog(UUID.randomUUID());
        assertThat(unknownAudit).isEmpty();
    }
}
