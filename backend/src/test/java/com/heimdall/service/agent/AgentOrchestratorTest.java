package com.heimdall.service.agent;

import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AgentOrchestratorTest {

    private AgentPersistenceService persistenceService;
    private HeimdallProperties properties;
    private ReviewJobEntity job;
    private PullRequestContextEntity context;

    @BeforeEach
    void setUp() {
        persistenceService = Mockito.mock(AgentPersistenceService.class);
        properties = new HeimdallProperties();
        properties.getAgent().setTimeoutSeconds(1); // 1-second timeout for quick test execution
        properties.getAgent().setCorePoolSize(4);
        properties.getAgent().setMaxPoolSize(4);
        properties.getAgent().setQueueCapacity(10);

        job = new ReviewJobEntity();
        job.setId(UUID.randomUUID());

        RepositoryEntity repo = new RepositoryEntity();
        repo.setId(UUID.randomUUID());
        repo.setFullName("acme/test-repo");
        job.setRepository(repo);

        PullRequestEntity pr = new PullRequestEntity();
        pr.setId(UUID.randomUUID());
        pr.setPrNumber(101);
        job.setPullRequest(pr);

        context = new PullRequestContextEntity();
        context.setId(UUID.randomUUID());
        context.setBaseSha("base-sha-123");
        context.setHeadSha("head-sha-456");
        context.setFileEntries(new ArrayList<>());
    }

    private AgentExecutionEntity mockExecution(UUID executionId, String agentId, AgentType agentType) {
        AgentExecutionEntity entity = new AgentExecutionEntity();
        entity.setId(executionId);
        entity.setJob(job);
        entity.setAgentId(agentId);
        entity.setAgentType(agentType);
        entity.setStatus(AgentExecutionStatus.IN_PROGRESS);
        entity.setStartedAt(Instant.now());
        return entity;
    }

    @Test
    void noAgentsRegisteredReturnsEmptyResult() {
        AgentOrchestrator orchestrator = new AgentOrchestrator(List.of(), persistenceService, properties);

        OrchestratorResult result = orchestrator.orchestrate(job, context);

        assertThat(result.jobId()).isEqualTo(job.getId());
        assertThat(result.agentResults()).isEmpty();
        assertThat(result.successfulAgents()).isEqualTo(0);
        assertThat(result.failedAgents()).isEqualTo(0);
        assertThat(result.totalFindings()).isEqualTo(0);
        verify(persistenceService, never()).initializeExecution(any(), any(), any());
    }

    @Test
    void rejectsDuplicateAgentIds() {
        ReviewAgent agent1 = new DeterministicStubAgent("agent-1", AgentType.BUG, 0, false, List.of());
        ReviewAgent agent2 = new DeterministicStubAgent("agent-1", AgentType.SECURITY, 0, false, List.of());

        assertThatThrownBy(() -> new AgentOrchestrator(List.of(agent1, agent2), persistenceService, properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Duplicate agentId detected");
    }

    @Test
    void multipleAgentsExecuteConcurrentlyAndSucceed() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        when(persistenceService.initializeExecution(job, "bug-agent", AgentType.BUG))
                .thenReturn(mockExecution(id1, "bug-agent", AgentType.BUG));
        when(persistenceService.initializeExecution(job, "sec-agent", AgentType.SECURITY))
                .thenReturn(mockExecution(id2, "sec-agent", AgentType.SECURITY));

        ReviewFinding f1 = ReviewFinding.builder()
                .id(UUID.randomUUID())
                .agentType(AgentType.BUG)
                .title("Null Pointer Risk")
                .description("Dereference without null check")
                .severity(FindingSeverity.MEDIUM)
                .confidence(0.85)
                .filePath("src/App.java")
                .lineRange(10, 15)
                .evidenceSnippet("app.run();")
                .reasoningSummary("app may be null")
                .suggestedRemediation("Add if (app != null)")
                .build();

        ReviewAgent agent1 = new DeterministicStubAgent("bug-agent", AgentType.BUG, 20, false, List.of(f1));
        ReviewAgent agent2 = new DeterministicStubAgent("sec-agent", AgentType.SECURITY, 20, false, List.of());

        AgentOrchestrator orchestrator = new AgentOrchestrator(List.of(agent1, agent2), persistenceService, properties);
        OrchestratorResult result = orchestrator.orchestrate(job, context);

        assertThat(result.agentResults()).hasSize(2);
        assertThat(result.successfulAgents()).isEqualTo(2);
        assertThat(result.failedAgents()).isEqualTo(0);
        assertThat(result.timedOutAgents()).isEqualTo(0);
        assertThat(result.totalFindings()).isEqualTo(1);

        verify(persistenceService).recordSuccess(eq(id1), any(), any(), eq(List.of(f1)));
        verify(persistenceService).recordSuccess(eq(id2), any(), any(), eq(List.of()));
    }

    @Test
    void isolatesFailureWhenOneAgentThrowsException() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        when(persistenceService.initializeExecution(job, "bug-agent", AgentType.BUG))
                .thenReturn(mockExecution(id1, "bug-agent", AgentType.BUG));
        when(persistenceService.initializeExecution(job, "failing-agent", AgentType.SECURITY))
                .thenReturn(mockExecution(id2, "failing-agent", AgentType.SECURITY));

        ReviewFinding f1 = ReviewFinding.builder()
                .agentType(AgentType.BUG)
                .title("Unchecked Index")
                .description("Array bounds")
                .severity(FindingSeverity.LOW)
                .confidence(0.70)
                .filePath("src/Data.java")
                .lineRange(5, 5)
                .evidenceSnippet("arr[i]")
                .reasoningSummary("index i unchecked")
                .suggestedRemediation("Check i < arr.length")
                .build();

        ReviewAgent agent1 = new DeterministicStubAgent("bug-agent", AgentType.BUG, 10, false, List.of(f1));
        ReviewAgent failingAgent = new DeterministicStubAgent("failing-agent", AgentType.SECURITY, 10, true, List.of());

        AgentOrchestrator orchestrator = new AgentOrchestrator(List.of(agent1, failingAgent), persistenceService, properties);
        OrchestratorResult result = orchestrator.orchestrate(job, context);

        assertThat(result.agentResults()).hasSize(2);
        assertThat(result.successfulAgents()).isEqualTo(1);
        assertThat(result.failedAgents()).isEqualTo(1);
        assertThat(result.totalFindings()).isEqualTo(1);

        verify(persistenceService).recordSuccess(eq(id1), any(), any(), eq(List.of(f1)));
        verify(persistenceService).recordFailure(eq(id2), any(), any(), eq("Simulated agent runtime failure"));
    }

    @Test
    void isolatesTimeoutWhenOneAgentTimesOut() {
        UUID id1 = UUID.randomUUID();
        UUID id2 = UUID.randomUUID();

        when(persistenceService.initializeExecution(job, "fast-agent", AgentType.BUG))
                .thenReturn(mockExecution(id1, "fast-agent", AgentType.BUG));
        when(persistenceService.initializeExecution(job, "slow-agent", AgentType.IMPACT))
                .thenReturn(mockExecution(id2, "slow-agent", AgentType.IMPACT));

        // fast agent completes in 10ms, slow agent sleeps 1500ms (configured timeout is 1s / 1000ms)
        ReviewAgent fastAgent = new DeterministicStubAgent("fast-agent", AgentType.BUG, 10, false, List.of());
        ReviewAgent slowAgent = new DeterministicStubAgent("slow-agent", AgentType.IMPACT, 1500, false, List.of());

        AgentOrchestrator orchestrator = new AgentOrchestrator(List.of(fastAgent, slowAgent), persistenceService, properties);
        OrchestratorResult result = orchestrator.orchestrate(job, context);

        assertThat(result.successfulAgents()).isEqualTo(1);
        assertThat(result.timedOutAgents()).isEqualTo(1);

        verify(persistenceService).recordSuccess(eq(id1), any(), any(), any());
        verify(persistenceService).recordTimeout(eq(id2), any(), any(), any());
        verify(persistenceService, never()).recordSuccess(eq(id2), any(), any(), any());
    }

    @Test
    void executorSaturationSafelyHandledWhenQueueSaturated() {
        // Set up an orchestrator with executor capacity 1
        HeimdallProperties restrictedProps = new HeimdallProperties();
        restrictedProps.getAgent().setCorePoolSize(1);
        restrictedProps.getAgent().setMaxPoolSize(1);
        restrictedProps.getAgent().setQueueCapacity(1); // Capacity 1
        restrictedProps.getAgent().setTimeoutSeconds(2);

        // We launch 4 slow agents; 1 executes, 1 queued, remaining 2 rejected by executor
        List<ReviewAgent> agents = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            String aid = "agent-" + i;
            UUID eid = UUID.randomUUID();
            when(persistenceService.initializeExecution(job, aid, AgentType.CUSTOM))
                    .thenReturn(mockExecution(eid, aid, AgentType.CUSTOM));
            agents.add(new DeterministicStubAgent(aid, AgentType.CUSTOM, 200, false, List.of()));
        }

        AgentOrchestrator orchestrator = new AgentOrchestrator(agents, persistenceService, restrictedProps);
        OrchestratorResult result = orchestrator.orchestrate(job, context);

        assertThat(result.agentResults()).hasSize(4);
        // At least some agents were rejected due to queue saturation without throwing uncaught exceptions
        boolean anySaturated = result.agentResults().stream()
                .anyMatch(r -> r.status() == AgentExecutionStatus.FAILED && r.errorMessage() != null && r.errorMessage().contains("Executor saturated"));
        assertThat(anySaturated).isTrue();
    }

    @Test
    void scopesRepositoryContextFilesToImpactAgentOnly() {
        var changedEntry = new com.heimdall.persistence.entity.ContextFileEntryEntity(
                "utils.py", null, com.heimdall.common.ChangeType.MODIFIED, "Python"
        );
        changedEntry.setStatus(com.heimdall.common.ContextFileStatus.RETRIEVED);
        changedEntry.setSourceContent("def query(): pass");

        var repoEntry = new com.heimdall.persistence.entity.ContextFileEntryEntity(
                "main.py", null, com.heimdall.common.ChangeType.UNKNOWN, "Python"
        );
        repoEntry.setStatus(com.heimdall.common.ContextFileStatus.REPOSITORY_CONTEXT);
        repoEntry.setSourceContent("from utils import query\nquery()");

        context.setFileEntries(List.of(changedEntry, repoEntry));

        UUID bugExecId = UUID.randomUUID();
        UUID impactExecId = UUID.randomUUID();
        when(persistenceService.initializeExecution(job, "bug-agent", AgentType.BUG))
                .thenReturn(mockExecution(bugExecId, "bug-agent", AgentType.BUG));
        when(persistenceService.initializeExecution(job, "impact-agent", AgentType.IMPACT))
                .thenReturn(mockExecution(impactExecId, "impact-agent", AgentType.IMPACT));

        List<String> bugFiles = new ArrayList<>();
        List<String> impactFiles = new ArrayList<>();

        ReviewAgent bugAgent = new ReviewAgent() {
            @Override public String getAgentId() { return "bug-agent"; }
            @Override public AgentType getAgentType() { return AgentType.BUG; }
            @Override public CompletableFuture<AgentResult> execute(AgentInput input) {
                input.contextFiles().forEach(f -> bugFiles.add(f.filePath()));
                return CompletableFuture.completedFuture(
                        AgentResult.success(bugExecId, getAgentId(), getAgentType(), Instant.now(), Instant.now(), List.of())
                );
            }
        };
        ReviewAgent impactAgent = new ReviewAgent() {
            @Override public String getAgentId() { return "impact-agent"; }
            @Override public AgentType getAgentType() { return AgentType.IMPACT; }
            @Override public CompletableFuture<AgentResult> execute(AgentInput input) {
                input.contextFiles().forEach(f -> impactFiles.add(f.filePath()));
                return CompletableFuture.completedFuture(
                        AgentResult.success(impactExecId, getAgentId(), getAgentType(), Instant.now(), Instant.now(), List.of())
                );
            }
        };

        AgentOrchestrator orchestrator = new AgentOrchestrator(List.of(bugAgent, impactAgent), persistenceService, properties);
        orchestrator.orchestrate(job, context);

        assertThat(bugFiles).containsExactly("utils.py");
        assertThat(impactFiles).containsExactlyInAnyOrder("utils.py", "main.py");
    }

    private static class DeterministicStubAgent implements ReviewAgent {
        private final String agentId;
        private final AgentType agentType;
        private final long delayMs;
        private final boolean shouldThrow;
        private final List<ReviewFinding> findings;

        DeterministicStubAgent(String agentId, AgentType agentType, long delayMs, boolean shouldThrow, List<ReviewFinding> findings) {
            this.agentId = agentId;
            this.agentType = agentType;
            this.delayMs = delayMs;
            this.shouldThrow = shouldThrow;
            this.findings = findings;
        }

        @Override
        public String getAgentId() {
            return agentId;
        }

        @Override
        public AgentType getAgentType() {
            return agentType;
        }

        @Override
        public CompletableFuture<AgentResult> execute(AgentInput input) {
            return CompletableFuture.supplyAsync(() -> {
                if (delayMs > 0) {
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Agent interrupted", e);
                    }
                }
                if (shouldThrow) {
                    throw new RuntimeException("Simulated agent runtime failure");
                }
                return AgentResult.success(UUID.randomUUID(), agentId, agentType, Instant.now().minusMillis(delayMs), Instant.now(), findings);
            });
        }
    }
}
