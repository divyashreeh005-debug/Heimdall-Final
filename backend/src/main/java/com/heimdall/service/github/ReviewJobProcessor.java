package com.heimdall.service.github;

import com.heimdall.common.FindingSeverity;
import com.heimdall.common.JobStatus;
import com.heimdall.common.VerificationStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.RiskAssessmentEntity;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.service.agent.AgentOrchestrator;
import com.heimdall.service.context.RepositoryContextEngine;
import com.heimdall.service.risk.RiskAssessmentService;
import com.heimdall.service.verification.VerificationPersistenceService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewJobProcessor {

    private static final Logger log = LoggerFactory.getLogger(ReviewJobProcessor.class);

    private final ReviewJobRepository reviewJobRepository;
    private final ReviewFindingRepository findingRepository;
    private final GitHubApiClient gitHubApiClient;
    private final RepositoryContextEngine contextEngine;
    private final AgentOrchestrator agentOrchestrator;
    private final VerificationPersistenceService verificationPersistenceService;
    private final RiskAssessmentService riskAssessmentService;
    private final HeimdallProperties properties;
    private final JobCleanupService jobCleanupService;

    public ReviewJobProcessor(ReviewJobRepository reviewJobRepository,
            ReviewFindingRepository findingRepository,
            GitHubApiClient gitHubApiClient,
            RepositoryContextEngine contextEngine,
            AgentOrchestrator agentOrchestrator,
            VerificationPersistenceService verificationPersistenceService,
            RiskAssessmentService riskAssessmentService,
            HeimdallProperties properties,
            JobCleanupService jobCleanupService) {
        this.reviewJobRepository = reviewJobRepository;
        this.findingRepository = findingRepository;
        this.gitHubApiClient = gitHubApiClient;
        this.contextEngine = contextEngine;
        this.agentOrchestrator = agentOrchestrator;
        this.verificationPersistenceService = verificationPersistenceService;
        this.riskAssessmentService = riskAssessmentService;
        this.properties = properties;
        this.jobCleanupService = jobCleanupService;
    }

    @Async
    public void processJobAsync(UUID jobId) {
        log.info("Processing review job jobId={}", jobId);

        try {
            // Step 1: cleanup in its OWN transaction (commits immediately)
            jobCleanupService.cleanup(jobId);

            // Step 2: process in a fresh transaction
            processJobSync(jobId);
        } catch (Exception ex) {
            log.error("processJobAsync uncaught error for job {}: {}", jobId, ex.getMessage(), ex);
        }
    }

    @Transactional
    public void processJobSync(UUID jobId) {
        ReviewJobEntity job = reviewJobRepository.findById(jobId).orElse(null);
        if (job == null) {
            log.error("Review job jobId={} not found", jobId);
            return;
        }

        // if (job.getStatus() == JobStatus.COMPLETED && job.getErrorMessage() == null)
        // {
        // log.info("Review job jobId={} is already completed successfully; skipping",
        // jobId);
        // return;
        // }

        job.setStatus(JobStatus.IN_PROGRESS);
        job.setAttemptCount(job.getAttemptCount() + 1);
        job.setUpdatedAt(Instant.now());
        reviewJobRepository.saveAndFlush(job);

        RepositoryEntity repo = job.getRepository();
        PullRequestEntity pr = job.getPullRequest();

        if (!properties.getGithub().isConfigured()) {
            String msg = "GitHub App is not configured; cannot retrieve diff";
            log.warn("Job jobId={} marked FAILED: {}", jobId, msg);
            job.setStatus(JobStatus.FAILED);
            job.setErrorMessage(msg);
            job.setCompletedAt(Instant.now());
            reviewJobRepository.save(job);
            return;
        }

        try {
            DiffResult diffResult = gitHubApiClient.getPullRequestDiff(
                    repo.getOwner(), repo.getName(), pr.getPrNumber(), repo.getInstallationId());

            job.setDiffContent(diffResult.content());
            job.setDiffSizeBytes(diffResult.sizeBytes());
            job.setDiffTruncated(diffResult.truncated());

            PullRequestContextEntity context = null;
            try {
                context = contextEngine.assembleContext(job);
            } catch (Exception ctxEx) {
                log.warn("Context assembly failed for job {}: {}", jobId, ctxEx.getMessage());
            }

            if (properties.getAgent().isEnabled() && context != null) {
                try {
                    agentOrchestrator.orchestrate(job, context);
                } catch (Exception agEx) {
                    log.warn("Agent orchestration failed for job {}: {}", jobId, agEx.getMessage());
                }
            }

            if (context != null) {
                try {
                    verificationPersistenceService.verifyAndPersistJobFindings(job.getId());
                } catch (Exception verEx) {
                    log.warn("Verification failed for job {}: {}", jobId, verEx.getMessage());
                }

                deduplicateFindings(job.getId());
                postInlineComments(job, repo, pr);
            }

            job.setStatus(JobStatus.COMPLETED);
            job.setErrorMessage(null);
            job.setCompletedAt(Instant.now());

            try {
                RiskAssessmentEntity assessment = riskAssessmentService.evaluateAndPersist(job.getId());
                if (assessment != null) {
                    try {
                        String conclusion = switch (assessment.getDecision()) {
                            case MERGE -> "success";
                            case REVIEW -> "neutral";
                            case BLOCK -> "failure";
                        };
                        String checkTitle = "HEIMDALL Verdict: " + assessment.getDecision().name()
                                + " (Risk Score: " + assessment.getRiskScore() + "/100)";
                        String checkSummary = (assessment.getDecisionReasons() != null
                                && !assessment.getDecisionReasons().isBlank())
                                        ? assessment.getDecisionReasons()
                                        : "Risk level: " + assessment.getRiskLevel().name();
                        gitHubApiClient.postCheckRun(
                                repo.getOwner(),
                                repo.getName(),
                                job.getHeadSha(),
                                conclusion,
                                checkTitle,
                                checkSummary,
                                repo.getInstallationId());
                    } catch (Exception checkEx) {
                        log.warn("Failed to post GitHub check run for job {}: {}", jobId, checkEx.getMessage());
                    }
                }
            } catch (Exception riskEx) {
                log.warn("Risk assessment failed for job {}: {}", jobId, riskEx.getMessage());
            }

            log.info("Job jobId={} completed (diff={} bytes)", jobId, diffResult.sizeBytes());
        } catch (Exception ex) {
            log.error("Job jobId={} failed fetching diff: {}", jobId, ex.getMessage());
            job.setStatus(JobStatus.FAILED);
            job.setErrorMessage("Diff retrieval failed: " + ex.getMessage());
            job.setCompletedAt(Instant.now());
        }

        reviewJobRepository.save(job);
    }

    private void deduplicateFindings(UUID jobId) {
        try {
            List<ReviewFindingEntity> findings = findingRepository.findByJobId(jobId);
            if (findings.size() <= 1) {
                return;
            }
            record FindingKey(String filePath, int startLine, String evidenceSnippet) {}

            Map<FindingKey, ReviewFindingEntity> bestByKey = new LinkedHashMap<>();
            List<ReviewFindingEntity> duplicates = new ArrayList<>();

            for (ReviewFindingEntity candidate : findings) {
                FindingKey key = new FindingKey(
                        candidate.getFilePath() != null ? candidate.getFilePath().trim() : "",
                        candidate.getStartLine(),
                        candidate.getEvidenceSnippet() != null ? candidate.getEvidenceSnippet().trim() : "");
                ReviewFindingEntity existing = bestByKey.get(key);
                if (existing == null) {
                    bestByKey.put(key, candidate);
                } else if (shouldReplaceExisting(candidate, existing)) {
                    duplicates.add(existing);
                    bestByKey.put(key, candidate);
                } else {
                    duplicates.add(candidate);
                }
            }

            if (!duplicates.isEmpty()) {
                findingRepository.deleteAll(duplicates);
                findingRepository.flush();
                log.info("Removed {} duplicate finding(s) for job {}", duplicates.size(), jobId);
            }
        } catch (Exception ex) {
            log.warn("Finding deduplication failed for job {}: {}", jobId, ex.getMessage());
        }
    }

    private static boolean shouldReplaceExisting(ReviewFindingEntity candidate, ReviewFindingEntity existing) {
        int candidateSeverity = severityRank(candidate.getSeverity());
        int existingSeverity = severityRank(existing.getSeverity());
        if (candidateSeverity != existingSeverity) {
            return candidateSeverity > existingSeverity;
        }
        return verificationRank(candidate.getVerificationStatus()) > verificationRank(existing.getVerificationStatus());
    }

    private static int severityRank(FindingSeverity severity) {
        return severity == null ? -1 : severity.ordinal();
    }

    private static int verificationRank(VerificationStatus status) {
        if (status == VerificationStatus.VERIFIED) {
            return 2;
        }
        if (status == VerificationStatus.UNVERIFIED) {
            return 1;
        }
        return 0;
    }

    private void postInlineComments(ReviewJobEntity job, RepositoryEntity repo, PullRequestEntity pr) {
        try {
            List<ReviewFindingEntity> findings = findingRepository.findByJobId(job.getId());
            for (ReviewFindingEntity finding : findings) {
                VerificationStatus status = finding.getVerificationStatus();
                if (status != VerificationStatus.VERIFIED && status != VerificationStatus.UNVERIFIED) {
                    continue;
                }
                try {
                    int targetLine = finding.getEndLine() > 0 ? finding.getEndLine() : finding.getStartLine();
                    String body = formatReviewCommentBody(finding);
                    gitHubApiClient.postReviewComment(
                            repo.getOwner(),
                            repo.getName(),
                            pr.getPrNumber(),
                            job.getHeadSha(),
                            finding.getFilePath(),
                            targetLine,
                            body,
                            repo.getInstallationId());
                } catch (Exception commentEx) {
                    log.warn("Failed to post inline comment for finding {} on job {}: {}",
                            finding.getId(), job.getId(), commentEx.getMessage());
                }
            }
        } catch (Exception ex) {
            log.warn("Failed to post inline comments for job {}: {}", job.getId(), ex.getMessage());
        }
    }

    private String formatReviewCommentBody(ReviewFindingEntity finding) {
        StringBuilder sb = new StringBuilder();
        sb.append("### HEIMDALL: ").append(finding.getTitle()).append("\n");
        sb.append("**Severity:** ").append(finding.getSeverity().name())
                .append(" | **Agent:** ").append(finding.getAgentType().name())
                .append(" | **Status:** ").append(finding.getVerificationStatus().name())
                .append("\n\n");
        sb.append(finding.getDescription()).append("\n\n");
        if (finding.getReasoningSummary() != null && !finding.getReasoningSummary().isBlank()) {
            sb.append("**Reasoning:** ").append(finding.getReasoningSummary()).append("\n\n");
        }
        if (finding.getSuggestedRemediation() != null && !finding.getSuggestedRemediation().isBlank()) {
            sb.append("**Suggested Remediation:**\n").append(finding.getSuggestedRemediation());
        }
        return sb.toString();
    }
}