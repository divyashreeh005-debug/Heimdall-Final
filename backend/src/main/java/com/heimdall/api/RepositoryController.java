package com.heimdall.api;

import com.heimdall.api.dto.RepositoryDto;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.UserGitHubInstallationRepository;
import com.heimdall.security.AuthorizationService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/repositories")
public class RepositoryController {
    private final RepositoryRepository repositoryRepository;
    private final UserGitHubInstallationRepository installationRepository;
    private final AuthorizationService authorizationService;

    public RepositoryController(RepositoryRepository repositoryRepository,
            UserGitHubInstallationRepository installationRepository,
            AuthorizationService authorizationService) {
        this.repositoryRepository = repositoryRepository;
        this.installationRepository = installationRepository;
        this.authorizationService = authorizationService;
    }

    @GetMapping
    public List<RepositoryDto> listRepositories() {
        var principal = authorizationService.getCurrentPrincipal();
        if (principal == null || principal.getUserId() == null) return List.of();
        List<Long> installationIds = installationRepository.findByUserIdAndStatus(principal.getUserId(), "ACTIVE")
                .stream().map(link -> link.getInstallationId()).toList();
        if (installationIds.isEmpty()) return List.of();
        return repositoryRepository.findByInstallationIdInAndActiveTrue(installationIds).stream()
                .map(repo -> new RepositoryDto(repo.getId(), repo.getGithubRepoId(), repo.getFullName(),
                        repo.getDefaultBranch(), repo.getInstallationId(), repo.getCreatedAt()))
                .toList();
    }
}
