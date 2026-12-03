package com.heimdall.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.heimdall.api.dto.ReviewJobDto;
import com.heimdall.common.AgentExecutionStatus;
import com.heimdall.common.AgentType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.JobStatus;
import com.heimdall.common.VerificationStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.config.SecurityConfig;
import com.heimdall.persistence.entity.AgentExecutionEntity;
import com.heimdall.persistence.entity.FindingVerificationEntity;
import com.heimdall.persistence.entity.PullRequestContextEntity;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewFindingEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.RiskAssessmentEntity;
import com.heimdall.persistence.entity.UserEntity;
import com.heimdall.persistence.entity.UserGitHubInstallationEntity;
import com.heimdall.persistence.entity.VerificationAuditLogEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.security.ApiKeyAuthenticationFilter;
import com.heimdall.security.AuthorizationService;
import com.heimdall.security.HeimdallAuthenticationToken;
import com.heimdall.security.HeimdallUserPrincipal;
import com.heimdall.security.RequestIdFilter;
import com.heimdall.security.SecurityErrorHandlers;
import com.heimdall.service.context.RepositoryContextEngine;
import com.heimdall.service.github.ReviewJobService;
import com.heimdall.service.risk.RiskAssessmentService;
import com.heimdall.service.risk.RiskDecision;
import com.heimdall.service.risk.RiskLevel;
import com.heimdall.service.verification.VerificationMethod;
import com.heimdall.service.verification.VerificationPersistenceService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = ReviewJobController.class)
@Import({ SecurityConfig.class, RequestIdFilter.class, ApiKeyAuthenticationFilter.class,
        AuthorizationService.class, SecurityErrorHandlers.class })
@EnableConfigurationProperties(HeimdallProperties.class)
class ReviewJobControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private ReviewJobService reviewJobService;
    @MockitoBean private ReviewJobRepository reviewJobRepository;
    @MockitoBean private RepositoryContextEngine contextEngine;
    @MockitoBean private AgentExecutionRepository executionRepository;
    @MockitoBean private ReviewFindingRepository findingRepository;
    @MockitoBean private VerificationPersistenceService verificationPersistenceService;
    @MockitoBean private RiskAssessmentService riskAssessmentService;
    @MockitoBean private com.heimdall.service.github.ManualReviewTriggerService manualReviewTriggerService;
    @MockitoBean private com.heimdall.security.TokenService tokenService;
    @MockitoBean private com.heimdall.persistence.repository.UserGitHubInstallationRepository userGitHubInstallationRepository;
    @MockitoBean private com.heimdall.persistence.repository.RepositoryRepository repositoryRepository;

    private UUID jobId;
    private ReviewJobEntity jobEntity;
    private RepositoryEntity repoEntity;
    private PullRequestEntity prEntity;
    private AgentExecutionEntity bugExecution;
    private AgentExecutionEntity secExecution;
    private ReviewFindingEntity findingEntity;
    private HeimdallAuthenticationToken authToken;

    @BeforeEach
    void setUp() {
        jobId = UUID.randomUUID();
        UUID testUserId = UUID.randomUUID();

        repoEntity = new RepositoryEntity(101L, "org", "sample-repo", "org/sample-repo", 555L, "main");
        repoEntity.setId(UUID.randomUUID());

        UserEntity testUser = new UserEntity("test@example.com", "hashed-password", "Test User", "USER");
        testUser.setId(testUserId);

        UserGitHubInstallationEntity installation = new UserGitHubInstallationEntity(
                testUser, 101L, "org", "Organization");

        when(userGitHubInstallationRepository.findByUserIdAndStatus(testUserId, "ACTIVE"))
                .thenReturn(List.of(installation));
        when(repositoryRepository.findByInstallationIdAndActiveTrue(101L))
                .thenReturn(List.of(repoEntity));

        HeimdallUserPrincipal principal = new HeimdallUserPrincipal(
                testUserId, "test@example.com", Set.of("org/sample-repo"), false);
        authToken = new HeimdallAuthenticationToken(principal);

        prEntity = new PullRequestEntity(
                repoEntity, 1234L, 42, "Fix user query logic", "developer-1",
                "main", "base-sha-123", "feature", "head-sha-456", "open",
                "https://github.com/org/sample-repo/pull/42");
        prEntity.setId(UUID.randomUUID());

        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity("del-1", "pull_request", "opened",
                "org/sample-repo", "PROCESSED");

        jobEntity = new ReviewJobEntity(repoEntity, prEntity, 42, "head-sha-456", "base-sha-123",
                "pull_request.opened", delivery);
        jobEntity.setId(jobId);
        jobEntity.setStatus(JobStatus.COMPLETED);
        jobEntity.setCompletedAt(Instant.now());

        bugExecution = new AgentExecutionEntity();
        bugExecution.setId(UUID.randomUUID());
        bugExecution.setJob(jobEntity);
        bugExecution.setAgentId("bug-detection-agent");
        bugExecution.setAgentType(AgentType.BUG);
        bugExecution.setStatus(AgentExecutionStatus.SUCCESS);
        bugExecution.setStartedAt(Instant.now());
        bugExecution.setCompletedAt(Instant.now());
        bugExecution.setDurationMs(1200L);
        bugExecution.setFindingsCount(1);

        secExecution = new AgentExecutionEntity();
        secExecution.setId(UUID.randomUUID());
        secExecution.setJob(jobEntity);
        secExecution.setAgentId("security-review-agent");
        secExecution.setAgentType(AgentType.SECURITY);
        secExecution.setStatus(AgentExecutionStatus.SUCCESS);
        secExecution.setStartedAt(Instant.now());
        secExecution.setCompletedAt(Instant.now());
        secExecution.setDurationMs(1500L);
        secExecution.setFindingsCount(0);

        findingEntity = new ReviewFindingEntity();
        findingEntity.setId(UUID.randomUUID());
        findingEntity.setJob(jobEntity);
        findingEntity.setExecution(bugExecution);
        findingEntity.setAgentType(AgentType.BUG);
        findingEntity.setTitle("Off-by-one array index boundary");
        findingEntity.setDescription("Loop index exceeds bounds");
        findingEntity.setSeverity(FindingSeverity.CRITICAL);
        findingEntity.setConfidence(BigDecimal.valueOf(0.95));
        findingEntity.setFilePath("src/main/Calculator.java");
        findingEntity.setStartLine(10);
        findingEntity.setEndLine(12);
        findingEntity.setEvidenceSnippet("for (int i = 0; i <= len; i++)");
        findingEntity.setReasoningSummary("Out of bounds index access");
        findingEntity.setSuggestedRemediation("Use < instead of <=");
        findingEntity.setVerificationStatus(VerificationStatus.UNVERIFIED);
        findingEntity.setCreatedAt(Instant.now());

        when(reviewJobRepository.findById(jobId)).thenReturn(Optional.of(jobEntity));
    }

    private MockHttpSession authedSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("SPRING_SECURITY_CONTEXT",
                org.springframework.security.core.context.SecurityContextHolder.createEmptyContext());
        return session;
    }

    @Test
    void getJobReturnsNotFoundForUnknownId() throws Exception {
        UUID unknownId = UUID.randomUUID();
        when(reviewJobRepository.findById(unknownId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/jobs/" + unknownId)
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void getJobReturnsExistingJob() throws Exception {
        ReviewJobDto dto = new ReviewJobDto(
                jobId, "org/sample-repo", 42, "head-sha-456", "base-sha-123",
                "pull_request.opened", "COMPLETED", 1, null, 1024, false,
                Instant.now(), Instant.now());
        when(reviewJobService.getJobById(jobId)).thenReturn(Optional.of(dto));

        mockMvc.perform(get("/api/v1/jobs/" + jobId)
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(jobId.toString()))
                .andExpect(jsonPath("$.repositoryFullName").value("org/sample-repo"))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void getReviewResultReturnsCompleteConsolidatedResult() throws Exception {
        when(executionRepository.findByJobId(jobId)).thenReturn(List.of(bugExecution, secExecution));
        when(findingRepository.findByJobId(jobId)).thenReturn(List.of(findingEntity));

        PullRequestContextEntity contextEntity = new PullRequestContextEntity(
                jobEntity, repoEntity, prEntity, 42, "base-sha-123", "head-sha-456");
        contextEntity.setTotalFilesChanged(2);
        contextEntity.setRetrievedFilesCount(2);
        contextEntity.setTotalContextBytes(5000);
        when(contextEngine.getContextForJob(jobId)).thenReturn(Optional.of(contextEntity));

        RiskAssessmentEntity assessment = new RiskAssessmentEntity(
                jobEntity, repoEntity, RiskDecision.BLOCK, RiskLevel.CRITICAL, 85,
                "Verified critical defect detected", findingEntity.getId().toString(),
                "RULE_BLOCK_VERIFIED_CRITICAL", "head-sha-456", "1.0.0", true, Instant.now());
        assessment.setId(UUID.randomUUID());
        when(riskAssessmentService.getCurrentAssessment(jobId)).thenReturn(Optional.of(assessment));

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/review")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(jobId.toString()))
                .andExpect(jsonPath("$.repositoryFullName").value("org/sample-repo"))
                .andExpect(jsonPath("$.prNumber").value(42))
                .andExpect(jsonPath("$.prTitle").value("Fix user query logic"))
                .andExpect(jsonPath("$.prAuthor").value("developer-1"))
                .andExpect(jsonPath("$.reviewStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.executions").isArray())
                .andExpect(jsonPath("$.executions.length()").value(2))
                .andExpect(jsonPath("$.findings").isArray())
                .andExpect(jsonPath("$.findings.length()").value(1))
                .andExpect(jsonPath("$.findings[0].title").value("Off-by-one array index boundary"))
                .andExpect(jsonPath("$.findings[0].severity").value("CRITICAL"))
                .andExpect(jsonPath("$.findings[0].verificationStatus").value("UNVERIFIED"))
                .andExpect(jsonPath("$.metrics.totalFindings").value(1))
                .andExpect(jsonPath("$.metrics.criticalCount").value(1))
                .andExpect(jsonPath("$.affectedFiles[0]").value("src/main/Calculator.java"))
                .andExpect(jsonPath("$.riskAssessment.decision").value("BLOCK"))
                .andExpect(jsonPath("$.riskAssessment.riskScore").value(85));
    }

    @Test
    void getReviewResultIdentifiesPartiallyFailedReview() throws Exception {
        secExecution.setStatus(AgentExecutionStatus.FAILED);
        secExecution.setErrorMessage("Inference timeout after 30s");

        when(executionRepository.findByJobId(jobId)).thenReturn(List.of(bugExecution, secExecution));
        when(findingRepository.findByJobId(jobId)).thenReturn(List.of(findingEntity));
        when(contextEngine.getContextForJob(jobId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/review")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewStatus").value("PARTIALLY_FAILED"))
                .andExpect(jsonPath("$.executions[1].status").value("FAILED"))
                .andExpect(jsonPath("$.executions[1].errorMessage")
                        .value("Inference timeout after 30s"))
                .andExpect(jsonPath("$.findings.length()").value(1));
    }
    @Test
    void getJobFindingsFiltersBySeverityAndAgent() throws Exception {
        when(findingRepository.findByJobIdAndSeverity(jobId, FindingSeverity.CRITICAL))
                .thenReturn(List.of(findingEntity));
        when(findingRepository.findByJobIdAndSeverity(jobId, FindingSeverity.LOW))
                .thenReturn(List.of());

        // The controller falls back to existsById when the filtered result is empty;
        // without this stub, the LOW case would return 404 instead of 200 with an empty list.
        when(reviewJobRepository.existsById(jobId)).thenReturn(true);

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/findings").param("severity", "CRITICAL")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].severity").value("CRITICAL"));

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/findings").param("severity", "LOW")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
    

    @Test
    void getJobFindingsRejectsInvalidSeverity() throws Exception {
        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/findings").param("severity", "NON_EXISTENT")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getJobFindingsReturnsNotFoundWhenJobDoesNotExist() throws Exception {
        UUID missingId = UUID.randomUUID();
        when(reviewJobRepository.findById(missingId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/jobs/" + missingId + "/findings")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void getJobExecutionsReturnsNotFoundWhenJobDoesNotExist() throws Exception {
        UUID missingId = UUID.randomUUID();
        when(reviewJobRepository.findById(missingId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/jobs/" + missingId + "/executions")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void getJobVerificationsReturnsVerificationsForJob() throws Exception {
        FindingVerificationEntity verEntity = new FindingVerificationEntity(
                findingEntity, jobEntity, VerificationStatus.VERIFIED,
                VerificationMethod.DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION,
                "Deterministic pattern confirmed defect", "file.js:10",
                "head-sha-456", "1.0.0", true, false, Instant.now());
        verEntity.setId(UUID.randomUUID());
        when(verificationPersistenceService.getJobVerifications(jobId)).thenReturn(List.of(verEntity));

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/verifications")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("VERIFIED"))
                .andExpect(jsonPath("$[0].verificationMethod")
                        .value("DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION"))
                .andExpect(jsonPath("$[0].evidenceReferences[0]").value("file.js:10"));
    }

    @Test
    void getJobVerificationsReturnsNotFoundWhenJobDoesNotExist() throws Exception {
        UUID missingId = UUID.randomUUID();
        when(reviewJobRepository.findById(missingId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/jobs/" + missingId + "/verifications")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void getFindingVerificationReturnsVerificationForAuthorizedFinding() throws Exception {
        UUID findingId = findingEntity.getId();
        when(findingRepository.findById(findingId)).thenReturn(Optional.of(findingEntity));

        FindingVerificationEntity verEntity = new FindingVerificationEntity(
                findingEntity, jobEntity, VerificationStatus.VERIFIED,
                VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION,
                "Confirmed loop boundary error", "src/main/Calculator.java:10",
                "head-sha-456", "1.0.0", true, false, Instant.now());
        verEntity.setId(UUID.randomUUID());
        when(verificationPersistenceService.getFindingVerification(findingId))
                .thenReturn(Optional.of(verEntity));

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/findings/" + findingId + "/verification")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.findingId").value(findingId.toString()))
                .andExpect(jsonPath("$.status").value("VERIFIED"))
                .andExpect(jsonPath("$.verificationMethod")
                        .value("DETERMINISTIC_SYNTACTIC_CONFIRMATION"));
    }

    @Test
    void getFindingVerificationReturnsNotFoundWhenFindingBelongsToDifferentJob() throws Exception {
        UUID otherJobId = UUID.randomUUID();
        ReviewJobEntity otherJob = new ReviewJobEntity();
        otherJob.setId(otherJobId);

        ReviewFindingEntity otherFinding = new ReviewFindingEntity();
        otherFinding.setId(UUID.randomUUID());
        otherFinding.setJob(otherJob);

        when(findingRepository.findById(otherFinding.getId())).thenReturn(Optional.of(otherFinding));

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/findings/" + otherFinding.getId() + "/verification")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void getFindingAuditLogReturnsAuditTrail() throws Exception {
        UUID findingId = findingEntity.getId();
        when(findingRepository.findById(findingId)).thenReturn(Optional.of(findingEntity));

        VerificationAuditLogEntity audit = new VerificationAuditLogEntity(
                findingEntity, jobEntity, VerificationStatus.UNVERIFIED,
                VerificationStatus.VERIFIED, VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION,
                "Defect confirmed", "head-sha-456", "1.0.0", "STATUS_TRANSITION");
        audit.setId(UUID.randomUUID());
        when(verificationPersistenceService.getFindingAuditLog(findingId)).thenReturn(List.of(audit));

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/findings/" + findingId + "/audit-log")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].action").value("STATUS_TRANSITION"))
                .andExpect(jsonPath("$[0].previousStatus").value("UNVERIFIED"))
                .andExpect(jsonPath("$[0].newStatus").value("VERIFIED"));
    }

    @Test
    void verifyJobFindingsTriggersVerification() throws Exception {
        FindingVerificationEntity verEntity = new FindingVerificationEntity(
                findingEntity, jobEntity, VerificationStatus.VERIFIED,
                VerificationMethod.STRUCTURAL_EVIDENCE_UNCONFIRMED_DEFECT,
                "Source location valid", "",
                "head-sha-456", "1.0.0", false, false, Instant.now());
        verEntity.setId(UUID.randomUUID());
        when(verificationPersistenceService.getJobVerifications(jobId)).thenReturn(List.of(verEntity));

        mockMvc.perform(post("/api/v1/jobs/" + jobId + "/verify")
                        .session(authedSession())
                        .with(authentication(authToken))
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("VERIFIED"));
    }

    @Test
    void getJobRiskAssessmentReturnsCurrentAssessment() throws Exception {
        RiskAssessmentEntity assessment = new RiskAssessmentEntity(
                jobEntity, repoEntity, RiskDecision.BLOCK, RiskLevel.CRITICAL, 85,
                "Verified critical defect detected", findingEntity.getId().toString(),
                "RULE_BLOCK_VERIFIED_CRITICAL", "head-sha-456", "1.0.0", true, Instant.now());
        assessment.setId(UUID.randomUUID());
        when(riskAssessmentService.getCurrentAssessment(jobId)).thenReturn(Optional.of(assessment));

        mockMvc.perform(get("/api/v1/jobs/" + jobId + "/risk")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(jobId.toString()))
                .andExpect(jsonPath("$.decision").value("BLOCK"))
                .andExpect(jsonPath("$.riskLevel").value("CRITICAL"))
                .andExpect(jsonPath("$.riskScore").value(85))
                .andExpect(jsonPath("$.decisionReasons[0]").value("Verified critical defect detected"))
                .andExpect(jsonPath("$.appliedRuleIdentifiers[0]").value("RULE_BLOCK_VERIFIED_CRITICAL"));
    }

    @Test
    void getJobRiskAssessmentReturnsNotFoundWhenJobDoesNotExist() throws Exception {
        UUID missingId = UUID.randomUUID();
        when(reviewJobRepository.findById(missingId)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/jobs/" + missingId + "/risk")
                        .session(authedSession())
                        .with(authentication(authToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void evaluateJobRiskTriggersAssessmentAndReturnsResult() throws Exception {
        RiskAssessmentEntity assessment = new RiskAssessmentEntity(
                jobEntity, repoEntity, RiskDecision.MERGE, RiskLevel.LOW, 0,
                "Clean review", "", "RULE_MERGE_CLEAN_VERIFIED", "head-sha-456", "1.0.0", true,
                Instant.now());
        assessment.setId(UUID.randomUUID());
        when(riskAssessmentService.evaluateAndPersist(jobId)).thenReturn(assessment);

        mockMvc.perform(post("/api/v1/jobs/" + jobId + "/risk/evaluate")
                        .session(authedSession())
                        .with(authentication(authToken))
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("MERGE"))
                .andExpect(jsonPath("$.riskLevel").value("LOW"))
                .andExpect(jsonPath("$.riskScore").value(0));
    }
}