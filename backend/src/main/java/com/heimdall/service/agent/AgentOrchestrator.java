package com.heimdall.service.agent;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.ContextFileStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.ContextFileEntryEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;

@Service
public class AgentOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(AgentOrchestrator.class);

    private final List<ReviewAgent> registeredAgents;
    private final AgentPersistenceService persistenceService;
    private final HeimdallProperties properties;
    private final ThreadPoolTaskExecutor executor;

    public AgentOrchestrator(List<ReviewAgent> registeredAgents,
                             AgentPersistenceService persistenceService,
                             HeimdallProperties properties) {
        this.registeredAgents = registeredAgents != null ? new ArrayList<>(registeredAgents) : new ArrayList<>();
        this.persistenceService = persistenceService;
        this.properties = properties;
        this.executor = createExecutor(properties.getAgent());
        validateNoDuplicateAgentIds(this.registeredAgents);
    }

    private static ThreadPoolTaskExecutor createExecutor(HeimdallProperties.AgentConfig config) {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(config.getCorePoolSize());
        exec.setMaxPoolSize(config.getMaxPoolSize());
        exec.setQueueCapacity(config.getQueueCapacity());
        exec.setThreadNamePrefix("heimdall-agent-");
        exec.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        exec.setWaitForTasksToCompleteOnShutdown(true);
        exec.setAwaitTerminationSeconds(5);
        exec.initialize();
        return exec;
    }

    public synchronized void registerAgent(ReviewAgent agent) {
        Objects.requireNonNull(agent, "agent must not be null");
        for (ReviewAgent existing : registeredAgents) {
            if (existing.getAgentId().equals(agent.getAgentId())) {
                throw new IllegalStateException("Duplicate agentId detected: " + agent.getAgentId());
            }
        }
        registeredAgents.add(agent);
    }

    public List<ReviewAgent> getRegisteredAgents() {
        return List.copyOf(registeredAgents);
    }

    public OrchestratorResult orchestrate(ReviewJobEntity job, PullRequestContextEntity context) {
        return orchestrateAsync(job, context).join();
    }

    public CompletableFuture<OrchestratorResult> orchestrateAsync(ReviewJobEntity job, PullRequestContextEntity context) {
        Objects.requireNonNull(job, "job must not be null");
        Instant orchestratorStart = Instant.now();

        if (registeredAgents.isEmpty()) {
            log.info("No review agents registered for job {}; completing review orchestration with 0 findings", job.getId());
            return CompletableFuture.completedFuture(
                    OrchestratorResult.of(job.getId(), orchestratorStart, Instant.now(), List.of())
            );
        }

        validateNoDuplicateAgentIds(registeredAgents);

        List<ReviewAgent> agentsToRun = registeredAgents;
        if (job.getSelectedAgents() != null && !job.getSelectedAgents().isBlank()) {
            Set<String> selected = Arrays.stream(job.getSelectedAgents().split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toSet());
            if (!selected.isEmpty()) {
                agentsToRun = registeredAgents.stream()
                        .filter(agent -> selected.contains(agent.getAgentType().name()))
                        .toList();
            }
        }

        if (agentsToRun.isEmpty()) {
            log.info("No matching review agents selected for job {}; completing review orchestration with 0 findings", job.getId());
            return CompletableFuture.completedFuture(
                    OrchestratorResult.of(job.getId(), orchestratorStart, Instant.now(), List.of())
            );
        }

        AgentInput defaultInput = buildAgentInput(job, context, null);
        AgentInput impactInput = buildAgentInput(job, context, AgentType.IMPACT);
        Duration timeout = Duration.ofSeconds(properties.getAgent().getTimeoutSeconds());

        List<CompletableFuture<AgentResult>> agentFutures = new ArrayList<>();

        for (ReviewAgent agent : agentsToRun) {
            AgentInput inputForAgent = agent.getAgentType() == AgentType.IMPACT ? impactInput : defaultInput;
            agentFutures.add(executeAgentSafely(job, agent, inputForAgent, timeout));
        }

        return CompletableFuture.allOf(agentFutures.toArray(new CompletableFuture[0]))
                .thenApply(v -> {
                    List<AgentResult> results = agentFutures.stream()
                            .map(CompletableFuture::join)
                            .toList();
                    Instant orchestratorEnd = Instant.now();
                    return OrchestratorResult.of(job.getId(), orchestratorStart, orchestratorEnd, results);
                });
    }

    private CompletableFuture<AgentResult> executeAgentSafely(ReviewJobEntity job,
                                                             ReviewAgent agent,
                                                             AgentInput input,
                                                             Duration timeout) {
        Instant startedAt = Instant.now();
        AgentExecutionEntity executionEntity;
        try {
            executionEntity = persistenceService.initializeExecution(job, agent.getAgentId(), agent.getAgentType());
        } catch (Exception ex) {
            log.error("Failed to initialize execution for agent {}: {}", agent.getAgentId(), ex.getMessage());
            return CompletableFuture.completedFuture(
                    AgentResult.failure(UUID.randomUUID(), agent.getAgentId(), agent.getAgentType(),
                            startedAt, Instant.now(), "Initialization error: " + ex.getMessage())
            );
        }

        UUID executionId = executionEntity.getId();
        AtomicBoolean completedOrTimedOut = new AtomicBoolean(false);

        CompletableFuture<AgentResult> executionFuture;
        try {
            executionFuture = CompletableFuture.supplyAsync(() -> {
                try {
                    return agent.execute(input).join();
                } catch (Exception ex) {
                    throw new CompletionException(ex);
                }
            }, executor);
        } catch (RejectedExecutionException rex) {
            log.warn("Executor saturated; rejecting execution for agent {}: {}", agent.getAgentId(), rex.getMessage());
            Instant completedAt = Instant.now();
            persistenceService.recordFailure(executionId, completedAt, Duration.between(startedAt, completedAt), "Executor saturated");
            return CompletableFuture.completedFuture(
                    AgentResult.failure(executionId, agent.getAgentId(), agent.getAgentType(), startedAt, completedAt, "Executor saturated")
            );
        }

        return executionFuture
                .orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS)
                .handle((result, throwable) -> {
                    Instant completedAt = Instant.now();
                    Duration duration = Duration.between(startedAt, completedAt);

                    if (throwable != null) {
                        Throwable cause = unwrapThrowable(throwable);
                        if (cause instanceof TimeoutException) {
                            if (completedOrTimedOut.compareAndSet(false, true)) {
                                log.warn("Agent {} timed out after {}ms for job {}", agent.getAgentId(), timeout.toMillis(), job.getId());
                                persistenceService.recordTimeout(executionId, completedAt, duration,
                                        "Execution timed out after " + timeout.toMillis() + "ms");
                                return AgentResult.timedOut(executionId, agent.getAgentId(), agent.getAgentType(), startedAt, completedAt, timeout);
                            } else {
                                return AgentResult.timedOut(executionId, agent.getAgentId(), agent.getAgentType(), startedAt, completedAt, timeout);
                            }
                        } else {
                            if (completedOrTimedOut.compareAndSet(false, true)) {
                                String errMsg = cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
                                log.error("Agent {} threw exception for job {}: {}", agent.getAgentId(), job.getId(), errMsg);
                                persistenceService.recordFailure(executionId, completedAt, duration, errMsg);
                                return AgentResult.failure(executionId, agent.getAgentId(), agent.getAgentType(), startedAt, completedAt, errMsg);
                            } else {
                                return AgentResult.failure(executionId, agent.getAgentId(), agent.getAgentType(), startedAt, completedAt, cause.getMessage());
                            }
                        }
                    }

                    // Result produced
                    if (completedOrTimedOut.compareAndSet(false, true)) {
                        try {
                            if (result.status() == AgentExecutionStatus.SUCCESS) {
                                persistenceService.recordSuccess(executionId, completedAt, duration, result.findings());
                                return result;
                            } else {
                                persistenceService.recordFailure(executionId, completedAt, duration, result.errorMessage());
                                return result;
                            }
                        } catch (Exception valEx) {
                            log.error("Finding validation/persistence error for agent {}: {}", agent.getAgentId(), valEx.getMessage());
                            persistenceService.recordFailure(executionId, completedAt, duration, "Finding validation failed: " + valEx.getMessage());
                            return AgentResult.failure(executionId, agent.getAgentId(), agent.getAgentType(), startedAt, completedAt,
                                    "Finding validation failed: " + valEx.getMessage());
                        }
                    } else {
                        log.warn("Late completion dropped for agent {} because it was already finalized", agent.getAgentId());
                        return AgentResult.timedOut(executionId, agent.getAgentId(), agent.getAgentType(), startedAt, completedAt, timeout);
                    }
                });
    }

    private AgentInput buildAgentInput(ReviewJobEntity job, PullRequestContextEntity context, AgentType targetAgent) {
        boolean includeRepoContext = targetAgent == AgentType.IMPACT;
        List<AgentContextFile> contextFiles = new ArrayList<>();
        if (context != null && context.getFileEntries() != null) {
            for (ContextFileEntryEntity entry : context.getFileEntries()) {
                boolean isRepoContext = entry.getStatus() == ContextFileStatus.REPOSITORY_CONTEXT;
                if (isRepoContext && !includeRepoContext) {
                    continue;
                }
                contextFiles.add(new AgentContextFile(
                        entry.getFilePath(),
                        entry.getChangeType(),
                        entry.getLanguage(),
                        entry.getChangedLineRanges(),
                        entry.getRetrievedLineRanges(),
                        entry.getSourceContent(),
                        entry.getPatchSnippet(),
                        entry.getByteSize(),
                        isRepoContext,
                        isRepoContext ? entry.getStatusDetail() : null
                ));
            }
        }

        return new AgentInput(
                job.getId(),
                job.getRepository().getId(),
                job.getRepository().getFullName(),
                job.getPullRequest().getId(),
                job.getPullRequest().getPrNumber(),
                context != null ? context.getBaseSha() : "0000000000000000000000000000000000000000",
                context != null ? context.getHeadSha() : "0000000000000000000000000000000000000000",
                job.getTriggerEvent() != null ? job.getTriggerEvent() : "pull_request",
                contextFiles,
                Duration.ofSeconds(properties.getAgent().getTimeoutSeconds()),
                properties.getContext().getMaxTotalContextBytes(),
                properties.getContext().getMaxFiles()
        );
    }

    private static Throwable unwrapThrowable(Throwable t) {
        if (t instanceof CompletionException || t instanceof ExecutionException) {
            return t.getCause() != null ? unwrapThrowable(t.getCause()) : t;
        }
        return t;
    }

    private static void validateNoDuplicateAgentIds(List<ReviewAgent> agents) {
        Set<String> seen = new HashSet<>();
        for (ReviewAgent a : agents) {
            if (!seen.add(a.getAgentId())) {
                throw new IllegalStateException("Duplicate agentId detected among registered agents: " + a.getAgentId());
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        log.info("Shutting down AgentOrchestrator thread pool executor");
        executor.shutdown();
    }
}
