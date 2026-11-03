package com.heimdall.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "system_info")
public class SystemInfoEntity {

    @Id
    private UUID id;

    @Column(name = "info_key", nullable = false, unique = true, length = 128)
    private String key;

    @Column(name = "info_value", nullable = false, columnDefinition = "TEXT")
    private String value;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SystemInfoEntity() {
    }

    public SystemInfoEntity(UUID id, String key, String value, Instant updatedAt) {
        this.id = id;
        this.key = key;
        this.value = value;
        this.updatedAt = updatedAt;
    }

    public UUID getId() {
        return id;
    }

    public String getKey() {
        return key;
    }

    public String getValue() {
        return value;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
