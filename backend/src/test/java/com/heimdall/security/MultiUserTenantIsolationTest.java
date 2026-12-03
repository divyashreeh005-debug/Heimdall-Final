package com.heimdall.security;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.heimdall.api.dto.TriggerReviewRequest;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.UserEntity;
import com.heimdall.persistence.entity.UserGitHubInstallationEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.persistence.repository.PullRequestRepository;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.UserGitHubInstallationRepository;
import com.heimdall.persistence.repository.UserRepository;
import com.heimdall.service.github.GitHubApiClient;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
                "heimdall.security.dev-mode-allowed=false",
                "heimdall.security.api-secret-key=prod-master-key-xyz",
                "heimdall.github.app-id=12345",
                "heimdall.github.private-key=dummy-key"
})
class MultiUserTenantIsolationTest {

        @Autowired
        private MockMvc mockMvc;
        @Autowired
        private ObjectMapper objectMapper;
        @Autowired
        private UserRepository userRepository;
        @Autowired
        private UserGitHubInstallationRepository installationRepository;
        @Autowired
        private RepositoryRepository repositoryRepository;
        @Autowired
        private PullRequestRepository pullRequestRepository;
        @Autowired
        private ReviewJobRepository reviewJobRepository;
        @Autowired
        private com.heimdall.persistence.repository.WebhookDeliveryRepository deliveryRepository;
        @Autowired
        private PasswordEncoder passwordEncoder;

        @MockitoBean
        private GitHubApiClient gitHubApiClient;

        private UserEntity userA;
        private UserEntity userB;
        private RepositoryEntity repoA;
        private RepositoryEntity repoB;
        private ReviewJobEntity jobA;
        private ReviewJobEntity jobB;

        @BeforeEach
        void setUp() {
                reviewJobRepository.deleteAll();
                pullRequestRepository.deleteAll();
                deliveryRepository.deleteAll();
                repositoryRepository.deleteAll();
                installationRepository.deleteAll();
                userRepository.deleteAll();

                userA = userRepository.saveAndFlush(new UserEntity(
                                "user.a@corp.com", passwordEncoder.encode("SecretPassword123!"), "User A", "USER"));
                userB = userRepository.saveAndFlush(new UserEntity(
                                "user.b@corp.com", passwordEncoder.encode("SecretPassword123!"), "User B", "USER"));

                installationRepository.saveAndFlush(new UserGitHubInstallationEntity(
                                userA, 101L, "org-a", "Organization"));
                installationRepository.saveAndFlush(new UserGitHubInstallationEntity(
                                userB, 202L, "org-b", "Organization"));

                repoA = repositoryRepository.saveAndFlush(
                                new RepositoryEntity(1001L, "org-a", "service-a", "org-a/service-a", 101L, "main"));
                repoB = repositoryRepository.saveAndFlush(
                                new RepositoryEntity(2002L, "org-b", "service-b", "org-b/service-b", 202L, "main"));

                WebhookDeliveryEntity deliveryA = deliveryRepository.saveAndFlush(
                                new WebhookDeliveryEntity("del-a", "pull_request", "opened", repoA.getFullName(),
                                                "PROCESSED"));
                WebhookDeliveryEntity deliveryB = deliveryRepository.saveAndFlush(
                                new WebhookDeliveryEntity("del-b", "pull_request", "opened", repoB.getFullName(),
                                                "PROCESSED"));

                PullRequestEntity prA = pullRequestRepository.saveAndFlush(new PullRequestEntity(
                                repoA, 10101L, 1, "Feature A", "author-a", "main", "sha-a1", "feat-a", "sha-a2", "open",
                                "http://github/pr/1"));
                PullRequestEntity prB = pullRequestRepository.saveAndFlush(new PullRequestEntity(
                                repoB, 20202L, 2, "Feature B", "author-b", "main", "sha-b1", "feat-b", "sha-b2", "open",
                                "http://github/pr/2"));

                jobA = reviewJobRepository.saveAndFlush(
                                new ReviewJobEntity(repoA, prA, 1, "sha-a2", "sha-a1", "pull_request.opened",
                                                deliveryA));
                jobB = reviewJobRepository.saveAndFlush(
                                new ReviewJobEntity(repoB, prB, 2, "sha-b2", "sha-b1", "pull_request.opened",
                                                deliveryB));

                ObjectNode instNodeA = objectMapper.createObjectNode();
                instNodeA.put("id", 101L);
                instNodeA.putObject("account").put("login", "org-a").put("type", "Organization");

                ObjectNode instNodeB = objectMapper.createObjectNode();
                instNodeB.put("id", 202L);
                instNodeB.putObject("account").put("login", "org-b").put("type", "Organization");

                when(gitHubApiClient.listAppInstallations()).thenReturn(List.of(instNodeA, instNodeB));
        }

        /**
         * Builds a UsernamePasswordAuthenticationToken carrying the same principal
         * shape AuthController would put in the security context after a real login.
         * Using this post-processor bypasses the login endpoint so the test can focus
         * purely on tenant isolation, without depending on MockMvc's session-replay
         * behavior (which cannot persist the Set-Cookie from /login across requests).
         */
        private UsernamePasswordAuthenticationToken authFor(UserEntity user) {
                HeimdallUserPrincipal principal = new HeimdallUserPrincipal(
                                user.getId(),
                                user.getEmail(),
                                java.util.Set.of(),
                                false);
                return new UsernamePasswordAuthenticationToken(
                                principal,
                                "n/a",
                                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        }

        @Test
        void userCanOnlySeeOwnInstallations() throws Exception {
                mockMvc.perform(get("/api/v1/github/installations")
                                .with(authentication(authFor(userA))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(1))
                                .andExpect(jsonPath("$[0].id").value(101))
                                .andExpect(jsonPath("$[0].accountLogin").value("org-a"));

                mockMvc.perform(get("/api/v1/github/installations")
                                .with(authentication(authFor(userB))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.length()").value(1))
                                .andExpect(jsonPath("$[0].id").value(202))
                                .andExpect(jsonPath("$[0].accountLogin").value("org-b"));
        }

        @Test
        void userCannotAccessRepositoriesOfAnotherInstallation() throws Exception {
                mockMvc.perform(get("/api/v1/github/installations/202/repositories")
                                .with(authentication(authFor(userA))))
                                .andExpect(status().isNotFound());
        }

        @Test
        void userCannotAccessPullRequestsOfAnotherUsersRepository() throws Exception {
                mockMvc.perform(get("/api/v1/github/repositories/org-b/service-b/pull-requests?installationId=202")
                                .with(authentication(authFor(userA))))
                                .andExpect(status().isNotFound());
        }

        @Test
        void userCannotTriggerReviewOnUnauthorizedRepository() throws Exception {
                var triggerRequest = new TriggerReviewRequest(
                                202L, // installationId belonging to user B
                                "org-b", // owner belonging to user B
                                "service-b", // repo belonging to user B
                                2, // prNumber
                                List.of("file.java"), // selectedFiles
                                List.of("BUG") // selectedAgents (can be any list)
                );

                mockMvc.perform(post("/api/v1/jobs/trigger")
                                .with(authentication(authFor(userA)))
                                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                                                .csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(triggerRequest)))
                                .andExpect(status().isNotFound());
        }

        @Test
        void userCannotAccessReviewDetailsOfAnotherUsersJob() throws Exception {
                mockMvc.perform(get("/api/v1/jobs/" + jobB.getId() + "/review")
                                .with(authentication(authFor(userA))))
                                .andExpect(status().isNotFound());
                mockMvc.perform(get("/api/v1/jobs/" + jobB.getId() + "/context")
                                .with(authentication(authFor(userA))))
                                .andExpect(status().isNotFound());
                mockMvc.perform(get("/api/v1/jobs/" + jobB.getId() + "/findings")
                                .with(authentication(authFor(userA))))
                                .andExpect(status().isNotFound());
                mockMvc.perform(get("/api/v1/jobs/" + jobB.getId() + "/risk")
                                .with(authentication(authFor(userA))))
                                .andExpect(status().isNotFound());
        }

        @Test
        void userCanAccessOwnJob() throws Exception {
                mockMvc.perform(get("/api/v1/jobs/" + jobA.getId() + "/review")
                                .with(authentication(authFor(userA))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.jobId").value(jobA.getId().toString()))
                                .andExpect(jsonPath("$.repositoryFullName").value("org-a/service-a"));
        }

        @Test
        void unauthenticatedAccessIsBlocked() throws Exception {
                mockMvc.perform(get("/api/v1/github/installations"))
                                .andExpect(status().isUnauthorized());
                mockMvc.perform(get("/api/v1/jobs/" + jobA.getId() + "/review"))
                                .andExpect(status().isUnauthorized());
        }
}