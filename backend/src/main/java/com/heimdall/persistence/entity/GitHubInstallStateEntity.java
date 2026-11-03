package com.heimdall.persistence.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "github_install_states")
public class GitHubInstallStateEntity {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "user_id", nullable = false)
    private UUID userId;
    @Column(name = "state_hash", nullable = false, unique = true, length = 64)
    private String stateHash;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "consumed_at")
    private Instant consumedAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected GitHubInstallStateEntity() {}
    public GitHubInstallStateEntity(UUID userId, String stateHash, Instant expiresAt) {
        this.userId = userId; this.stateHash = stateHash; this.expiresAt = expiresAt;
    }
    public UUID getUserId() { return userId; }
    public String getStateHash() { return stateHash; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getConsumedAt() { return consumedAt; }
    public void setConsumedAt(Instant consumedAt) { this.consumedAt = consumedAt; }
}
