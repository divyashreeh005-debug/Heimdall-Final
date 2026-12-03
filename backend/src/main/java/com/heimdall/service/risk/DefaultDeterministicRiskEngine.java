package com.heimdall.service.risk;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.JobStatus;
import com.heimdall.common.VerificationStatus;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.FindingVerificationEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class DefaultDeterministicRiskEngine implements DeterministicRiskEngine {

    private static final Logger log = LoggerFactory.getLogger(DefaultDeterministicRiskEngine.class);

    private static final Set<String> REQUIRED_AGENT_IDS = Set.of("bug-detection-agent", "security-review-agent");

    @Override
    public RiskAssessmentResult evaluate(
            ReviewJobEntity job,
            PullRequestEntity pr,
            Optional<PullRequestContextEntity> contextOpt,
            List<AgentExecutionEntity> executions,
            List<ReviewFindingEntity> findings,
            List<FindingVerificationEntity> verifications) {

        Objects.requireNonNull(job, "job must not be null");

        List<String> reasons = new ArrayList<>();
        Set<String> appliedRules = new LinkedHashSet<>();
        Set<UUID> contributingFindingIds = new LinkedHashSet<>();
        int rawScore = 0;
        boolean hasBlockCondition = false;
        boolean hasReviewCondition = false;

        String headSha = job.getHeadSha();

        // 1. Stale Commit SHA Guard
        if (pr != null && pr.getHeadSha() != null && !Objects.equals(headSha, pr.getHeadSha())) {
            hasBlockCondition = true;
            appliedRules.add(RiskAssessmentRule.RULE_BLOCK_STALE_COMMIT);
            reasons.add("Active review job commit SHA (" + headSha + ") does not match current PR head ("
                    + pr.getHeadSha() + "). Review is stale; merge is blocked until re-evaluated against PR head.");
            rawScore += 100;
        }

        if (contextOpt.isPresent() && !Objects.equals(headSha, contextOpt.get().getHeadSha())) {
            hasBlockCondition = true;
            appliedRules.add(RiskAssessmentRule.RULE_BLOCK_STALE_COMMIT);
            reasons.add("Repository context head SHA (" + contextOpt.get().getHeadSha()
                    + ") does not match active job head SHA (" + headSha + "). Stale context detected.");
            rawScore += 100;
        }

        // 2. Context Completeness & Truncation Check
        if (contextOpt.isEmpty()) {
            hasReviewCondition = true;
            appliedRules.add(RiskAssessmentRule.RULE_REVIEW_CONTEXT_TRUNCATED);
            reasons.add("Repository context could not be retrieved for review job. Human review required.");
            rawScore += 30;
        } else if (contextOpt.get().isTruncated()) {
            hasReviewCondition = true;
            appliedRules.add(RiskAssessmentRule.RULE_REVIEW_CONTEXT_TRUNCATED);
            reasons.add("Repository context was truncated (" + contextOpt.get().getTruncationReason()
                    + "). Full verification coverage cannot be guaranteed. Human review required.");
            rawScore += 30;
        }

        // 3. Agent Execution Completeness Check
        Set<String> executedAgentIds = executions.stream()
                .map(AgentExecutionEntity::getAgentId)
                .collect(Collectors.toSet());

        boolean missingRequiredAgents = !executedAgentIds.containsAll(REQUIRED_AGENT_IDS);
        boolean hasFailedExecutions = executions.stream()
                .anyMatch(e -> e.getStatus() == AgentExecutionStatus.FAILED || e.getStatus() == AgentExecutionStatus.TIMED_OUT);

        boolean hasIncompleteExecutions = executions.stream().anyMatch(e -> {
            if (e.getStatus() == AgentExecutionStatus.SUCCESS) {
                if (e.getStartedAt() == null || e.getCompletedAt() == null) {
                    return true;
                }
                long matchedFindings = findings.stream()
                        .filter(f -> (f.getExecution() != null && Objects.equals(f.getExecution().getId(), e.getId()))
                                || (f.getAgentType() == e.getAgentType()))
                        .count();
                return e.getFindingsCount() != matchedFindings;
            }
            return false;
        });

        if (missingRequiredAgents || hasFailedExecutions || hasIncompleteExecutions) {
            hasReviewCondition = true;
            appliedRules.add(RiskAssessmentRule.RULE_REVIEW_AGENT_INCOMPLETE);
            if (missingRequiredAgents) {
                reasons.add("Required review agents (" + REQUIRED_AGENT_IDS + ") have not all executed.");
            }
            if (hasFailedExecutions) {
                reasons.add("One or more review agent executions failed or timed out. Human review required.");
            }
            if (hasIncompleteExecutions) {
                reasons.add("One or more review agent executions reported inconsistent findings count or missing timestamps. Human review required.");
            }
            rawScore += 40;
        }

        // 4. Finding & Verification Analysis
        Map<UUID, FindingVerificationEntity> verMap = verifications.stream()
                .collect(Collectors.toMap(v -> v.getFinding().getId(), v -> v, (existing, replacement) -> existing));

        for (ReviewFindingEntity finding : findings) {
            FindingVerificationEntity ver = verMap.get(finding.getId());
            VerificationStatus status = (ver != null) ? ver.getStatus() : finding.getVerificationStatus();
            FindingSeverity severity = finding.getSeverity();

            // Stale finding verification check: verification must match current head commit SHA
            if (ver != null && ver.getCommitSha() != null && !Objects.equals(ver.getCommitSha(), headSha)) {
                hasBlockCondition = true;
                contributingFindingIds.add(finding.getId());
                appliedRules.add(RiskAssessmentRule.RULE_BLOCK_STALE_FINDING_VERIFICATION);
                reasons.add("Stale verification for finding in " + finding.getFilePath() + ":L"
                        + finding.getStartLine() + " against commit " + ver.getCommitSha()
                        + " does not match job head SHA (" + headSha + "). Merge blocked until re-verified.");
                rawScore += 100;
            }

            // Missing verification record or status fails closed
            if (status == null) {
                hasReviewCondition = true;
                contributingFindingIds.add(finding.getId());
                appliedRules.add(RiskAssessmentRule.RULE_REVIEW_MISSING_VERIFICATION);
                reasons.add("Finding in " + finding.getFilePath() + ":L" + finding.getStartLine()
                        + " (" + finding.getTitle() + ") is missing a verification record. Human review required.");
                rawScore += 30;
                continue;
            }

            // Missing or invalid severity fails closed
            if (severity == null) {
                hasReviewCondition = true;
                contributingFindingIds.add(finding.getId());
                appliedRules.add(RiskAssessmentRule.RULE_REVIEW_INVALID_SEVERITY);
                reasons.add("Finding in " + finding.getFilePath() + ":L" + finding.getStartLine()
                        + " (" + finding.getTitle() + ") has missing or invalid severity. Human review required.");
                rawScore += 30;
                continue;
            }

            if (status == VerificationStatus.VERIFIED) {
                contributingFindingIds.add(finding.getId());

                if (severity == FindingSeverity.CRITICAL) {
                    hasBlockCondition = true;
                    appliedRules.add(RiskAssessmentRule.RULE_BLOCK_VERIFIED_CRITICAL);
                    reasons.add("Verified critical defect in " + finding.getFilePath() + ":L"
                            + finding.getStartLine() + "-L" + finding.getEndLine() + " (" + finding.getTitle() + ").");
                    rawScore += 50;
                } else if (severity == FindingSeverity.HIGH && finding.getAgentType() == AgentType.SECURITY) {
                    hasBlockCondition = true;
                    appliedRules.add(RiskAssessmentRule.RULE_BLOCK_VERIFIED_SECURITY);
                    reasons.add("Verified high-severity security vulnerability in " + finding.getFilePath() + ":L"
                            + finding.getStartLine() + "-L" + finding.getEndLine() + " (" + finding.getTitle() + ").");
                    rawScore += 40;
                } else if (severity == FindingSeverity.HIGH) {
                    hasReviewCondition = true;
                    appliedRules.add(RiskAssessmentRule.RULE_REVIEW_VERIFIED_DEFECT);
                    reasons.add("Verified high-severity defect in " + finding.getFilePath() + ":L"
                            + finding.getStartLine() + "-L" + finding.getEndLine() + " (" + finding.getTitle() + ").");
                    rawScore += 30;
                } else if (severity == FindingSeverity.MEDIUM) {
                    hasReviewCondition = true;
                    appliedRules.add(RiskAssessmentRule.RULE_REVIEW_VERIFIED_DEFECT);
                    reasons.add("Verified medium-severity issue in " + finding.getFilePath() + ":L"
                            + finding.getStartLine() + "-L" + finding.getEndLine() + " (" + finding.getTitle() + ").");
                    rawScore += 15;
                } else {
                    rawScore += 5;
                }
            } else if (status == VerificationStatus.UNVERIFIED) {
                contributingFindingIds.add(finding.getId());
                if (severity == FindingSeverity.CRITICAL) {
                    hasReviewCondition = true;
                    appliedRules.add(RiskAssessmentRule.RULE_REVIEW_UNVERIFIED_HIGH_RISK);
                    reasons.add("Unverified critical candidate finding in " + finding.getFilePath() + ":L"
                            + finding.getStartLine() + "-L" + finding.getEndLine() + " (" + finding.getTitle() + "). Engineering review required.");
                    rawScore += 25;
                } else if (severity == FindingSeverity.HIGH) {
                    hasReviewCondition = true;
                    appliedRules.add(RiskAssessmentRule.RULE_REVIEW_UNVERIFIED_HIGH_RISK);
                    reasons.add("Unverified high-severity candidate finding in " + finding.getFilePath() + ":L"
                            + finding.getStartLine() + "-L" + finding.getEndLine() + " (" + finding.getTitle() + "). Engineering review required.");
                    rawScore += 20;
                } else if (severity == FindingSeverity.MEDIUM) {
                    hasReviewCondition = true;
                    appliedRules.add(RiskAssessmentRule.RULE_REVIEW_UNVERIFIED_MEDIUM_RISK);
                    reasons.add("Unverified medium-severity candidate finding in " + finding.getFilePath() + ":L"
                            + finding.getStartLine() + "-L" + finding.getEndLine() + " (" + finding.getTitle() + "). Engineering review recommended.");
                    rawScore += 10;
                } else {
                    // Fail-closed for UNVERIFIED LOW: cannot silently bypass verification policy
                    hasReviewCondition = true;
                    appliedRules.add(RiskAssessmentRule.RULE_REVIEW_UNVERIFIED_LOW_RISK);
                    reasons.add("Unverified low-severity candidate finding in " + finding.getFilePath() + ":L"
                            + finding.getStartLine() + "-L" + finding.getEndLine() + " (" + finding.getTitle() + "). Engineering review required.");
                    rawScore += 5;
                }
            }
            // REJECTED findings were dismissed by verification guard; they contribute 0 score and do not trigger BLOCK or REVIEW.
        }

        // 5. Final Deterministic Decision Resolution
        int finalScore = Math.min(100, Math.max(0, rawScore));
        RiskDecision decision;

        if (hasBlockCondition) {
            decision = RiskDecision.BLOCK;
        } else if (hasReviewCondition) {
            decision = RiskDecision.REVIEW;
        } else if (!missingRequiredAgents && !hasFailedExecutions && (job.getStatus() == JobStatus.COMPLETED || findings.isEmpty())) {
            decision = RiskDecision.MERGE;
            appliedRules.add(RiskAssessmentRule.RULE_MERGE_CLEAN_VERIFIED);
            reasons.add("All required review agents completed successfully, context is complete, and no blocking or unverified issues were detected. Merge permitted under policy.");
        } else {
            // Fail-closed default: if review job is not fully completed or state is uncertain, never default to MERGE
            decision = RiskDecision.REVIEW;
            reasons.add("Review job state incomplete or pending finalization. Failing closed to human review.");
        }

        // Risk Level mapping
        RiskLevel level;
        if (decision == RiskDecision.BLOCK || finalScore >= 80) {
            level = RiskLevel.CRITICAL;
        } else if (finalScore >= 60) {
            level = RiskLevel.HIGH;
        } else if (decision == RiskDecision.REVIEW || finalScore >= 30) {
            level = RiskLevel.MEDIUM;
        } else {
            level = RiskLevel.LOW;
        }

        log.info("Risk assessment for job {}: decision={}, level={}, score={}, appliedRules={}",
                job.getId(), decision, level, finalScore, appliedRules);

        return new RiskAssessmentResult(
                decision,
                level,
                finalScore,
                reasons,
                new ArrayList<>(contributingFindingIds),
                new ArrayList<>(appliedRules),
                headSha,
                ENGINE_VERSION,
                Instant.now()
        );
    }
}
