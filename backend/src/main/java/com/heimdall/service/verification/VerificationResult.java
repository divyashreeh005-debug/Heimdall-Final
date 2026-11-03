package com.heimdall.service.verification;

import com.heimdall.common.VerificationStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record VerificationResult(
        UUID findingId,
        VerificationStatus status,
        VerificationMethod method,
        String reason,
        List<String> evidenceReferences,
        Instant verifiedAt,
        String verifierVersion,
        String commitSha,
        boolean changedLineOverlap,
        boolean contextTruncated
) {
    public static final String VERIFIER_VERSION = "1.0.0";

    public static VerificationResult verified(
            UUID findingId,
            VerificationMethod method,
            String reason,
            List<String> evidenceReferences,
            String commitSha,
            boolean changedLineOverlap,
            boolean contextTruncated) {
        return new VerificationResult(
                findingId,
                VerificationStatus.VERIFIED,
                method,
                reason,
                evidenceReferences != null ? List.copyOf(evidenceReferences) : List.of(),
                Instant.now(),
                VERIFIER_VERSION,
                commitSha,
                changedLineOverlap,
                contextTruncated
        );
    }

    public static VerificationResult unverified(
            UUID findingId,
            VerificationMethod method,
            String reason,
            List<String> evidenceReferences,
            String commitSha,
            boolean changedLineOverlap,
            boolean contextTruncated) {
        return new VerificationResult(
                findingId,
                VerificationStatus.UNVERIFIED,
                method,
                reason,
                evidenceReferences != null ? List.copyOf(evidenceReferences) : List.of(),
                Instant.now(),
                VERIFIER_VERSION,
                commitSha,
                changedLineOverlap,
                contextTruncated
        );
    }

    public static VerificationResult rejected(
            UUID findingId,
            VerificationMethod method,
            String reason,
            List<String> evidenceReferences,
            String commitSha) {
        return new VerificationResult(
                findingId,
                VerificationStatus.REJECTED,
                method,
                reason,
                evidenceReferences != null ? List.copyOf(evidenceReferences) : List.of(),
                Instant.now(),
                VERIFIER_VERSION,
                commitSha,
                false,
                false
        );
    }
}
