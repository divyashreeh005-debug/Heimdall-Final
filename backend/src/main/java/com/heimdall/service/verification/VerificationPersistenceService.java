package com.heimdall.service.verification;

import com.heimdall.common.VerificationStatus;
import com.heimdall.persistence.entity.FindingVerificationEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.VerificationAuditLogEntity;
import com.heimdall.persistence.repository.FindingVerificationRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.VerificationAuditLogRepository;
import com.heimdall.service.context.RepositoryContextEngine;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VerificationPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(VerificationPersistenceService.class);

    private final VerificationGuard verificationGuard;
    private final ReviewJobRepository reviewJobRepository;
    private final ReviewFindingRepository findingRepository;
    private final FindingVerificationRepository verificationRepository;
    private final VerificationAuditLogRepository auditLogRepository;
    private final RepositoryContextEngine contextEngine;

    public VerificationPersistenceService(VerificationGuard verificationGuard,
                                          ReviewJobRepository reviewJobRepository,
                                          ReviewFindingRepository findingRepository,
                                          FindingVerificationRepository verificationRepository,
                                          VerificationAuditLogRepository auditLogRepository,
                                          RepositoryContextEngine contextEngine) {
        this.verificationGuard = Objects.requireNonNull(verificationGuard, "verificationGuard must not be null");
        this.reviewJobRepository = Objects.requireNonNull(reviewJobRepository, "reviewJobRepository must not be null");
        this.findingRepository = Objects.requireNonNull(findingRepository, "findingRepository must not be null");
        this.verificationRepository = Objects.requireNonNull(verificationRepository, "verificationRepository must not be null");
        this.auditLogRepository = Objects.requireNonNull(auditLogRepository, "auditLogRepository must not be null");
        this.contextEngine = Objects.requireNonNull(contextEngine, "contextEngine must not be null");
    }

    @Transactional
    public List<VerificationResult> verifyAndPersistJobFindings(UUID jobId) {
        ReviewJobEntity job = reviewJobRepository.findById(jobId)
                .orElseThrow(() -> new IllegalArgumentException("Review job not found for ID: " + jobId));

        Optional<PullRequestContextEntity> contextOpt = contextEngine.getContextForJob(jobId);
        if (contextOpt.isEmpty()) {
            log.warn("Cannot verify findings for job {}: pull request context not found", jobId);
            return List.of();
        }

        PullRequestContextEntity contextEntity = contextOpt.get();

        // Stale commit SHA consistency check
        if (!job.getHeadSha().equals(contextEntity.getHeadSha())) {
            log.error("Stale commit SHA mismatch for job {}: job headSha={}, context headSha={}",
                    jobId, job.getHeadSha(), contextEntity.getHeadSha());
            throw new IllegalStateException("Stale commit SHA detected: context headSha does not match active job headSha");
        }

        VerificationContext verificationContext = VerificationContext.from(contextEntity);
        List<ReviewFindingEntity> findingEntities = findingRepository.findByJobId(jobId);

        List<VerificationResult> results = new ArrayList<>(findingEntities.size());

        for (ReviewFindingEntity findingEntity : findingEntities) {
            VerificationResult result;
            if (findingEntity.getVerificationStatus() == VerificationStatus.REJECTED) {
                VerificationMethod method = resolveAgentRejectionMethod(findingEntity);
                String reason = (findingEntity.getReasoningSummary() != null && !findingEntity.getReasoningSummary().isBlank())
                        ? findingEntity.getReasoningSummary()
                        : "Hallucination detected during agent grounding check.";
                List<String> refs = findingEntity.getFilePath() != null
                        ? List.of(findingEntity.getFilePath())
                        : List.of();
                result = VerificationResult.rejected(
                        findingEntity.getId(),
                        method,
                        reason,
                        refs,
                        job.getHeadSha()
                );
            } else {
                result = verificationGuard.verify(findingEntity, verificationContext);
            }
            results.add(result);

            persistVerificationAndAudit(findingEntity, job, result);
        }

        log.info("Completed verification for job {}: total={}, verified={}, unverified={}, rejected={}",
                jobId,
                results.size(),
                results.stream().filter(r -> r.status() == VerificationStatus.VERIFIED).count(),
                results.stream().filter(r -> r.status() == VerificationStatus.UNVERIFIED).count(),
                results.stream().filter(r -> r.status() == VerificationStatus.REJECTED).count());

        return results;
    }

    private static VerificationMethod resolveAgentRejectionMethod(ReviewFindingEntity finding) {
        String title = finding.getTitle() != null ? finding.getTitle().toLowerCase() : "";
        String reasoning = finding.getReasoningSummary() != null ? finding.getReasoningSummary().toLowerCase() : "";
        if (title.contains("hallucinated file") || reasoning.contains("file not found")) {
            return VerificationMethod.REJECTED_FILE_NOT_FOUND;
        }
        return VerificationMethod.REJECTED_EVIDENCE_MISMATCH;
    }

    private void persistVerificationAndAudit(ReviewFindingEntity finding, ReviewJobEntity job, VerificationResult result) {
        Optional<FindingVerificationEntity> existingOpt = verificationRepository.findByFindingId(finding.getId());

        String evidenceRefsJoined = result.evidenceReferences() != null
                ? String.join("\n", result.evidenceReferences())
                : "";

        if (existingOpt.isPresent()) {
            FindingVerificationEntity existing = existingOpt.get();

            // Comprehensive idempotency check: inspect all material fields defining verification outcome
            boolean isIdentical = existing.getStatus() == result.status()
                    && existing.getVerificationMethod() == result.method()
                    && Objects.equals(existing.getCommitSha(), result.commitSha())
                    && Objects.equals(existing.getReason(), result.reason())
                    && Objects.equals(existing.getEvidenceReferences(), evidenceRefsJoined)
                    && Objects.equals(existing.getVerifierVersion(), result.verifierVersion())
                    && existing.isChangedLineOverlap() == result.changedLineOverlap()
                    && existing.isContextTruncated() == result.contextTruncated();

            if (isIdentical) {
                log.debug("Verification outcome identical for finding {}; preserving existing record idempotently", finding.getId());
                return;
            }

            // State or material metadata has transitioned or changed
            VerificationStatus prevStatus = existing.getStatus();
            String auditAction = (prevStatus != result.status()) ? "STATUS_TRANSITION" : "VERIFICATION_UPDATE";

            existing.setStatus(result.status());
            existing.setVerificationMethod(result.method());
            existing.setReason(result.reason());
            existing.setEvidenceReferences(evidenceRefsJoined);
            existing.setCommitSha(result.commitSha());
            existing.setVerifierVersion(result.verifierVersion());
            existing.setChangedLineOverlap(result.changedLineOverlap());
            existing.setContextTruncated(result.contextTruncated());
            existing.setVerifiedAt(result.verifiedAt());
            existing.setUpdatedAt(Instant.now());
            verificationRepository.save(existing);

            // Update finding's denormalized verification status
            finding.setVerificationStatus(result.status());
            findingRepository.save(finding);

            // Append to audit log
            VerificationAuditLogEntity audit = new VerificationAuditLogEntity(
                    finding,
                    job,
                    prevStatus,
                    result.status(),
                    result.method(),
                    result.reason(),
                    result.commitSha(),
                    result.verifierVersion(),
                    auditAction
            );
            auditLogRepository.save(audit);

        } else {
            // Initial verification
            FindingVerificationEntity entity = new FindingVerificationEntity(
                    finding,
                    job,
                    result.status(),
                    result.method(),
                    result.reason(),
                    evidenceRefsJoined,
                    result.commitSha(),
                    result.verifierVersion(),
                    result.changedLineOverlap(),
                    result.contextTruncated(),
                    result.verifiedAt()
            );
            verificationRepository.save(entity);

            // Update finding's denormalized verification status
            finding.setVerificationStatus(result.status());
            findingRepository.save(finding);

            // Append initial audit entry
            VerificationAuditLogEntity audit = new VerificationAuditLogEntity(
                    finding,
                    job,
                    VerificationStatus.UNVERIFIED,
                    result.status(),
                    result.method(),
                    result.reason(),
                    result.commitSha(),
                    result.verifierVersion(),
                    "INITIAL_VERIFICATION"
            );
            auditLogRepository.save(audit);
        }
    }

    @Transactional(readOnly = true)
    public List<FindingVerificationEntity> getJobVerifications(UUID jobId) {
        return verificationRepository.findByJobId(jobId);
    }

    @Transactional(readOnly = true)
    public Optional<FindingVerificationEntity> getFindingVerification(UUID findingId) {
        return verificationRepository.findByFindingId(findingId);
    }

    @Transactional(readOnly = true)
    public List<VerificationAuditLogEntity> getFindingAuditLog(UUID findingId) {
        return auditLogRepository.findByFindingIdOrderByRecordedAtDesc(findingId);
    }

    @Transactional(readOnly = true)
    public List<VerificationAuditLogEntity> getJobAuditLog(UUID jobId) {
        return auditLogRepository.findByJobIdOrderByRecordedAtDesc(jobId);
    }
}
