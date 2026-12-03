package com.heimdall.service.auth;

import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.UserGitHubInstallationRepository;
import com.heimdall.persistence.repository.UserRepository;
import com.heimdall.service.github.GitHubApiClient;
import com.heimdall.security.HeimdallUserPrincipal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserInstallationServiceTest {

    @Mock
    private UserGitHubInstallationRepository installationRepository;
    @Mock
    private GitHubInstallStateService stateService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RepositoryRepository repositoryRepository;
    @Mock
    private GitHubApiClient gitHubApiClient;
    @Mock
    private HeimdallProperties properties;

    @InjectMocks
    private UserInstallationService service;

    private HeimdallUserPrincipal mockPrincipal() {
        HeimdallUserPrincipal principal = mock(HeimdallUserPrincipal.class);
        when(principal.getUserId()).thenReturn(java.util.UUID.randomUUID());
        return principal;
    }

    private HeimdallProperties.GitHub mockGitHubProps(String appSlug, String clientId, String clientSecret, String callbackUrl) {
        HeimdallProperties.GitHub gh = new HeimdallProperties.GitHub();
        gh.setAppSlug(appSlug);
        gh.setClientId(clientId);
        gh.setClientSecret(clientSecret);
        gh.setSetupCallbackUrl(callbackUrl);
        when(properties.getGithub()).thenReturn(gh);
        return gh;
    }

    @Nested
    @DisplayName("Configuration validation for GitHub OAuth URL generation")
    class ConfigValidation {
        @Test
        @DisplayName("Throws SERVICE_UNAVAILABLE when appSlug is missing")
        void missingAppSlug() {
            mockGitHubProps(null, "id", "secret", "http://localhost/callback");
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.getConnectGitHubUrl(mockPrincipal()));
            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
            assertTrue(ex.getReason().contains("App slug"));
        }

        @Test
        @DisplayName("Throws SERVICE_UNAVAILABLE when clientId is missing")
        void missingClientId() {
            mockGitHubProps("slug", null, "secret", "http://localhost/callback");
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.getConnectGitHubUrl(mockPrincipal()));
            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
            assertTrue(ex.getReason().contains("client ID"));
        }

        @Test
        @DisplayName("Throws SERVICE_UNAVAILABLE when clientSecret is missing")
        void missingClientSecret() {
            mockGitHubProps("slug", "id", null, "http://localhost/callback");
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.getConnectGitHubUrl(mockPrincipal()));
            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
            assertTrue(ex.getReason().contains("client secret"));
        }

        @Test
        @DisplayName("Throws SERVICE_UNAVAILABLE when callback URL is missing")
        void missingCallbackUrl() {
            mockGitHubProps("slug", "id", "secret", null);
            ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                    () -> service.getConnectGitHubUrl(mockPrincipal()));
            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
            assertTrue(ex.getReason().contains("callback URL"));
        }
    }
}
