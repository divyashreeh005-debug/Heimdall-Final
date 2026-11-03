package com.heimdall.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record FindingVerificationDto(
        UUID id,
        UUID findingId,
        UUID jobId,
        String status,
        String verificationMethod,
        String reason,
        List<String> evidenceReferences,
        String commitSha,
        String verifierVersion,
        boolean changedLineOverlap,
        boolean contextTruncated,
        Instant verifiedAt
) {
}
