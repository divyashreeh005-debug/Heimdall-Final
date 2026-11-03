package com.heimdall.service.github;

import com.heimdall.api.dto.RepositoryDto;
import com.heimdall.api.dto.ReviewJobDto;
import com.heimdall.api.dto.WebhookResponseDto;
import com.heimdall.common.JobStatus;
import com.heimdall.config.HeimdallProperties;
import com.heimdall.persistence.entity.PullRequestEntity;
import com.heimdall.persistence.entity.RepositoryEntity;
import com.heimdall.persistence.entity.ReviewJobEntity;
import com.heimdall.persistence.entity.WebhookDeliveryEntity;
import com.heimdall.persistence.repository.PullRequestRepository;
import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.ReviewJobRepository;
import com.heimdall.persistence.repository.WebhookDeliveryRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReviewJobService {

    private static final Logger log = LoggerFactory.getLogger(ReviewJobService.class);
    private static final Set<String> SUPPORTED_ACTIONS = Set.of("opened", "synchronize", "reopened");

    private final WebhookSignatureVerifier signatureVerifier;
    private final WebhookPayloadParser payloadParser;
    private final WebhookDeliveryRepository deliveryRepository;
    private final RepositoryRepository repositoryRepository;
    private final PullRequestRepository pullRequestRepository;
    private final ReviewJobRepository reviewJobRepository;
    private final ReviewJobProcessor reviewJobProcessor;
    private final HeimdallProperties properties;
    private final com.heimdall.persistence.repository.UserGitHubInstallationRepository userInstallationRepository;
    private final GitHubApiClient gitHubApiClient;

    public ReviewJobService(WebhookSignatureVerifier signatureVerifier,
                            WebhookPayloadParser payloadParser,
                            WebhookDeliveryRepository deliveryRepository,
                            RepositoryRepository repositoryRepository,
                            PullRequestRepository pullRequestRepository,
                            ReviewJobRepository reviewJobRepository,
                            ReviewJobProcessor reviewJobProcessor,
                            HeimdallProperties properties,
                            com.heimdall.persistence.repository.UserGitHubInstallationRepository userInstallationRepository,
                            GitHubApiClient gitHubApiClient) {
        this.signatureVerifier = signatureVerifier;
        this.payloadParser = payloadParser;
        this.deliveryRepository = deliveryRepository;
        this.repositoryRepository = repositoryRepository;
        this.pullRequestRepository = pullRequestRepository;
        this.reviewJobRepository = reviewJobRepository;
        this.reviewJobProcessor = reviewJobProcessor;
        this.properties = properties;
        this.userInstallationRepository = userInstallationRepository;
        this.gitHubApiClient = gitHubApiClient;
    }

    @Transactional
    public WebhookResponseDto handleWebhookEvent(String deliveryId,
                                                 String eventType,
                                                 String signatureHeader,
                                                 byte[] rawPayload) {
        if (deliveryId == null || deliveryId.isBlank()) {
            throw new MalformedPayloadException("Missing X-GitHub-Delivery header");
        }

        if (eventType == null || eventType.isBlank()) {
            throw new MalformedPayloadException("Missing X-GitHub-Event header");
        }

        // 1. Signature Verification
        String secret = properties.getGithub().getWebhookSecret();
        if (!signatureVerifier.verifySignature(rawPayload, signatureHeader, secret)) {
            throw new WebhookSignatureException("Invalid or missing X-Hub-Signature-256 signature");
        }

        // 2. Delivery Idempotency Check
        Optional<WebhookDeliveryEntity> existingDelivery = deliveryRepository.findById(deliveryId);
        if (existingDelivery.isPresent()) {
            log.info("Duplicate webhook delivery detected deliveryId={}; skipping processing", deliveryId);
            return WebhookResponseDto.duplicate(deliveryId, "Delivery already recorded", null);
        }

        // 3. Ping event
        if ("ping".equalsIgnoreCase(eventType)) {
            WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                    deliveryId, "ping", null, null, "PROCESSED"
            );
            deliveryRepository.save(delivery);
            log.info("Acknowledged GitHub ping event deliveryId={}", deliveryId);
            return WebhookResponseDto.ping(deliveryId);
        }

        // 4. Installation events
        if ("installation".equalsIgnoreCase(eventType)) {
            WebhookPayloadParser.InstallationEvent installEvent = payloadParser.parseInstallationPayload(rawPayload);
            String action = installEvent.action().toLowerCase(java.util.Locale.ROOT);
            if (Set.of("created", "deleted", "suspend", "unsuspend").contains(action)) {
                String status = switch (action) {
                    case "deleted" -> "DELETED";
                    case "suspend" -> "SUSPENDED";
                    default -> "ACTIVE";
                };
                userInstallationRepository.findByInstallationId(installEvent.installationId()).forEach(link -> {
                    link.setStatus(status);
                    if ("DELETED".equals(status)) link.setRevokedAt(Instant.now());
                    if ("SUSPENDED".equals(status)) link.setSuspendedAt(Instant.now());
                    if ("ACTIVE".equals(status)) { link.setSuspendedAt(null); link.setRevokedAt(null); }
                    userInstallationRepository.save(link);
                });
                if ("DELETED".equals(status) || "SUSPENDED".equals(status)) {
                    repositoryRepository.findByInstallationId(installEvent.installationId()).forEach(repo -> {
                        repo.setActive(false); repositoryRepository.save(repo);
                    });
                } else if ("ACTIVE".equals(status)) {
                    try {
                        syncInstallationRepositories(installEvent.installationId());
                    } catch (RuntimeException ex) {
                        log.error("Unable to refresh repository access after installation reactivation for {}", installEvent.installationId(), ex);
                    }
                }
                log.info("Handled installation lifecycle action={} installationId={}", action, installEvent.installationId());
            }
            WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                    deliveryId, "installation", installEvent.action(), "installation-" + installEvent.installationId(), "PROCESSED"
            );
            deliveryRepository.save(delivery);
            return new WebhookResponseDto(deliveryId, "PROCESSED", "Installation event '" + installEvent.action() + "' processed", null);
        }

        if ("installation_repositories".equalsIgnoreCase(eventType)) {
            WebhookPayloadParser.InstallationRepositoryChange change = payloadParser.parseInstallationRepositoryChange(rawPayload);
            for (com.fasterxml.jackson.databind.JsonNode node : change.added()) {
                long repoId = node.path("id").asLong(0);
                String fullName = node.path("full_name").asText("");
                if (repoId <= 0 || fullName.isBlank() || !fullName.contains("/")) continue;
                String[] parts = fullName.split("/", 2);
                RepositoryEntity repo = repositoryRepository.findByGithubRepoId(repoId).orElseGet(() ->
                        new RepositoryEntity(repoId, parts[0], parts[1], fullName, change.installationId(), node.path("default_branch").asText("main")));
                repo.setInstallationId(change.installationId()); repo.setActive(true);
                repo.setDefaultBranch(node.path("default_branch").asText("main"));
                repositoryRepository.save(repo);
            }
            for (com.fasterxml.jackson.databind.JsonNode node : change.removed()) {
                long repoId = node.path("id").asLong(0);
                repositoryRepository.findByGithubRepoId(repoId).filter(repo -> repo.getInstallationId().equals(change.installationId()))
                        .ifPresent(repo -> { repo.setActive(false); repositoryRepository.save(repo); });
            }
            deliveryRepository.save(new WebhookDeliveryEntity(deliveryId, eventType, null,
                    "installation-" + change.installationId(), "PROCESSED"));
            return new WebhookResponseDto(deliveryId, "PROCESSED", "Installation repository access synchronized", null);
        }

        // 5. Ignore unsupported event types
        if (!"pull_request".equalsIgnoreCase(eventType)) {
            WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                    deliveryId, eventType, null, null, "IGNORED"
            );
            delivery.setErrorMessage("Unsupported event type: " + eventType);
            deliveryRepository.save(delivery);
            log.info("Ignored unsupported webhook event '{}' deliveryId={}", eventType, deliveryId);
            return WebhookResponseDto.ignored(deliveryId, "Event type '" + eventType + "' is not processed in Phase 1");
        }

        // 5. Parse pull request payload
        WebhookEventDto event = payloadParser.parsePullRequestPayload(rawPayload);
        String action = event.action();

        if (!SUPPORTED_ACTIONS.contains(action)) {
            WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                    deliveryId, "pull_request", action, event.repo().fullName(), "IGNORED"
            );
            delivery.setErrorMessage("Action '" + action + "' is not supported");
            deliveryRepository.save(delivery);
            log.info("Ignored unsupported PR action '{}' deliveryId={}", action, deliveryId);
            return WebhookResponseDto.ignored(deliveryId, "PR action '" + action + "' is not ingested");
        }

        // 6. Record delivery
        WebhookDeliveryEntity delivery = new WebhookDeliveryEntity(
                deliveryId, "pull_request", action, event.repo().fullName(), "PROCESSED"
        );
        WebhookDeliveryEntity savedDelivery = deliveryRepository.saveAndFlush(delivery);

        // 7. Upsert repository
        WebhookEventDto.RepoInfo repoInfo = event.repo();
        Long installationId = event.installationId() != null ? event.installationId() : 0L;
        RepositoryEntity repository = repositoryRepository.findByGithubRepoId(repoInfo.id())
                .map(existing -> {
                    existing.setOwner(repoInfo.owner());
                    existing.setName(repoInfo.name());
                    existing.setFullName(repoInfo.fullName());
                    existing.setDefaultBranch(repoInfo.defaultBranch());
                    if (event.installationId() != null) {
                        existing.setInstallationId(event.installationId());
                    }
                    existing.setUpdatedAt(Instant.now());
                    return repositoryRepository.saveAndFlush(existing);
                })
                .orElseGet(() -> {
                    RepositoryEntity created = new RepositoryEntity(
                            repoInfo.id(),
                            repoInfo.owner(),
                            repoInfo.name(),
                            repoInfo.fullName(),
                            installationId,
                            repoInfo.defaultBranch()
                    );
                    return repositoryRepository.saveAndFlush(created);
                });

        // 8. Upsert pull request
        WebhookEventDto.PullRequestInfo prInfo = event.pullRequest();
        PullRequestEntity pullRequest = pullRequestRepository.findByRepositoryAndPrNumber(repository, prInfo.number())
                .map(existing -> {
                    existing.setTitle(prInfo.title());
                    existing.setAuthorLogin(prInfo.authorLogin());
                    existing.setBaseRef(prInfo.baseRef());
                    existing.setBaseSha(prInfo.baseSha());
                    existing.setHeadRef(prInfo.headRef());
                    existing.setHeadSha(prInfo.headSha());
                    existing.setState(prInfo.state());
                    existing.setHtmlUrl(prInfo.htmlUrl());
                    existing.setUpdatedAt(Instant.now());
                    return pullRequestRepository.saveAndFlush(existing);
                })
                .orElseGet(() -> {
                    PullRequestEntity created = new PullRequestEntity(
                            repository,
                            prInfo.id(),
                            prInfo.number(),
                            prInfo.title(),
                            prInfo.authorLogin(),
                            prInfo.baseRef(),
                            prInfo.baseSha(),
                            prInfo.headRef(),
                            prInfo.headSha(),
                            prInfo.state(),
                            prInfo.htmlUrl()
                    );
                    return pullRequestRepository.saveAndFlush(created);
                });

        // 9. Job Idempotency: Check if job already exists for this PR head SHA
        Optional<ReviewJobEntity> existingJob = reviewJobRepository.findByRepositoryAndPrNumberAndHeadSha(
                repository, prInfo.number(), prInfo.headSha()
        );

        if (existingJob.isPresent()) {
            ReviewJobEntity job = existingJob.get();
            log.info("Review job for {}/{} PR #{} SHA {} already exists (status={}); returning existing job reference",
                    repository.getOwner(), repository.getName(), prInfo.number(), prInfo.headSha(), job.getStatus());
            return WebhookResponseDto.duplicate(deliveryId, "Job for this commit SHA already exists", job.getId().toString());
        }

        // 10. Create and queue new job
        ReviewJobEntity job = new ReviewJobEntity(
                repository,
                pullRequest,
                prInfo.number(),
                prInfo.headSha(),
                prInfo.baseSha(),
                action,
                savedDelivery
        );
        ReviewJobEntity savedJob = reviewJobRepository.saveAndFlush(job);
        log.info("Created review job jobId={} for {}/{} PR #{} SHA {}",
                savedJob.getId(), repository.getOwner(), repository.getName(), prInfo.number(), prInfo.headSha());

        // 11. Trigger asynchronous processing
        reviewJobProcessor.processJobAsync(savedJob.getId());

        return WebhookResponseDto.processed(deliveryId, "Review job queued", savedJob.getId().toString());
    }

    private void syncInstallationRepositories(long installationId) {
        List<com.fasterxml.jackson.databind.JsonNode> remote = gitHubApiClient.listInstallationRepositories(installationId);
        Set<Long> currentIds = new java.util.HashSet<>();
        for (var node : remote) {
            long id = node.path("id").asLong(-1);
            String fullName = node.path("full_name").asText("");
            if (id <= 0 || fullName.isBlank() || !fullName.contains("/")) continue;
            currentIds.add(id);
            String[] parts = fullName.split("/", 2);
            RepositoryEntity repo = repositoryRepository.findByGithubRepoId(id).orElseGet(() ->
                    new RepositoryEntity(id, parts[0], parts[1], fullName, installationId, node.path("default_branch").asText("main")));
            repo.setOwner(parts[0]); repo.setName(parts[1]); repo.setFullName(fullName);
            repo.setInstallationId(installationId); repo.setDefaultBranch(node.path("default_branch").asText("main"));
            repo.setActive(true); repositoryRepository.save(repo);
        }
        repositoryRepository.findByInstallationId(installationId).stream()
                .filter(repo -> !currentIds.contains(repo.getGithubRepoId()))
                .forEach(repo -> { repo.setActive(false); repositoryRepository.save(repo); });
    }

    @Transactional(readOnly = true)
    public List<ReviewJobDto> getRecentJobs() {
        return reviewJobRepository.findTop50ByOrderByCreatedAtDesc().stream()
                .map(this::toJobDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ReviewJobDto> getRecentJobsForUser(java.util.UUID userId, List<Long> installationIds) {
        if (installationIds == null || installationIds.isEmpty()) {
            return reviewJobRepository.findVisibleJobsForUser(userId, List.of(-1L), org.springframework.data.domain.PageRequest.of(0, 50))
                    .stream().map(this::toJobDto).toList();
        }
        return reviewJobRepository.findVisibleJobsForUser(userId, installationIds, org.springframework.data.domain.PageRequest.of(0, 50))
                .stream().map(this::toJobDto).toList();
    }

    @Transactional(readOnly = true)
    public Optional<ReviewJobDto> getJobById(UUID jobId) {
        return reviewJobRepository.findById(jobId).map(this::toJobDto);
    }

    @Transactional(readOnly = true)
    public List<RepositoryDto> getRepositories() {
        return repositoryRepository.findAll().stream()
                .map(repo -> new RepositoryDto(
                        repo.getId(),
                        repo.getGithubRepoId(),
                        repo.getFullName(),
                        repo.getDefaultBranch(),
                        repo.getInstallationId(),
                        repo.getCreatedAt()
                ))
                .toList();
    }

    private ReviewJobDto toJobDto(ReviewJobEntity entity) {
        return new ReviewJobDto(
                entity.getId(),
                entity.getRepository().getFullName(),
                entity.getPrNumber(),
                entity.getHeadSha(),
                entity.getBaseSha(),
                entity.getTriggerEvent(),
                entity.getStatus().name(),
                entity.getAttemptCount(),
                entity.getErrorMessage(),
                entity.getDiffSizeBytes(),
                entity.isDiffTruncated(),
                entity.getCreatedAt(),
                entity.getCompletedAt()
        );
    }
}
