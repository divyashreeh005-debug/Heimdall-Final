package com.heimdall.service.github;

import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.PullRequestContextRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobCleanupService {

    private static final Logger log = LoggerFactory.getLogger(JobCleanupService.class);

    private final AgentExecutionRepository executionRepository;
    private final ReviewFindingRepository findingRepository;
    private final PullRequestContextRepository contextRepository;

    public JobCleanupService(AgentExecutionRepository executionRepository,
            ReviewFindingRepository findingRepository,
            PullRequestContextRepository contextRepository) {
        this.executionRepository = executionRepository;
        this.findingRepository = findingRepository;
        this.contextRepository = contextRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void cleanup(UUID jobId) {
        try {
            executionRepository.deleteByJobId(jobId);
            findingRepository.deleteByJobId(jobId);
            contextRepository.deleteByJobId(jobId);
            log.info("Cleaned up stale data for job {} before retry", jobId);
        } catch (Exception ex) {
            log.warn("Cleanup of stale data failed for job {} (continuing): {}", jobId, ex.getMessage());
        }
    }
}