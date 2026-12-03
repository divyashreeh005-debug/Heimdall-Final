package com.heimdall.service.github;

import com.fasterxml.jackson.databind.JsonNode;
import com.heimdall.api.dto.ReviewJobDto;
import com.heimdall.api.dto.TriggerReviewRequest;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.persistence.repository.PullRequestRepository;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.UserGitHubInstallationRepository;
import com.heimdall.persistence.repository.WebhookDeliveryRepository;
import com.heimdall.security.HeimdallUserPrincipal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ManualReviewTriggerService {
    private final RepositoryRepository repositoryRepository;
    private final PullRequestRepository pullRequestRepository;
    private final ReviewJobRepository reviewJobRepository;
    private final ReviewJobProcessor reviewJobProcessor;
    private final GitHubApiClient gitHubApiClient;
    private final UserGitHubInstallationRepository userInstallationRepository;
    private final WebhookDeliveryRepository deliveryRepository;

    public ManualReviewTriggerService(RepositoryRepository repositoryRepository,
            PullRequestRepository pullRequestRepository, ReviewJobRepository reviewJobRepository,
            ReviewJobProcessor reviewJobProcessor, GitHubApiClient gitHubApiClient,
            UserGitHubInstallationRepository userInstallationRepository,
            WebhookDeliveryRepository deliveryRepository) {
        this.repositoryRepository = repositoryRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.reviewJobRepository = reviewJobRepository;
        this.reviewJobProcessor = reviewJobProcessor;
        this.gitHubApiClient = gitHubApiClient;
        this.userInstallationRepository = userInstallationRepository;
        this.deliveryRepository = deliveryRepository;
    }

    @Transactional
    public ReviewJobDto triggerManualReview(TriggerReviewRequest request, HeimdallUserPrincipal principal) {
        if (principal == null || principal.getUserId() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        if (!userInstallationRepository.existsByUserIdAndInstallationIdAndStatus(principal.getUserId(), request.installationId(), "ACTIVE")) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found");
        }

        String fullName = request.owner().trim() + "/" + request.repo().trim();
        RepositoryEntity repository = repositoryRepository.findByFullName(fullName)
                .filter(repo -> repo.getInstallationId().equals(request.installationId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found"));

        // Pull request metadata is always resolved from GitHub. Client-provided SHA,
        // title and author fields are deliberately ignored.
        JsonNode remotePr = gitHubApiClient.listPullRequests(request.owner(), request.repo(), request.installationId())
                .stream().filter(pr -> pr.path("number").asInt(-1) == request.prNumber())
                .findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Pull request not found"));
        String headSha = remotePr.path("head").path("sha").asText("");
        String baseSha = remotePr.path("base").path("sha").asText("");
        if (headSha.isBlank() || baseSha.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "GitHub returned incomplete pull request metadata");
        }

        List<com.heimdall.service.context.GitHubPullRequestFile> remoteFiles =
                gitHubApiClient.getPullRequestFiles(request.owner(), request.repo(), request.prNumber(), request.installationId());
        Set<String> availablePaths = remoteFiles.stream().map(com.heimdall.service.context.GitHubPullRequestFile::filename)
                .collect(Collectors.toSet());
        List<String> selected = request.selectedFiles() == null ? List.of() : request.selectedFiles().stream()
                .filter(path -> path != null && !path.isBlank()).distinct().toList();
        if (selected.isEmpty() || !availablePaths.containsAll(selected)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select one or more files from the current pull request diff");
        }

        String title = remotePr.path("title").asText("Pull request #" + request.prNumber());
        String author = remotePr.path("user").path("login").asText("unknown");
        String baseRef = remotePr.path("base").path("ref").asText("unknown");
        String headRef = remotePr.path("head").path("ref").asText("unknown");
        String htmlUrl = remotePr.path("html_url").asText("https://github.com/" + fullName + "/pull/" + request.prNumber());
        long githubPrId = remotePr.path("id").asLong();

        PullRequestEntity pullRequest = pullRequestRepository.findByRepositoryAndPrNumber(repository, request.prNumber())
                .map(existing -> {
                    existing.setGithubPrId(githubPrId); existing.setTitle(title); existing.setAuthorLogin(author);
                    existing.setBaseRef(baseRef); existing.setBaseSha(baseSha); existing.setHeadRef(headRef);
                    existing.setHeadSha(headSha); existing.setState(remotePr.path("state").asText("open"));
                    existing.setHtmlUrl(htmlUrl); existing.setUpdatedAt(Instant.now());
                    return pullRequestRepository.save(existing);
                })
                .orElseGet(() -> pullRequestRepository.save(new PullRequestEntity(repository, githubPrId,
                        request.prNumber(), title, author, baseRef, baseSha, headRef, headSha,
                        remotePr.path("state").asText("open"), htmlUrl)));

        String selectedAgentsCsv = (request.selectedAgents() != null && !request.selectedAgents().isEmpty())
                ? request.selectedAgents().stream()
                        .filter(a -> a != null && !a.isBlank())
                        .map(String::trim)
                        .distinct()
                        .collect(Collectors.joining(","))
                : null;
        if (selectedAgentsCsv != null && selectedAgentsCsv.isBlank()) {
            selectedAgentsCsv = null;
        }

        final String finalSelectedAgents = selectedAgentsCsv;
        ReviewJobEntity job = reviewJobRepository.findByRepositoryAndPrNumberAndHeadSha(repository, request.prNumber(), headSha)
                .orElseGet(() -> {
                    String deliveryId = "manual-" + UUID.randomUUID();
                    WebhookDeliveryEntity delivery = deliveryRepository.save(new WebhookDeliveryEntity(
                            deliveryId, "manual", "review", fullName, "ACCEPTED"));
                    ReviewJobEntity created = new ReviewJobEntity(repository, pullRequest, request.prNumber(),
                            headSha, baseSha, "manual.trigger", delivery);
                    created.setRequestedByUserId(principal.getUserId());
                    created.setSelectedFiles(selected);
                    created.setSelectedAgents(finalSelectedAgents);
                    return reviewJobRepository.save(created);
                });

        // Existing jobs are not silently reassigned to a different user.
        if (job.getRequestedByUserId() != null && !job.getRequestedByUserId().equals(principal.getUserId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found");
        }
        if (job.getRequestedByUserId() == null) job.setRequestedByUserId(principal.getUserId());
        job.setSelectedFiles(selected);
        job.setSelectedAgents(finalSelectedAgents);
        job = reviewJobRepository.saveAndFlush(job);
        reviewJobProcessor.processJobAsync(job.getId());

        return new ReviewJobDto(job.getId(), job.getRepository().getFullName(), job.getPrNumber(), job.getHeadSha(),
                job.getBaseSha(), job.getTriggerEvent(), job.getStatus().name(), job.getAttemptCount(),
                job.getErrorMessage(), job.getDiffSizeBytes(), job.isDiffTruncated(), job.getCreatedAt(), job.getCompletedAt());
    }
}
