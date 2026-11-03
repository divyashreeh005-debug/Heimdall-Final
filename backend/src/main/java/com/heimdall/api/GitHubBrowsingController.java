package com.heimdall.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.heimdall.api.dto.GitHubInstallationDto;
import com.heimdall.api.dto.GitHubPullRequestDto;
import com.heimdall.api.dto.GitHubPullRequestFileDto;
import com.heimdall.api.dto.GitHubRepositoryDto;
import com.heimdall.security.AuthorizationService;
import com.heimdall.service.context.GitHubPullRequestFile;
import com.heimdall.service.github.GitHubApiClient;
import com.heimdall.config.HeimdallProperties;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Read-only GitHub browsing endpoints used by the Phase 4 repository/PR picker.
 * Installation IDs are validated against this GitHub App before being used.
 */
@RestController
@RequestMapping("/api/v1/github")
public class GitHubBrowsingController {

    private static final String OWNER_REGEX = "^[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})$";
    private static final String REPO_REGEX = "^[A-Za-z0-9._-]{1,100}$";

    private final GitHubApiClient gitHubApiClient;
    private final HeimdallProperties properties;
    private final AuthorizationService authorizationService;
    private final com.heimdall.persistence.repository.UserGitHubInstallationRepository userInstallationRepository;

    public GitHubBrowsingController(
            GitHubApiClient gitHubApiClient,
            HeimdallProperties properties,
            AuthorizationService authorizationService,
            com.heimdall.persistence.repository.UserGitHubInstallationRepository userInstallationRepository) {
        this.gitHubApiClient = gitHubApiClient;
        this.properties = properties;
        this.authorizationService = authorizationService;
        this.userInstallationRepository = userInstallationRepository;
    }

    @GetMapping("/installations")
    public List<GitHubInstallationDto> listInstallations() {
        requireGitHubAppConfiguration();
        var principal = authorizationService.getCurrentPrincipal();
        var allAppInstallations = gitHubApiClient.listAppInstallations();

        if (authorizationService.isDevMode() || (principal != null && principal.isSuperAdmin())) {
            return allAppInstallations.stream()
                    .map(this::toInstallationDto)
                    .toList();
        }

        if (principal == null || principal.getUserId() == null) {
            return List.of();
        }

        java.util.Set<Long> userInstallIds = userInstallationRepository.findByUserIdAndStatus(principal.getUserId(), "ACTIVE").stream()
                .map(com.heimdall.persistence.entity.UserGitHubInstallationEntity::getInstallationId)
                .collect(java.util.stream.Collectors.toSet());

        return allAppInstallations.stream()
                .filter(node -> userInstallIds.contains(node.path("id").asLong(-1)))
                .map(this::toInstallationDto)
                .toList();
    }

    @GetMapping("/installations/{installationId}/repositories")
    public List<GitHubRepositoryDto> listInstallationRepositories(
            @PathVariable @Positive(message = "Installation ID must be positive") long installationId) {
        requireGitHubAppConfiguration();
        requireOwnedInstallation(installationId);

        return gitHubApiClient.listInstallationRepositories(installationId).stream()
                .map(this::toRepositoryDto)
                .filter(repository -> authorizationService.isDevMode()
                        || authorizationService.canAccessRepository(repository.fullName()))
                .toList();
    }

    @GetMapping("/repositories/{owner}/{repo}/pull-requests")
    public List<GitHubPullRequestDto> listOpenPullRequests(
            @PathVariable @Pattern(regexp = OWNER_REGEX, message = "Invalid repository owner") String owner,
            @PathVariable @Pattern(regexp = REPO_REGEX, message = "Invalid repository name") String repo,
            @org.springframework.web.bind.annotation.RequestParam
            @Positive(message = "Installation ID must be positive") long installationId) {
        requireGitHubAppConfiguration();
        requireOwnedInstallation(installationId);
        authorizationService.checkRepositoryAccess(owner + "/" + repo);

        return gitHubApiClient.listPullRequests(owner, repo, installationId).stream()
                .map(this::toPullRequestDto)
                .toList();
    }

    @GetMapping("/repositories/{owner}/{repo}/pull-requests/{pullNumber}/files")
    public List<GitHubPullRequestFileDto> listPullRequestFiles(
            @PathVariable @Pattern(regexp = OWNER_REGEX, message = "Invalid repository owner") String owner,
            @PathVariable @Pattern(regexp = REPO_REGEX, message = "Invalid repository name") String repo,
            @PathVariable @Positive(message = "Pull request number must be positive") int pullNumber,
            @org.springframework.web.bind.annotation.RequestParam
            @Positive(message = "Installation ID must be positive") long installationId) {
        requireGitHubAppConfiguration();
        requireOwnedInstallation(installationId);
        authorizationService.checkRepositoryAccess(owner + "/" + repo);

        if (pullNumber < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pull request number must be positive");
        }

        return gitHubApiClient.getPullRequestFiles(owner, repo, pullNumber, installationId).stream()
                .map(this::toFileDto)
                .toList();
    }

    private void requireGitHubAppConfiguration() {
        HeimdallProperties.GitHub github = properties.getGithub();
        boolean hasPrivateKey = (github.getPrivateKey() != null && !github.getPrivateKey().isBlank())
                || (github.getPrivateKeyPath() != null && !github.getPrivateKeyPath().isBlank());
        if (github.getAppId() == null || github.getAppId().isBlank() || !hasPrivateKey) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "GitHub App credentials are not configured");
        }
    }

    private void requireOwnedInstallation(long installationId) {
        if (installationId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid installation ID");
        }
        boolean ownedByApp = gitHubApiClient.listAppInstallations().stream()
                .anyMatch(node -> node.path("id").asLong(-1) == installationId);
        if (!ownedByApp) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found");
        }

        var principal = authorizationService.getCurrentPrincipal();
        if (!authorizationService.isDevMode()) {
            if (principal == null) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        "Authentication required to access installation resources");
            }
            if (!principal.isSuperAdmin()) {
                if (principal.getUserId() == null || !userInstallationRepository.existsByUserIdAndInstallationIdAndStatus(principal.getUserId(), installationId, "ACTIVE")) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found");
                }
            }
        }
    }

    private GitHubInstallationDto toInstallationDto(JsonNode node) {
        JsonNode account = node.path("account");
        return new GitHubInstallationDto(
                node.path("id").asLong(),
                textOrNull(account, "login"),
                textOrNull(account, "type"),
                textOrNull(node, "target_type"),
                textOrNull(node, "repository_selection"));
    }

    private GitHubRepositoryDto toRepositoryDto(JsonNode node) {
        return new GitHubRepositoryDto(
                node.path("id").asLong(),
                textOrNull(node, "name"),
                textOrNull(node, "full_name"),
                textOrNull(node.path("owner"), "login"),
                textOrNull(node, "description"),
                textOrNull(node, "html_url"),
                textOrNull(node, "default_branch"),
                node.path("private").asBoolean(false),
                node.path("fork").asBoolean(false));
    }

    private GitHubPullRequestDto toPullRequestDto(JsonNode node) {
        JsonNode user = node.path("user");
        JsonNode base = node.path("base");
        JsonNode head = node.path("head");
        Instant updatedAt = null;
        String updated = textOrNull(node, "updated_at");
        if (updated != null) {
            try {
                updatedAt = Instant.parse(updated);
            } catch (RuntimeException ignored) {
                // Keep malformed optional timestamps null; do not fail the entire list.
            }
        }
        return new GitHubPullRequestDto(
                node.path("id").asLong(),
                node.path("number").asInt(),
                textOrNull(node, "title"),
                textOrNull(node, "state"),
                textOrNull(user, "login"),
                textOrNull(node, "html_url"),
                textOrNull(base, "ref"),
                textOrNull(head, "ref"),
                textOrNull(head, "sha"),
                updatedAt,
                node.path("additions").asInt(),
                node.path("deletions").asInt(),
                node.path("changed_files").asInt());
    }

    private GitHubPullRequestFileDto toFileDto(GitHubPullRequestFile file) {
        return new GitHubPullRequestFileDto(
                file.filename(),
                file.previousFilename(),
                file.status(),
                file.additions(),
                file.deletions(),
                file.changes(),
                file.sha(),
                file.patch());
    }

    private String textOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() || value.asText().isBlank()
                ? null : value.asText();
    }
}
