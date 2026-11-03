package com.heimdall.service.agent;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AgentPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(AgentPersistenceService.class);

    private final AgentExecutionRepository executionRepository;
    private final ReviewFindingRepository findingRepository;

    public AgentPersistenceService(AgentExecutionRepository executionRepository,
                                   ReviewFindingRepository findingRepository) {
        this.executionRepository = executionRepository;
        this.findingRepository = findingRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AgentExecutionEntity initializeExecution(ReviewJobEntity job, String agentId, AgentType agentType) {
        Optional<AgentExecutionEntity> existing = executionRepository.findByJobIdAndAgentId(job.getId(), agentId);
        if (existing.isPresent()) {
            throw new IllegalArgumentException("Agent execution already exists for job " + job.getId() + " and agent " + agentId);
        }

        AgentExecutionEntity entity = new AgentExecutionEntity();
        entity.setJob(job);
        entity.setAgentId(agentId);
        entity.setAgentType(agentType);
        entity.setStatus(AgentExecutionStatus.IN_PROGRESS);
        entity.setStartedAt(Instant.now());
        entity.setFindingsCount(0);

        return executionRepository.saveAndFlush(entity);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordSuccess(UUID executionId, Instant completedAt, Duration duration, List<ReviewFinding> findings) {
        AgentExecutionEntity execution = executionRepository.findById(executionId).orElse(null);
        if (execution == null) {
            log.error("Cannot record success: execution {} not found", executionId);
            return false;
        }

        if (execution.getStatus() != AgentExecutionStatus.IN_PROGRESS) {
            log.warn("Late completion ignored for execution {}: status is already {}", executionId, execution.getStatus());
            return false;
        }

        // Validate each finding before persisting
        for (ReviewFinding finding : findings) {
            validateFinding(finding);
        }

        long durationMs = duration != null ? duration.toMillis() : Duration.between(execution.getStartedAt(), completedAt).toMillis();

        int rows = executionRepository.updateExecutionIfStatusMatches(
                executionId,
                AgentExecutionStatus.SUCCESS,
                completedAt,
                durationMs,
                null,
                findings.size(),
                AgentExecutionStatus.IN_PROGRESS
        );

        if (rows == 0) {
            log.warn("Execution {} status changed concurrently; cannot record success", executionId);
            return false;
        }

        // Persist findings linked to the execution and job
        for (ReviewFinding finding : findings) {
            ReviewFindingEntity fe = new ReviewFindingEntity();
            fe.setId(finding.id() != null ? finding.id() : UUID.randomUUID());
            fe.setExecution(execution);
            fe.setJob(execution.getJob());
            fe.setAgentType(finding.agentType());
            fe.setTitle(finding.title());
            fe.setDescription(finding.description());
            fe.setSeverity(finding.severity());
            fe.setConfidence(BigDecimal.valueOf(finding.confidence()).setScale(2, RoundingMode.HALF_UP));
            fe.setFilePath(finding.filePath());
            fe.setStartLine(finding.startLine());
            fe.setEndLine(finding.endLine());
            fe.setEvidenceSnippet(finding.evidenceSnippet());
            fe.setReasoningSummary(finding.reasoningSummary());
            fe.setSuggestedRemediation(finding.suggestedRemediation());
            fe.setVerificationStatus(finding.verificationStatus());
            findingRepository.save(fe);
        }

        log.info("Recorded SUCCESS for execution {} with {} findings", executionId, findings.size());
        return true;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordFailure(UUID executionId, Instant completedAt, Duration duration, String errorMessage) {
        AgentExecutionEntity execution = executionRepository.findById(executionId).orElse(null);
        if (execution == null) {
            log.error("Cannot record failure: execution {} not found", executionId);
            return false;
        }

        if (execution.getStatus() != AgentExecutionStatus.IN_PROGRESS) {
            log.warn("Failure update ignored for execution {}: status is already {}", executionId, execution.getStatus());
            return false;
        }

        long durationMs = duration != null ? duration.toMillis() : Duration.between(execution.getStartedAt(), completedAt).toMillis();

        int rows = executionRepository.updateExecutionIfStatusMatches(
                executionId,
                AgentExecutionStatus.FAILED,
                completedAt,
                durationMs,
                sanitizeError(errorMessage),
                0,
                AgentExecutionStatus.IN_PROGRESS
        );

        return rows > 0;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordTimeout(UUID executionId, Instant completedAt, Duration duration, String errorMessage) {
        AgentExecutionEntity execution = executionRepository.findById(executionId).orElse(null);
        if (execution == null) {
            log.error("Cannot record timeout: execution {} not found", executionId);
            return false;
        }

        if (execution.getStatus() != AgentExecutionStatus.IN_PROGRESS) {
            log.warn("Timeout update ignored for execution {}: status is already {}", executionId, execution.getStatus());
            return false;
        }

        long durationMs = duration != null ? duration.toMillis() : Duration.between(execution.getStartedAt(), completedAt).toMillis();

        int rows = executionRepository.updateExecutionIfStatusMatches(
                executionId,
                AgentExecutionStatus.TIMED_OUT,
                completedAt,
                durationMs,
                sanitizeError(errorMessage),
                0,
                AgentExecutionStatus.IN_PROGRESS
        );

        return rows > 0;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordCancelled(UUID executionId, Instant completedAt, Duration duration, String reason) {
        AgentExecutionEntity execution = executionRepository.findById(executionId).orElse(null);
        if (execution == null) {
            return false;
        }

        long durationMs = duration != null ? duration.toMillis() : Duration.between(execution.getStartedAt(), completedAt).toMillis();

        int rows = executionRepository.updateExecutionIfStatusMatches(
                executionId,
                AgentExecutionStatus.CANCELLED,
                completedAt,
                durationMs,
                sanitizeError(reason),
                0,
                AgentExecutionStatus.IN_PROGRESS
        );

        return rows > 0;
    }

    private void validateFinding(ReviewFinding finding) {
        if (finding == null) {
            throw new IllegalArgumentException("Finding must not be null");
        }
        if (finding.filePath() == null || finding.filePath().isBlank()) {
            throw new IllegalArgumentException("Finding filePath must not be empty");
        }
        if (finding.startLine() <= 0 || finding.endLine() < finding.startLine()) {
            throw new IllegalArgumentException("Invalid line range: " + finding.startLine() + " - " + finding.endLine());
        }
        if (finding.confidence() < 0.0 || finding.confidence() > 1.0) {
            throw new IllegalArgumentException("Confidence must be between 0.0 and 1.0: " + finding.confidence());
        }
        if (finding.evidenceSnippet() == null || finding.evidenceSnippet().isBlank()) {
            throw new IllegalArgumentException("Evidence snippet must not be blank");
        }
    }

    private String sanitizeError(String msg) {
        if (msg == null) {
            return null;
        }
        String sanitized = msg.length() > 2000 ? msg.substring(0, 2000) + "... [truncated]" : msg;
        return sanitized.replaceAll("(?i)(ghp_[a-zA-Z0-9]{36}|github_pat_[a-zA-Z0-9_]{82}|bearer\\s+[a-zA-Z0-9._-]+)", "[REDACTED]");
    }
}
