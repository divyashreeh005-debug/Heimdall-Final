package com.heimdall.api.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RiskAssessmentDto(
        UUID id,
        UUID jobId,
        UUID repositoryId,
        String decision,
        String riskLevel,
        int riskScore,
        List<String> decisionReasons,
        List<UUID> contributingFindingIds,
        List<String> appliedRuleIdentifiers,
        String commitSha,
        String engineVersion,
        boolean isCurrent,
        Instant assessedAt
) {
}
