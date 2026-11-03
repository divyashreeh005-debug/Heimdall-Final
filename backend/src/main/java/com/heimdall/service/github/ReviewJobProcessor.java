package com.heimdall.service.github;

import com.heimdall.common.JobStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.service.agent.AgentOrchestrator;
import com.heimdall.service.context.RepositoryContextEngine;
import com.heimdall.service.risk.RiskAssessmentService;
import com.heimdall.service.verification.VerificationPersistenceService;
import java.time.Instant;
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
    private final GitHubApiClient gitHubApiClient;
    private final RepositoryContextEngine contextEngine;
    private final AgentOrchestrator agentOrchestrator;
    private final VerificationPersistenceService verificationPersistenceService;
    private final RiskAssessmentService riskAssessmentService;
    private final HeimdallProperties properties;

    public ReviewJobProcessor(ReviewJobRepository reviewJobRepository,
                              GitHubApiClient gitHubApiClient,
                              RepositoryContextEngine contextEngine,
                              AgentOrchestrator agentOrchestrator,
                              VerificationPersistenceService verificationPersistenceService,
                              RiskAssessmentService riskAssessmentService,
                              HeimdallProperties properties) {
        this.reviewJobRepository = reviewJobRepository;
        this.gitHubApiClient = gitHubApiClient;
        this.contextEngine = contextEngine;
        this.agentOrchestrator = agentOrchestrator;
        this.verificationPersistenceService = verificationPersistenceService;
        this.riskAssessmentService = riskAssessmentService;
        this.properties = properties;
    }

    @Async
    @Transactional
    public void processJobAsync(UUID jobId) {
        log.info("Processing review job jobId={}", jobId);
        processJobSync(jobId);
    }

    @Transactional
    public void processJobSync(UUID jobId) {
        ReviewJobEntity job = reviewJobRepository.findById(jobId).orElse(null);
        if (job == null) {
            log.error("Review job jobId={} not found", jobId);
            return;
        }

        if (job.getStatus() == JobStatus.COMPLETED) {
            log.info("Review job jobId={} is already completed; skipping", jobId);
            return;
        }

        job.setStatus(JobStatus.IN_PROGRESS);
        job.setAttemptCount(job.getAttemptCount() + 1);
        job.setUpdatedAt(Instant.now());
        reviewJobRepository.saveAndFlush(job);

        RepositoryEntity repo = job.getRepository();
        PullRequestEntity pr = job.getPullRequest();

        if (!properties.getGithub().isConfigured()) {
            String msg = "GitHub App is not configured with valid credentials; cannot retrieve diff";
            log.warn("Job jobId={} marked FAILED: {}", jobId, msg);
            job.setStatus(JobStatus.FAILED);
            job.setErrorMessage(msg);
            job.setUpdatedAt(Instant.now());
            job.setCompletedAt(Instant.now());
            reviewJobRepository.save(job);
            return;
        }

        try {
            // 1. Retrieve unified diff
            DiffResult diffResult = gitHubApiClient.getPullRequestDiff(
                    repo.getOwner(),
                    repo.getName(),
                    pr.getPrNumber(),
                    repo.getInstallationId()
            );

            job.setDiffContent(diffResult.content());
            job.setDiffSizeBytes(diffResult.sizeBytes());
            job.setDiffTruncated(diffResult.truncated());

            // 2. Phase 2 Milestone 2.1: Assemble bounded repository context
            PullRequestContextEntity context = null;
            try {
                context = contextEngine.assembleContext(job);
            } catch (Exception ctxEx) {
                log.warn("Repository context assembly encountered non-fatal error for job {}: {}", jobId, ctxEx.getMessage());
            }

            // 3. Phase 2 Milestone 2.2: Orchestrate review agents
            if (properties.getAgent().isEnabled() && context != null) {
                try {
                    agentOrchestrator.orchestrate(job, context);
                } catch (Exception agEx) {
                    log.warn("Agent orchestration encountered non-fatal error for job {}: {}", jobId, agEx.getMessage());
                }
            }

            // 4. Phase 3 Milestone 3.2: Verify candidate findings and persist audit trail
            if (context != null) {
                try {
                    verificationPersistenceService.verifyAndPersistJobFindings(job.getId());
                } catch (Exception verEx) {
                    log.warn("Verification guard encountered non-fatal error for job {}: {}", jobId, verEx.getMessage());
                }
            }

            job.setStatus(JobStatus.COMPLETED);
            job.setErrorMessage(null);
            job.setCompletedAt(Instant.now());
            job.setUpdatedAt(Instant.now());

            // 5. Phase 3 Milestone 3.3: Evaluate deterministic risk assessment
            try {
                riskAssessmentService.evaluateAndPersist(job.getId());
            } catch (Exception riskEx) {
                log.warn("Risk assessment evaluation encountered non-fatal error for job {}: {}", jobId, riskEx.getMessage());
            }

            log.info("Job jobId={} successfully completed (diff={} bytes, truncated={})",
                    jobId, diffResult.sizeBytes(), diffResult.truncated());
        } catch (Exception ex) {
            log.error("Job jobId={} failed fetching diff: {}", jobId, ex.getMessage());
            job.setStatus(JobStatus.FAILED);
            job.setErrorMessage("Diff retrieval failed: " + ex.getMessage());
            job.setCompletedAt(Instant.now());
            job.setUpdatedAt(Instant.now());

            try {
                riskAssessmentService.evaluateAndPersist(job.getId());
            } catch (Exception riskEx) {
                log.warn("Risk assessment fallback evaluation failed for job {}: {}", jobId, riskEx.getMessage());
            }
        }

        reviewJobRepository.save(job);
    }
}
