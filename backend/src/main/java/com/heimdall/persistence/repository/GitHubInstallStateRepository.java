package com.heimdall.persistence.repository;

import com.heimdall.persistence.entity.GitHubInstallStateEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GitHubInstallStateRepository extends JpaRepository<GitHubInstallStateEntity, UUID> {
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update GitHubInstallStateEntity s set s.consumedAt = CURRENT_TIMESTAMP where s.stateHash = :hash and s.consumedAt is null and s.expiresAt > CURRENT_TIMESTAMP")
    int consumeIfValid(@Param("hash") String hash);
    Optional<GitHubInstallStateEntity> findByStateHash(String stateHash);
    long deleteByExpiresAtBefore(java.time.Instant cutoff);
}
