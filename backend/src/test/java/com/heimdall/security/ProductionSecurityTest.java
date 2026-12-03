
package com.heimdall.security;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.heimdall.security.SecurityErrorHandlers;
import com.heimdall.api.ReviewJobController;
import com.heimdall.api.dto.ReviewJobDto;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.config.SecurityConfig;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.repository.AgentExecutionRepository;
import com.heimdall.persistence.repository.ReviewFindingRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.service.context.RepositoryContextEngine;
import com.heimdall.service.github.ReviewJobService;
import com.heimdall.service.risk.RiskAssessmentService;
import com.heimdall.service.verification.VerificationPersistenceService;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = ReviewJobController.class)
@Import({
                SecurityConfig.class,
                RequestIdFilter.class,
                ApiKeyAuthenticationFilter.class,
                AuthorizationService.class,
                SecurityErrorHandlers.class
})
@EnableConfigurationProperties(HeimdallProperties.class)
@TestPropertySource(properties = {
                "heimdall.security.dev-mode-allowed=false",
                "heimdall.security.api-secret-key=prod-master-key-xyz"
})
class ProductionSecurityTest {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private ReviewJobService reviewJobService;

        @MockitoBean
        private ReviewJobRepository reviewJobRepository;

        @MockitoBean
        private RepositoryContextEngine contextEngine;

        @MockitoBean
        private AgentExecutionRepository executionRepository;

        @MockitoBean
        private ReviewFindingRepository findingRepository;

        @MockitoBean
        private VerificationPersistenceService verificationPersistenceService;

        @MockitoBean
        private RiskAssessmentService riskAssessmentService;

        @MockitoBean
        private com.heimdall.service.github.ManualReviewTriggerService manualReviewTriggerService;

        @MockitoBean
        private TokenService tokenService;

        @MockitoBean
        private com.heimdall.persistence.repository.UserGitHubInstallationRepository userGitHubInstallationRepository;

        @MockitoBean
        private com.heimdall.persistence.repository.RepositoryRepository repositoryRepository;

        private UUID jobId;
        private ReviewJobEntity jobEntity;
        private ReviewJobDto jobDto;

        @BeforeEach
        void setUp() {

                jobId = UUID.randomUUID();

                RepositoryEntity repo = new RepositoryEntity(
                                100L,
                                "owner",
                                "repo",
                                "owner/repo",
                                1L,
                                "main");
                repo.setId(UUID.randomUUID());

                PullRequestEntity pr = new PullRequestEntity(
                                repo,
                                1L,
                                10,
                                "Feature PR",
                                "alice",
                                "main",
                                "base-sha-1",
                                "feature",
                                "head-sha-1",
                                "open",
                                "https://github.com/owner/repo/pull/10");
                pr.setId(UUID.randomUUID());

                jobEntity = new ReviewJobEntity(
                                repo,
                                pr,
                                10,
                                "head-sha-1",
                                "base-sha-1",
                                "pull_request.opened",
                                null);
                jobEntity.setId(jobId);

                jobDto = new ReviewJobDto(
                                jobId,
                                "owner/repo",
                                10,
                                "head-sha-1",
                                "base-sha-1",
                                "pull_request.opened",
                                "COMPLETED",
                                1,
                                null,
                                1024,
                                false,
                                Instant.now(),
                                Instant.now());

                when(reviewJobRepository.findById(jobId))
                                .thenReturn(Optional.of(jobEntity));

                when(reviewJobService.getJobById(jobId))
                                .thenReturn(Optional.of(jobDto));
        }

        @Test
        void unauthenticatedRequestInProductionReturns401Unauthorized()
                        throws Exception {

                mockMvc.perform(get("/api/v1/jobs/" + jobId))
                                .andExpect(status().isUnauthorized())
                                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
        }

        @Test
        void sharedApiKeyCannotAuthenticateEndUsers()
                        throws Exception {

                mockMvc.perform(get("/api/v1/jobs/" + jobId)
                                .header(
                                                "X-Heimdall-Api-Key",
                                                "prod-master-key-xyz"))
                                .andExpect(status().isUnauthorized());
        }

        @Test
        void fabricatedScopedUserTokenReturns401Unauthorized()
                        throws Exception {

                mockMvc.perform(get("/api/v1/jobs/" + jobId)
                                .header(
                                                "Authorization",
                                                "Bearer user:alice:repos:owner/repo,other/repo"))
                                .andExpect(status().isUnauthorized())
                                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
        }

        @Test
        void fabricatedCrossRepositoryUserTokenReturns401Unauthorized()
                        throws Exception {

                mockMvc.perform(get("/api/v1/jobs/" + jobId)
                                .header(
                                                "Authorization",
                                                "Bearer user:bob:repos:other/repo"))
                                .andExpect(status().isUnauthorized())
                                .andExpect(jsonPath("$.error").value("UNAUTHORIZED"));
        }

        @Test
        void sharedApiKeyCannotAccessJobEndpoints()
                        throws Exception {

                UUID unknownId = UUID.randomUUID();

                when(reviewJobRepository.findById(unknownId))
                                .thenReturn(Optional.empty());

                mockMvc.perform(get("/api/v1/jobs/" + unknownId)
                                .header("X-Heimdall-Api-Key", "prod-master-key-xyz"))
                                .andExpect(status().isUnauthorized());
        }
}
