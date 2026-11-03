package com.heimdall.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "webhook_deliveries")
public class WebhookDeliveryEntity {

    @Id
    @Column(name = "delivery_id", length = 128, nullable = false)
    private String deliveryId;

    @Column(name = "event_type", length = 64, nullable = false)
    private String eventType;

    @Column(name = "action", length = 64)
    private String action;

    @Column(name = "repository_full_name", length = 255)
    private String repositoryFullName;

    @Column(name = "status", length = 32, nullable = false)
    private String status;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt = Instant.now();

    public WebhookDeliveryEntity() {
    }

    public WebhookDeliveryEntity(String deliveryId, String eventType, String action, String repositoryFullName, String status) {
        this.deliveryId = deliveryId;
        this.eventType = eventType;
        this.action = action;
        this.repositoryFullName = repositoryFullName;
        this.status = status;
        this.receivedAt = Instant.now();
    }

    public String getDeliveryId() {
        return deliveryId;
    }

    public void setDeliveryId(String deliveryId) {
        this.deliveryId = deliveryId;
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getRepositoryFullName() {
        return repositoryFullName;
    }

    public void setRepositoryFullName(String repositoryFullName) {
        this.repositoryFullName = repositoryFullName;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public void setReceivedAt(Instant receivedAt) {
        this.receivedAt = receivedAt;
    }
}
