package com.heimdall.service.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.heimdall.persistence.entity.GitHubInstallStateEntity;
import com.heimdall.persistence.repository.GitHubInstallStateRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GitHubInstallStateServiceTest {
    @Mock private GitHubInstallStateRepository repository;
    @InjectMocks private GitHubInstallStateService service;

    @Test
    void consumesValidStateAndReturnsItsUser() {
        UUID userId = UUID.randomUUID();
        String hash = "a".repeat(64);
        when(repository.consumeIfValid(hash)).thenReturn(1);
        when(repository.findByStateHash(hash)).thenReturn(Optional.of(
                new GitHubInstallStateEntity(userId, hash, Instant.now().plusSeconds(60))));

        assertThat(service.consume(hash)).contains(userId);
    }

    @Test
    void rejectsExpiredOrPreviouslyConsumedState() {
        String hash = "b".repeat(64);
        when(repository.consumeIfValid(hash)).thenReturn(0);

        assertThat(service.consume(hash)).isEmpty();
    }
}
