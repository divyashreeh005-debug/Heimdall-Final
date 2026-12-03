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

        @Test
        @DisplayName("Forces GitHub account picker using prompt=select_account")
        void buildsConnectUrlWithSelectAccountPrompt() {
            HeimdallUserPrincipal principal = mockPrincipal();
            mockGitHubProps("heimdall-app", "client-123", "secret-456", "http://localhost:8080/api/v1/auth/github/callback");

            var response = service.getConnectGitHubUrl(principal);
            assertNotNull(response.installUrl());
            assertTrue(response.installUrl().startsWith("https://github.com/login/oauth/authorize?client_id=client-123"));
            assertTrue(response.installUrl().endsWith("&prompt=select_account"));
            assertFalse(response.installUrl().contains("&login"));
            assertFalse(response.installUrl().contains("prompt=consent"));
        }

        @Test
        @DisplayName("Blocks linking another user's active personal GitHub installation")
        void rejectsClaimingAnotherUsersPersonalInstallation() {
            java.util.UUID actingUserId = java.util.UUID.randomUUID();
            HeimdallUserPrincipal principal = mock(HeimdallUserPrincipal.class);
            when(principal.getUserId()).thenReturn(actingUserId);

            com.heimdall.persistence.entity.UserEntity otherOwner = new com.heimdall.persistence.entity.UserEntity(
                    "other@example.com", "hash", "Other User", "USER");
            otherOwner.setId(java.util.UUID.randomUUID());

            com.heimdall.persistence.entity.UserGitHubInstallationEntity existingLink =
                    new com.heimdall.persistence.entity.UserGitHubInstallationEntity(otherOwner, 999L, "1dt25mc016-alt", "User");
            existingLink.setStatus("ACTIVE");

            when(stateService.consume(anyString())).thenReturn(java.util.Optional.of(actingUserId));
            when(gitHubApiClient.exchangeUserAuthorizationCode("code-1")).thenReturn("tok-1");
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            var userInstall = mapper.createObjectNode().put("id", 999L);
            var appInstall = mapper.createObjectNode().put("id", 999L);
            appInstall.putObject("account").put("login", "1dt25mc016-alt").put("type", "User");
            when(gitHubApiClient.listUserInstallations("tok-1")).thenReturn(java.util.List.of(userInstall));
            when(gitHubApiClient.listAppInstallations()).thenReturn(java.util.List.of(appInstall));
            when(userRepository.findById(actingUserId)).thenReturn(java.util.Optional.of(
                    new com.heimdall.persistence.entity.UserEntity("new@example.com", "hash", "New User", "USER")));
            when(installationRepository.findByInstallationId(999L)).thenReturn(java.util.List.of(existingLink));

            ResponseStatusException ex = assertThrows(ResponseStatusException.class, () ->
                    service.associateInstallation(principal,
                            new com.heimdall.api.dto.AuthDtos.InstallationCallbackRequest(999L, "state-1", "code-1")));
            assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        }
    }
}
