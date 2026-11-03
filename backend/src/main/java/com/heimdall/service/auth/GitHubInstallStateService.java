package com.heimdall.service.auth;

import com.heimdall.persistence.entity.GitHubInstallStateEntity;
import com.heimdall.persistence.repository.GitHubInstallStateRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GitHubInstallStateService {
    private final GitHubInstallStateRepository repository;
    public GitHubInstallStateService(GitHubInstallStateRepository repository) { this.repository = repository; }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<UUID> consume(String hash) {
        int updated = repository.consumeIfValid(hash);
        if (updated != 1) return Optional.empty();
        return repository.findByStateHash(hash).map(GitHubInstallStateEntity::getUserId);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void create(UUID userId, String hash, Instant expiresAt) {
        repository.deleteByExpiresAtBefore(Instant.now());
        repository.save(new GitHubInstallStateEntity(userId, hash, expiresAt));
    }
}
