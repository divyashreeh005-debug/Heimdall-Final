package com.heimdall.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.repository.UserGitHubInstallationRepository;
import com.heimdall.security.AuthorizationService;
import com.heimdall.service.context.GitHubPullRequestFile;
import com.heimdall.service.github.GitHubApiClient;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class GitHubBrowsingControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private GitHubApiClient apiClient;
    private HeimdallProperties properties;
    private AuthorizationService authorizationService;
    private UserGitHubInstallationRepository userInstallationRepository;
    private GitHubBrowsingController controller;

    @BeforeEach
    void setUp() {
        apiClient = mock(GitHubApiClient.class);
        properties = new HeimdallProperties();
        properties.getGithub().setAppId("123");
        properties.getGithub().setPrivateKey("configured-key");
        authorizationService = mock(AuthorizationService.class);
        userInstallationRepository = mock(UserGitHubInstallationRepository.class);
        when(authorizationService.isDevMode()).thenReturn(true);
        controller = new GitHubBrowsingController(
                apiClient, properties, authorizationService, userInstallationRepository);
    }

    @Test
    void mapsInstallationsReturnedByConfiguredApp() throws Exception {
        JsonNode installation = objectMapper.readTree("""
                {"id": 77, "account": {"login": "acme", "type": "Organization"},
                 "target_type": "Organization", "repository_selection": "selected"}
                """);
        when(apiClient.listAppInstallations()).thenReturn(List.of(installation));

        var result = controller.listInstallations();

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().id()).isEqualTo(77);
        assertThat(result.getFirst().accountLogin()).isEqualTo("acme");
        assertThat(result.getFirst().accountType()).isEqualTo("Organization");
    }

        @Test
    void refusesInstallationNotOwnedByConfiguredApp() {
        when(apiClient.listAppInstallations()).thenReturn(List.of());

        // The controller deliberately returns a generic message so that callers
        // cannot probe for existence of installations on other apps.
        assertThatThrownBy(() -> controller.listInstallationRepositories(999))
                .isInstanceOf(ResponseStatusException.class)
                .matches(ex -> ((ResponseStatusException) ex).getStatusCode().value() == 404);
    }

    @Test
    void returnsRepositoriesAfterInstallationOwnershipCheck() throws Exception {
        JsonNode installation = objectMapper.readTree("""
                {"id": 77, "account": {"login": "acme"}}
                """);
        JsonNode repo = objectMapper.readTree("""
                {"id": 100, "name": "service", "full_name": "acme/service",
                 "owner": {"login": "acme"}, "default_branch": "main",
                 "private": true, "fork": false}
                """);
        when(apiClient.listAppInstallations()).thenReturn(List.of(installation));
        when(apiClient.listInstallationRepositories(77)).thenReturn(List.of(repo));

        var repos = controller.listInstallationRepositories(77);

        assertThat(repos).hasSize(1);
        assertThat(repos.getFirst().fullName()).isEqualTo("acme/service");
    }

    @Test
    void mapsPullRequestChangedFiles() throws Exception {
        JsonNode installation = objectMapper.readTree("""
                {"id": 77, "account": {"login": "acme"}}
                """);
        when(apiClient.listAppInstallations()).thenReturn(List.of(installation));
        when(apiClient.getPullRequestFiles("acme", "service", 12, 77)).thenReturn(List.of(
                new GitHubPullRequestFile("abc", "src/App.java", null, "modified", 3, 1, 4, "@@ -1 +1 @@", null, null)
        ));

        var files = controller.listPullRequestFiles("acme", "service", 12, 77);

        assertThat(files).hasSize(1);
        assertThat(files.getFirst().filename()).isEqualTo("src/App.java");
        assertThat(files.getFirst().status()).isEqualTo("modified");
    }

    @Test
    void reportsServiceUnavailableWhenGitHubAppIsNotConfigured() {
        properties.getGithub().setAppId("");

        assertThatThrownBy(() -> controller.listInstallations())
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("GitHub App credentials are not configured");
    }
}
