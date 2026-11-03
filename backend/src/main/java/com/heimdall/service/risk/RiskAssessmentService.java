package com.heimdall.service.risk;

import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.FindingVerificationEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.RiskAssessmentEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.FindingVerificationRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.RiskAssessmentRepository;
import com.heimdall.service.context.RepositoryContextEngine;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RiskAssessmentService {

    private static final Logger log = LoggerFactory.getLogger(RiskAssessmentService.class);

    private final DeterministicRiskEngine riskEngine;
    private final ReviewJobRepository reviewJobRepository;
    private final RepositoryContextEngine contextEngine;
    private final AgentExecutionRepository executionRepository;
    private final ReviewFindingRepository findingRepository;
    private final FindingVerificationRepository verificationRepository;
    private final RiskAssessmentRepository riskAssessmentRepository;

    public RiskAssessmentService(DeterministicRiskEngine riskEngine,
                                 ReviewJobRepository reviewJobRepository,
                                 RepositoryContextEngine contextEngine,
                                 AgentExecutionRepository executionRepository,
                                 ReviewFindingRepository findingRepository,
                                 FindingVerificationRepository verificationRepository,
                                 RiskAssessmentRepository riskAssessmentRepository) {
        this.riskEngine = Objects.requireNonNull(riskEngine, "riskEngine must not be null");
        this.reviewJobRepository = Objects.requireNonNull(reviewJobRepository, "reviewJobRepository must not be null");
        this.contextEngine = Objects.requireNonNull(contextEngine, "contextEngine must not be null");
        this.executionRepository = Objects.requireNonNull(executionRepository, "executionRepository must not be null");
        this.findingRepository = Objects.requireNonNull(findingRepository, "findingRepository must not be null");
        this.verificationRepository = Objects.requireNonNull(verificationRepository, "verificationRepository must not be null");
        this.riskAssessmentRepository = Objects.requireNonNull(riskAssessmentRepository, "riskAssessmentRepository must not be null");
    }

    @Transactional
    public RiskAssessmentEntity evaluateAndPersist(UUID jobId) {
        ReviewJobEntity job = reviewJobRepository.findByIdForUpdate(jobId)
                .orElseThrow(() -> new IllegalArgumentException("Review job not found for ID: " + jobId));

        PullRequestEntity pr = job.getPullRequest();
        Optional<PullRequestContextEntity> contextOpt = contextEngine.getContextForJob(jobId);
        List<AgentExecutionEntity> executions = executionRepository.findByJobId(jobId);
        List<ReviewFindingEntity> findings = findingRepository.findByJobId(jobId);
        List<FindingVerificationEntity> verifications = verificationRepository.findByJobId(jobId);

        RiskAssessmentResult result = riskEngine.evaluate(job, pr, contextOpt, executions, findings, verifications);

        String appliedRulesJoined = String.join(",", result.appliedRuleIdentifiers());
        String reasonsJoined = String.join("\n", result.decisionReasons());
        String contributingIdsJoined = result.contributingFindingIds().stream()
                .map(UUID::toString)
                .collect(Collectors.joining(","));

        Optional<RiskAssessmentEntity> currentOpt = riskAssessmentRepository.findByJobIdAndIsCurrentTrue(jobId);

        if (currentOpt.isPresent()) {
            RiskAssessmentEntity current = currentOpt.get();

            // Stale evaluation check: if current assessment was evaluated against a newer commit SHA, reject stale overwrite
            if (!Objects.equals(current.getCommitSha(), result.commitSha())
                    && Objects.equals(current.getCommitSha(), job.getHeadSha())) {
                log.warn("Refusing stale risk assessment overwrite for job {}: current commit {} matches job head SHA, candidate has {}",
                        jobId, current.getCommitSha(), result.commitSha());
                return current;
            }

            boolean isIdentical = current.getDecision() == result.decision()
                    && current.getRiskLevel() == result.riskLevel()
                    && current.getRiskScore() == result.riskScore()
                    && Objects.equals(current.getCommitSha(), result.commitSha())
                    && Objects.equals(current.getDecisionReasons(), reasonsJoined)
                    && Objects.equals(current.getAppliedRuleIdentifiers(), appliedRulesJoined)
                    && Objects.equals(current.getContributingFindingIds(), contributingIdsJoined);

            if (isIdentical) {
                log.debug("Risk assessment for job {} is identical; preserving existing current record", jobId);
                return current;
            }

            // Atomically archive all existing current assessments for this job
            riskAssessmentRepository.archiveCurrentForJob(jobId);
        }

        // Persist new current assessment
        RiskAssessmentEntity newEntity = new RiskAssessmentEntity(
                job,
                job.getRepository(),
                result.decision(),
                result.riskLevel(),
                result.riskScore(),
                reasonsJoined,
                contributingIdsJoined,
                appliedRulesJoined,
                result.commitSha(),
                result.engineVersion(),
                true,
                result.assessedAt()
        );

        RiskAssessmentEntity saved = riskAssessmentRepository.save(newEntity);
        log.info("Persisted risk assessment {} for job {}: decision={}, level={}, score={}",
                saved.getId(), jobId, saved.getDecision(), saved.getRiskLevel(), saved.getRiskScore());
        return saved;
    }

    @Transactional(readOnly = true)
    public Optional<RiskAssessmentEntity> getCurrentAssessment(UUID jobId) {
        return riskAssessmentRepository.findByJobIdAndIsCurrentTrue(jobId);
    }

    @Transactional(readOnly = true)
    public List<RiskAssessmentEntity> getAssessmentHistory(UUID jobId) {
        return riskAssessmentRepository.findByJobIdOrderByAssessedAtDesc(jobId);
    }
}
