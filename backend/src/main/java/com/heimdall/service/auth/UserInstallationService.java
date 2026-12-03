package com.heimdall.service.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.heimdall.api.dto.AuthDtos;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.UserEntity;
import com.heimdall.persistence.entity.UserGitHubInstallationEntity;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.UserGitHubInstallationRepository;
import com.heimdall.persistence.repository.UserRepository;
import com.heimdall.security.HeimdallUserPrincipal;
import com.heimdall.service.github.GitHubApiClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserInstallationService {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(UserInstallationService.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private final UserGitHubInstallationRepository installationRepository;
    private final GitHubInstallStateService stateService;
    private final UserRepository userRepository;
    private final RepositoryRepository repositoryRepository;
    private final GitHubApiClient gitHubApiClient;
    private final HeimdallProperties properties;

    public UserInstallationService(UserGitHubInstallationRepository installationRepository,
            GitHubInstallStateService stateService, UserRepository userRepository,
            RepositoryRepository repositoryRepository, GitHubApiClient gitHubApiClient,
            HeimdallProperties properties) {
        this.installationRepository = installationRepository;
        this.stateService = stateService;
        this.userRepository = userRepository;
        this.repositoryRepository = repositoryRepository;
        this.gitHubApiClient = gitHubApiClient;
        this.properties = properties;
    }

    @Transactional
    public long discoverInstallationId(String userToken) {
        var appId = properties.getGithub().getAppId();
        return gitHubApiClient.listUserInstallations(userToken).stream()
                .filter(node -> node.path("app_id").asText().equals(appId))
                .map(node -> node.path("id").asLong(-1))
                .filter(id -> id > 0)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED,
                        "No active installation of this GitHub App for the authenticated user"));
    }

    public String getInstallAppUrl(String state) {
        String appSlug = properties.getGithub().getAppSlug();
        if (appSlug == null || appSlug.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "GitHub App slug must be configured");
        }
        return "https://github.com/apps/" + appSlug + "/installations/new?state="
                + java.net.URLEncoder.encode(state, StandardCharsets.UTF_8);
    }

    @Transactional
    public AuthDtos.ConnectGitHubResponse getConnectGitHubUrl(HeimdallUserPrincipal principal) {
        var github = properties.getGithub();
        // Validate required GitHub configuration values individually
        if (log.isInfoEnabled()) {
            boolean clientIdPresent = github.getClientId() != null && !github.getClientId().isBlank();
            boolean clientSecretPresent = github.getClientSecret() != null && !github.getClientSecret().isBlank();
            boolean appSlugPresent = github.getAppSlug() != null && !github.getAppSlug().isBlank();
            boolean callbackPresent = github.getSetupCallbackUrl() != null && !github.getSetupCallbackUrl().isBlank();
            log.info("GitHub config presence - clientId: {}, clientSecret: {}, appSlug: {}, callbackUrl: {}",
                    clientIdPresent, clientSecretPresent, appSlugPresent, callbackPresent);
        }
        if (github.getAppSlug() == null || github.getAppSlug().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "GitHub App slug must be configured");
        }
        if (github.getClientId() == null || github.getClientId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "GitHub OAuth client ID must be configured");
        }
        if (github.getClientSecret() == null || github.getClientSecret().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "GitHub OAuth client secret must be configured");
        }
        if (github.getSetupCallbackUrl() == null || github.getSetupCallbackUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "GitHub setup callback URL must be configured");
        }

        UUID userId = requireUser(principal);
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        stateService.create(userId, sha256(state), Instant.now().plusSeconds(600));

        // GitHub OAuth uses prompt=select_account (not prompt=consent) to force the account chooser
        String installUrl = "https://github.com/login/oauth/authorize?client_id=" + github.getClientId()
                + "&state=" + java.net.URLEncoder.encode(state, StandardCharsets.UTF_8)
                + "&redirect_uri=" + java.net.URLEncoder.encode(github.getSetupCallbackUrl(), StandardCharsets.UTF_8)
                + "&prompt=select_account";

        return new AuthDtos.ConnectGitHubResponse(installUrl, state);
    }

    // Helper methods for AuthController
    public String exchangeUserAuthorizationCode(String code) {
        return gitHubApiClient.exchangeUserAuthorizationCode(code);
    }

    public long findInstallationIdForApp(String userToken) {
        return discoverInstallationId(userToken);
    }

    // Existing associateInstallation and other methods remain unchanged (truncated
    // for brevity)
    @Transactional
    public AuthDtos.UserInstallationDto associateInstallation(HeimdallUserPrincipal principal,
            AuthDtos.InstallationCallbackRequest request) {
        UUID actingUserId = requireUser(principal);
        if (request.installationId() <= 0 || request.state() == null || request.state().isBlank()
                || request.code() == null || request.code().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "GitHub callback is missing required parameters");
        }
        UUID stateUserId = stateService.consume(sha256(request.state()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Invalid, expired or already-used GitHub state"));
        if (!actingUserId.equals(stateUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "GitHub connection belongs to a different HEIMDALL session");
        }
        String userToken = gitHubApiClient.exchangeUserAuthorizationCode(request.code());
        boolean userCanAccess = gitHubApiClient.listUserInstallations(userToken).stream()
                .anyMatch(node -> node.path("id").asLong(-1) == request.installationId());
        if (!userCanAccess) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "The authorizing GitHub account cannot access this installation");
        }
        JsonNode appInstallation = gitHubApiClient.listAppInstallations().stream()
                .filter(node -> node.path("id").asLong(-1) == request.installationId())
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Installation does not belong to the configured HEIMDALL GitHub App"));
        UserEntity user = userRepository.findById(stateUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        JsonNode account = appInstallation.path("account");
        String login = account.path("login").asText("unknown");
        String accountType = account.path("type").asText("User");
        String targetType = appInstallation.path("target_type").asText("User");
        String selection = appInstallation.path("repository_selection").asText("all");
        boolean claimedByAnotherUser = installationRepository.findByInstallationId(request.installationId()).stream()
                .anyMatch(existing -> "ACTIVE".equals(existing.getStatus())
                        && existing.getUser() != null
                        && !existing.getUser().getId().equals(actingUserId));
        if ("User".equalsIgnoreCase(accountType) && claimedByAnotherUser) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This personal GitHub account is already linked to another HEIMDALL user.");
        }
        UserGitHubInstallationEntity link = installationRepository
                .findByUserIdAndInstallationId(user.getId(), request.installationId())
                .orElseGet(() -> new UserGitHubInstallationEntity(user, request.installationId(), login,
                        accountType, targetType, selection));
        link.setStatus("ACTIVE");
        link.setRevokedAt(null);
        link.setSuspendedAt(null);
        link.setAccountLogin(login);
        link.setAccountType(accountType);
        link.setTargetType(targetType);
        link.setRepositorySelection(selection);
        link = installationRepository.save(link);
        // Sync repositories (truncated for brevity)
        List<JsonNode> remoteRepositories = gitHubApiClient
                .listInstallationRepositories(request.installationId());
        java.util.Set<Long> activeIds = new java.util.HashSet<>();
        for (JsonNode node : remoteRepositories) {
            long repoId = node.path("id").asLong(-1);
            if (repoId <= 0)
                continue;
            activeIds.add(repoId);
            String owner = node.path("owner").path("login").asText();
            String name = node.path("name").asText();
            String fullName = node.path("full_name").asText();
            if (owner.isBlank() || name.isBlank() || fullName.isBlank())
                continue;
            RepositoryEntity repo = repositoryRepository.findByGithubRepoId(repoId)
                    .orElseGet(() -> new RepositoryEntity(repoId, owner, name, fullName,
                            request.installationId(),
                            node.path("default_branch").asText("main")));
            repo.setOwner(owner);
            repo.setName(name);
            repo.setFullName(fullName);
            repo.setInstallationId(request.installationId());
            repo.setDefaultBranch(node.path("default_branch").asText("main"));
            repo.setActive(true);
            repositoryRepository.save(repo);
        }
        repositoryRepository.findByInstallationId(request.installationId()).stream()
                .filter(repo -> !activeIds.contains(repo.getGithubRepoId()))
                .forEach(repo -> {
                    repo.setActive(false);
                    repositoryRepository.save(repo);
                });
        return new AuthDtos.UserInstallationDto(link.getId().toString(), link.getInstallationId(),
                link.getAccountLogin(), link.getAccountType(), link.getTargetType(),
                link.getRepositorySelection(), link.getCreatedAt().toString());
    }

    @Transactional(readOnly = true)
    public List<AuthDtos.UserInstallationDto> getUserInstallations(HeimdallUserPrincipal principal) {
        UUID userId = requireUser(principal);
        return installationRepository.findByUserIdAndStatus(userId, "ACTIVE").stream()
                .map(i -> new AuthDtos.UserInstallationDto(i.getId().toString(), i.getInstallationId(),
                        i.getAccountLogin(), i.getAccountType(), i.getTargetType(),
                        i.getRepositorySelection(), i.getCreatedAt().toString()))
                .toList();
    }

    @Transactional
    public void deleteInstallation(HeimdallUserPrincipal principal, long installationId) {
        UUID userId = requireUser(principal);
        UserGitHubInstallationEntity install = installationRepository
                .findByUserIdAndInstallationId(userId, installationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Resource not found"));
        install.setStatus("DELETED");
        install.setRevokedAt(Instant.now());
        installationRepository.save(install);
    }

    // Utility methods (sha256, requireUser) presumed to exist elsewhere in the
    // class or a base class.
    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to compute SHA-256 hash", e);
        }
    }

    private UUID requireUser(HeimdallUserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not authenticated");
        }
        return principal.getUserId();
    }
}
