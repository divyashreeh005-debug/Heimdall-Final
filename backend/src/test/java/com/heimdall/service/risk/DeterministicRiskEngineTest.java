package com.heimdall.service.risk;

import static org.assertj.core.api.Assertions.assertThat;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.JobStatus;
import com.heimdall.common.VerificationStatus;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.FindingVerificationEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.service.verification.VerificationMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DeterministicRiskEngineTest {

    private DefaultDeterministicRiskEngine riskEngine;
    private RepositoryEntity repo;
    private PullRequestEntity pr;
    private ReviewJobEntity job;
    private PullRequestContextEntity context;
    private AgentExecutionEntity bugExecution;
    private AgentExecutionEntity secExecution;

    @BeforeEach
    void setUp() {
        riskEngine = new DefaultDeterministicRiskEngine();

        repo = new RepositoryEntity(100L, "owner", "repo", "owner/repo", 1L, "main");
        repo.setId(UUID.randomUUID());

        pr = new PullRequestEntity(
                repo, 1L, 10, "Feature PR", "alice", "main", "base-sha-1",
                "feature", "head-sha-1", "open", "https://github.com/owner/repo/pull/10"
        );
        pr.setId(UUID.randomUUID());

        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity("del-1", "pull_request", "opened", "owner/repo", "PROCESSED");

        job = new ReviewJobEntity(repo, pr, 10, "head-sha-1", "base-sha-1", "pull_request.opened", delivery);
        job.setId(UUID.randomUUID());
        job.setStatus(JobStatus.COMPLETED);

        context = new PullRequestContextEntity(job, repo, pr, 10, "base-sha-1", "head-sha-1");
        context.setTruncated(false);

        bugExecution = new AgentExecutionEntity();
        bugExecution.setId(UUID.randomUUID());
        bugExecution.setJob(job);
        bugExecution.setAgentId("bug-detection-agent");
        bugExecution.setAgentType(AgentType.BUG);
        bugExecution.setStatus(AgentExecutionStatus.SUCCESS);
        bugExecution.setStartedAt(Instant.now().minusSeconds(10));
        bugExecution.setCompletedAt(Instant.now());
        bugExecution.setFindingsCount(0);

        secExecution = new AgentExecutionEntity();
        secExecution.setId(UUID.randomUUID());
        secExecution.setJob(job);
        secExecution.setAgentId("security-review-agent");
        secExecution.setAgentType(AgentType.SECURITY);
        secExecution.setStatus(AgentExecutionStatus.SUCCESS);
        secExecution.setStartedAt(Instant.now().minusSeconds(10));
        secExecution.setCompletedAt(Instant.now());
        secExecution.setFindingsCount(0);
    }

    @Test
    void cleanFullyCompletedReviewProducesMergeDecision() {
        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(),
                List.of()
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.MERGE);
        assertThat(result.riskLevel()).isEqualTo(RiskLevel.LOW);
        assertThat(result.riskScore()).isEqualTo(0);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_MERGE_CLEAN_VERIFIED);
        assertThat(result.contributingFindingIds()).isEmpty();
    }

    @Test
    void verifiedCriticalDefectProducesBlockDecision() {
        ReviewFindingEntity finding = createFinding(FindingSeverity.CRITICAL, AgentType.BUG);
        FindingVerificationEntity ver = createVerification(finding, VerificationStatus.VERIFIED, VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION);

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(finding),
                List.of(ver)
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.BLOCK);
        assertThat(result.riskLevel()).isEqualTo(RiskLevel.CRITICAL);
        assertThat(result.riskScore()).isGreaterThanOrEqualTo(50);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_BLOCK_VERIFIED_CRITICAL);
        assertThat(result.contributingFindingIds()).contains(finding.getId());
    }

    @Test
    void verifiedHighSecurityVulnerabilityProducesBlockDecision() {
        ReviewFindingEntity finding = createFinding(FindingSeverity.HIGH, AgentType.SECURITY);
        FindingVerificationEntity ver = createVerification(finding, VerificationStatus.VERIFIED, VerificationMethod.DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION);

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(finding),
                List.of(ver)
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.BLOCK);
        assertThat(result.riskLevel()).isEqualTo(RiskLevel.CRITICAL);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_BLOCK_VERIFIED_SECURITY);
        assertThat(result.contributingFindingIds()).contains(finding.getId());
    }

    @Test
    void unverifiedHighRiskFindingProducesReviewDecision() {
        ReviewFindingEntity finding = createFinding(FindingSeverity.HIGH, AgentType.BUG);
        FindingVerificationEntity ver = createVerification(finding, VerificationStatus.UNVERIFIED, VerificationMethod.STRUCTURAL_EVIDENCE_UNCONFIRMED_DEFECT);

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(finding),
                List.of(ver)
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_UNVERIFIED_HIGH_RISK);
        assertThat(result.contributingFindingIds()).contains(finding.getId());
    }

    @Test
    void incompleteAgentExecutionProducesReviewDecision() {
        // secExecution missing
        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution),
                List.of(),
                List.of()
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_AGENT_INCOMPLETE);
    }

    @Test
    void failedAgentExecutionProducesReviewDecision() {
        secExecution.setStatus(AgentExecutionStatus.FAILED);

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(),
                List.of()
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_AGENT_INCOMPLETE);
    }

    @Test
    void truncatedContextProducesReviewDecisionAndCannotMerge() {
        context.setTruncated(true);
        context.setTruncationReason("Byte budget 1MB exceeded");

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(),
                List.of()
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_CONTEXT_TRUNCATED);
    }

    @Test
    void missingContextProducesReviewDecision() {
        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.empty(),
                List.of(bugExecution, secExecution),
                List.of(),
                List.of()
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_CONTEXT_TRUNCATED);
    }

    @Test
    void staleCommitShaProducesBlockDecision() {
        pr.setHeadSha("newer-head-sha-999"); // PR head moved forward

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(),
                List.of()
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.BLOCK);
        assertThat(result.riskScore()).isEqualTo(100);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_BLOCK_STALE_COMMIT);
    }

    @Test
    void rejectedFindingDoesNotBlockOrForceReview() {
        ReviewFindingEntity rejectedFinding = createFinding(FindingSeverity.CRITICAL, AgentType.BUG);
        FindingVerificationEntity ver = createVerification(rejectedFinding, VerificationStatus.REJECTED, VerificationMethod.REJECTED_PATH_TRAVERSAL);

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(rejectedFinding),
                List.of(ver)
        );

        // Discarded/rejected findings do not trigger BLOCK or REVIEW
        assertThat(result.decision()).isEqualTo(RiskDecision.MERGE);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_MERGE_CLEAN_VERIFIED);
        assertThat(result.contributingFindingIds()).doesNotContain(rejectedFinding.getId());
    }

    @Test
    void unverifiedLowFindingForcesReviewDecisionFailClosed() {
        ReviewFindingEntity lowFinding = createFinding(FindingSeverity.LOW, AgentType.BUG);
        FindingVerificationEntity ver = createVerification(lowFinding, VerificationStatus.UNVERIFIED, VerificationMethod.STRUCTURAL_EVIDENCE_UNCONFIRMED_DEFECT);

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(lowFinding),
                List.of(ver)
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_UNVERIFIED_LOW_RISK);
        assertThat(result.contributingFindingIds()).contains(lowFinding.getId());
    }

    @Test
    void missingVerificationRecordFailsClosedToReview() {
        ReviewFindingEntity finding = createFinding(FindingSeverity.MEDIUM, AgentType.BUG);
        finding.setVerificationStatus(null); // No fallback status

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(finding),
                List.of() // No verification entity
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_MISSING_VERIFICATION);
        assertThat(result.contributingFindingIds()).contains(finding.getId());
    }

    @Test
    void missingSeverityFailsClosedToReview() {
        ReviewFindingEntity finding = createFinding(null, AgentType.BUG);
        FindingVerificationEntity ver = createVerification(finding, VerificationStatus.VERIFIED, VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION);

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(finding),
                List.of(ver)
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_INVALID_SEVERITY);
        assertThat(result.contributingFindingIds()).contains(finding.getId());
    }

    @Test
    void staleFindingVerificationProducesBlockDecision() {
        ReviewFindingEntity finding = createFinding(FindingSeverity.LOW, AgentType.BUG);
        FindingVerificationEntity staleVer = new FindingVerificationEntity(
                finding, job, VerificationStatus.VERIFIED, VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION,
                "Stale check", "src/main/App.java:10", "old-commit-sha-different", "1.0.0", true, false, Instant.now()
        );

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(finding),
                List.of(staleVer)
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.BLOCK);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_BLOCK_STALE_FINDING_VERIFICATION);
        assertThat(result.contributingFindingIds()).contains(finding.getId());
    }

    @Test
    void agentExecutionMissingTimestampsForcesReview() {
        bugExecution.setCompletedAt(null); // Incomplete execution state

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(),
                List.of()
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_AGENT_INCOMPLETE);
    }

    @Test
    void agentExecutionInconsistentFindingsCountForcesReview() {
        ReviewFindingEntity finding = createFinding(FindingSeverity.LOW, AgentType.BUG);
        FindingVerificationEntity ver = createVerification(finding, VerificationStatus.REJECTED, VerificationMethod.REJECTED_PATH_TRAVERSAL);
        bugExecution.setFindingsCount(99); // Inconsistent with actual finding count (1)

        RiskAssessmentResult result = riskEngine.evaluate(
                job, pr, Optional.of(context),
                List.of(bugExecution, secExecution),
                List.of(finding),
                List.of(ver)
        );

        assertThat(result.decision()).isEqualTo(RiskDecision.REVIEW);
        assertThat(result.appliedRuleIdentifiers()).contains(RiskAssessmentRule.RULE_REVIEW_AGENT_INCOMPLETE);
    }

    private ReviewFindingEntity createFinding(FindingSeverity severity, AgentType agentType) {
        ReviewFindingEntity finding = new ReviewFindingEntity();
        finding.setId(UUID.randomUUID());
        finding.setJob(job);
        AgentExecutionEntity exec = (agentType == AgentType.SECURITY) ? secExecution : bugExecution;
        finding.setExecution(exec);
        if (exec != null) {
            exec.setFindingsCount(exec.getFindingsCount() + 1);
        }
        finding.setSeverity(severity);
        finding.setAgentType(agentType);
        finding.setTitle("Sample Defect");
        finding.setDescription("Sample defect description");
        finding.setConfidence(BigDecimal.valueOf(0.95));
        finding.setFilePath("src/main/App.java");
        finding.setStartLine(10);
        finding.setEndLine(12);
        finding.setEvidenceSnippet("sample evidence");
        finding.setReasoningSummary("sample reasoning");
        finding.setSuggestedRemediation("sample fix");
        finding.setVerificationStatus(VerificationStatus.UNVERIFIED);
        return finding;
    }

    private FindingVerificationEntity createVerification(ReviewFindingEntity finding, VerificationStatus status, VerificationMethod method) {
        FindingVerificationEntity ver = new FindingVerificationEntity(
                finding, job, status, method, "Reason for verification",
                "src/main/App.java:10", "head-sha-1", "1.0.0", true, false, Instant.now()
        );
        ver.setId(UUID.randomUUID());
        return ver;
    }
}
