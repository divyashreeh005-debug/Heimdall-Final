package com.heimdall.api.dto;

import java.time.Instant;
import java.util.UUID;

public record VerificationAuditLogDto(
        UUID id,
        UUID findingId,
        UUID jobId,
        String previousStatus,
        String newStatus,
        String verificationMethod,
        String reason,
        String commitSha,
        String verifierVersion,
        String action,
        Instant recordedAt
) {
}
