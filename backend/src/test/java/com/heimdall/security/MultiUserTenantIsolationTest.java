package com.heimdall.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.heimdall.api.dto.AuthDtos;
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
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockHttpSession;
import jakarta.servlet.http.Cookie;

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

        // 1. Create User A
        userA = new UserEntity(
                "user.a@corp.com",
                passwordEncoder.encode("SecretPassword123!"),
                "User A",
                "USER"
        );
        userA = userRepository.saveAndFlush(userA);

        // 2. Create User B
        userB = new UserEntity(
                "user.b@corp.com",
                passwordEncoder.encode("SecretPassword123!"),
                "User B",
                "USER"
        );
        userB = userRepository.saveAndFlush(userB);

        // 3. User A installation (id 101) & User B installation (id 202)
        UserGitHubInstallationEntity installA = new UserGitHubInstallationEntity(
                userA, 101L, "org-a", "Organization"
        );
        installationRepository.saveAndFlush(installA);

        UserGitHubInstallationEntity installB = new UserGitHubInstallationEntity(
                userB, 202L, "org-b", "Organization"
        );
        installationRepository.saveAndFlush(installB);

        // 4. Repositories
        repoA = new RepositoryEntity(1001L, "org-a", "service-a", "org-a/service-a", 101L, "main");
        repoA = repositoryRepository.saveAndFlush(repoA);

        repoB = new RepositoryEntity(2002L, "org-b", "service-b", "org-b/service-b", 202L, "main");
        repoB = repositoryRepository.saveAndFlush(repoB);

        // 5. Pull requests, Deliveries & Jobs
        WebhookDeliveryEntity deliveryA = new WebhookDeliveryEntity("del-a", "pull_request", "opened", repoA.getFullName(), "PROCESSED");
        deliveryA = deliveryRepository.saveAndFlush(deliveryA);

        PullRequestEntity prA = new PullRequestEntity(
                repoA, 10101L, 1, "Feature A", "author-a", "main", "sha-a1", "feat-a", "sha-a2", "open", "http://github/pr/1"
        );
        prA = pullRequestRepository.saveAndFlush(prA);

        jobA = new ReviewJobEntity(repoA, prA, 1, "sha-a2", "sha-a1", "pull_request.opened", deliveryA);
        jobA = reviewJobRepository.saveAndFlush(jobA);

        WebhookDeliveryEntity deliveryB = new WebhookDeliveryEntity("del-b", "pull_request", "opened", repoB.getFullName(), "PROCESSED");
        deliveryB = deliveryRepository.saveAndFlush(deliveryB);

        PullRequestEntity prB = new PullRequestEntity(
                repoB, 20202L, 2, "Feature B", "author-b", "main", "sha-b1", "feat-b", "sha-b2", "open", "http://github/pr/2"
        );
        prB = pullRequestRepository.saveAndFlush(prB);

        jobB = new ReviewJobEntity(repoB, prB, 2, "sha-b2", "sha-b1", "pull_request.opened", deliveryB);
        jobB = reviewJobRepository.saveAndFlush(jobB);

        // 6. Mock GitHub App Installations
        ObjectNode instNodeA = objectMapper.createObjectNode();
        instNodeA.put("id", 101L);
        instNodeA.putObject("account").put("login", "org-a").put("type", "Organization");

        ObjectNode instNodeB = objectMapper.createObjectNode();
        instNodeB.put("id", 202L);
        instNodeB.putObject("account").put("login", "org-b").put("type", "Organization");

        when(gitHubApiClient.listAppInstallations()).thenReturn(List.of(instNodeA, instNodeB));
    }

    @Test
    void userCanOnlySeeOwnInstallations() throws Exception {
        // User A list installations: only 101
        mockMvc.perform(get("/api/v1/github/installations")
                        .session(authenticate(userA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(101))
                .andExpect(jsonPath("$[0].accountLogin").value("org-a"));

        // User B list installations: only 202
        mockMvc.perform(get("/api/v1/github/installations")
                        .session(authenticate(userB)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(202))
                .andExpect(jsonPath("$[0].accountLogin").value("org-b"));
    }

    @Test
    void userCannotAccessRepositoriesOfAnotherInstallation() throws Exception {
        // User A tries to list repos for User B's installation 202 -> 404 Not Found
        mockMvc.perform(get("/api/v1/github/installations/202/repositories")
                        .session(authenticate(userA)))
                .andExpect(status().isNotFound());
    }

    @Test
    void userCannotAccessPullRequestsOfAnotherUsersRepository() throws Exception {
        // User A tries to list PRs for org-b/service-b -> 404 Not Found
        mockMvc.perform(get("/api/v1/github/repositories/org-b/service-b/pull-requests?installationId=202")
                        .session(authenticate(userA)))
                .andExpect(status().isNotFound());
    }

    @Test
    void userCannotTriggerReviewOnUnauthorizedRepository() throws Exception {
        var triggerRequest = new com.heimdall.api.dto.TriggerReviewRequest(
                202L,
                "org-b",
                "service-b",
                2,
                List.of("src/Main.java")
        );

        mockMvc.perform(post("/api/v1/jobs/trigger")
                        .session(authenticate(userA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(triggerRequest)))
                .andExpect(status().isNotFound());
    }

    @Test
    void userCannotAccessReviewDetailsOfAnotherUsersJob() throws Exception {
        // User A tries to access User B's job review -> 404 Not Found
        mockMvc.perform(get("/api/v1/jobs/" + jobB.getId() + "/review")
                        .session(authenticate(userA)))
                .andExpect(status().isNotFound());

        // User A tries to access User B's job context -> 404 Not Found
        mockMvc.perform(get("/api/v1/jobs/" + jobB.getId() + "/context")
                        .session(authenticate(userA)))
                .andExpect(status().isNotFound());

        // User A tries to access User B's job findings -> 404 Not Found
        mockMvc.perform(get("/api/v1/jobs/" + jobB.getId() + "/findings")
                        .session(authenticate(userA)))
                .andExpect(status().isNotFound());

        // User A tries to access User B's job risk -> 404 Not Found
        mockMvc.perform(get("/api/v1/jobs/" + jobB.getId() + "/risk")
                        .session(authenticate(userA)))
                .andExpect(status().isNotFound());
    }

    @Test
    void userCanAccessOwnJob() throws Exception {
        // User A can access own job review
        mockMvc.perform(get("/api/v1/jobs/" + jobA.getId() + "/review")
                        .session(authenticate(userA)))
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

    private MockHttpSession authenticate(UserEntity user) throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/v1/auth/csrf")).andReturn();
        Cookie csrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        String csrf = csrfResult.getResponse().getContentAsString();
        AuthDtos.LoginRequest request = new AuthDtos.LoginRequest(user.getEmail(), "SecretPassword123!");
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", csrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) login.getRequest().getSession(false);
    }
}
