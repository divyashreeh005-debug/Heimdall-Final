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
    public AuthDtos.ConnectGitHubResponse getConnectGitHubUrl(HeimdallUserPrincipal principal) {
        UUID userId = requireUser(principal);
        var github = properties.getGithub();
        if (github.getAppSlug() == null || github.getAppSlug().isBlank()
                || github.getClientId() == null || github.getClientId().isBlank()
                || github.getClientSecret() == null || github.getClientSecret().isBlank()
                || github.getSetupCallbackUrl() == null || github.getSetupCallbackUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "GitHub App slug, OAuth client credentials and setup callback URL must be configured");
        }
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String state = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        stateService.create(userId, sha256(state), Instant.now().plusSeconds(600));
        String installUrl = "https://github.com/apps/" + github.getAppSlug()
                + "/installations/new?state=" + java.net.URLEncoder.encode(state, StandardCharsets.UTF_8);
        return new AuthDtos.ConnectGitHubResponse(installUrl, state);
    }

    @Transactional
    public AuthDtos.UserInstallationDto associateInstallation(HeimdallUserPrincipal principal,
            AuthDtos.InstallationCallbackRequest request) {
        UUID actingUserId = requireUser(principal);
        if (request.installationId() <= 0 || request.state() == null || request.state().isBlank()
                || request.code() == null || request.code().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "GitHub callback is missing required parameters");
        }

        // Atomically consume the state before any external call. Replays and expired states fail.
        UUID stateUserId = stateService.consume(sha256(request.state()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid, expired or already-used GitHub state"));
        if (!actingUserId.equals(stateUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "GitHub connection belongs to a different HEIMDALL session");
        }

        // GitHub user authorization proves this GitHub user can access the installation.
        String userToken = gitHubApiClient.exchangeUserAuthorizationCode(request.code());
        boolean userCanAccess = gitHubApiClient.listUserInstallations(userToken).stream()
                .anyMatch(node -> node.path("id").asLong(-1) == request.installationId());
        if (!userCanAccess) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The authorizing GitHub account cannot access this installation");
        }
        JsonNode appInstallation = gitHubApiClient.listAppInstallations().stream()
                .filter(node -> node.path("id").asLong(-1) == request.installationId())
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Installation does not belong to the configured HEIMDALL GitHub App"));

        UserEntity user = userRepository.findById(stateUserId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        JsonNode account = appInstallation.path("account");
        String login = account.path("login").asText("unknown");
        String accountType = account.path("type").asText("User");
        String targetType = appInstallation.path("target_type").asText("User");
        String selection = appInstallation.path("repository_selection").asText("all");

        UserGitHubInstallationEntity link = installationRepository.findByUserIdAndInstallationId(user.getId(), request.installationId())
                .orElseGet(() -> new UserGitHubInstallationEntity(user, request.installationId(), login, accountType, targetType, selection));
        link.setStatus("ACTIVE");
        link.setRevokedAt(null);
        link.setSuspendedAt(null);
        link.setAccountLogin(login);
        link.setAccountType(accountType);
        link.setTargetType(targetType);
        link.setRepositorySelection(selection);
        link = installationRepository.save(link);

        // Sync repository access. Mark absent repositories inactive for this installation.
        List<JsonNode> remoteRepositories = gitHubApiClient.listInstallationRepositories(request.installationId());
        java.util.Set<Long> activeIds = new java.util.HashSet<>();
        for (JsonNode node : remoteRepositories) {
            long repoId = node.path("id").asLong(-1);
            if (repoId <= 0) continue;
            activeIds.add(repoId);
            String owner = node.path("owner").path("login").asText();
            String name = node.path("name").asText();
            String fullName = node.path("full_name").asText();
            if (owner.isBlank() || name.isBlank() || fullName.isBlank()) continue;
            RepositoryEntity repo = repositoryRepository.findByGithubRepoId(repoId)
                    .orElseGet(() -> new RepositoryEntity(repoId, owner, name, fullName, request.installationId(), node.path("default_branch").asText("main")));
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
                .forEach(repo -> { repo.setActive(false); repositoryRepository.save(repo); });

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
                        i.getRepositorySelection(), i.getCreatedAt().toString())).toList();
    }

    @Transactional
    public void deleteInstallation(HeimdallUserPrincipal principal, long installationId) {
        UUID userId = requireUser(principal);
        UserGitHubInstallationEntity install = installationRepository.findByUserIdAndInstallationId(userId, installationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found"));
        install.setStatus("DELETED");
        install.setRevokedAt(Instant.now());
        installationRepository.save(install);
    }

    private UUID requireUser(HeimdallUserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        return principal.getUserId();
    }

    private String sha256(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
