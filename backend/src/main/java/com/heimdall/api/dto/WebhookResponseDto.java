package com.heimdall.api.dto;

public record WebhookResponseDto(
        String deliveryId,
        String status,
        String message,
        String jobId
) {
    public static WebhookResponseDto processed(String deliveryId, String message, String jobId) {
        return new WebhookResponseDto(deliveryId, "PROCESSED", message, jobId);
    }

    public static WebhookResponseDto duplicate(String deliveryId, String message, String jobId) {
        return new WebhookResponseDto(deliveryId, "DUPLICATE", message, jobId);
    }

    public static WebhookResponseDto ignored(String deliveryId, String message) {
        return new WebhookResponseDto(deliveryId, "IGNORED", message, null);
    }

    public static WebhookResponseDto ping(String deliveryId) {
        return new WebhookResponseDto(deliveryId, "PONG", "Webhook ping acknowledged", null);
    }
}
