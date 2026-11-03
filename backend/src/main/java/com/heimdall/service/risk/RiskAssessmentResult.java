package com.heimdall.service.risk;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

public record RiskAssessmentResult(
        RiskDecision decision,
        RiskLevel riskLevel,
        int riskScore,
        List<String> decisionReasons,
        List<UUID> contributingFindingIds,
        List<String> appliedRuleIdentifiers,
        String commitSha,
        String engineVersion,
        Instant assessedAt
) {
    public RiskAssessmentResult {
        Objects.requireNonNull(decision, "decision must not be null");
        Objects.requireNonNull(riskLevel, "riskLevel must not be null");
        Objects.requireNonNull(commitSha, "commitSha must not be null");
        Objects.requireNonNull(engineVersion, "engineVersion must not be null");
        decisionReasons = decisionReasons != null ? List.copyOf(decisionReasons) : List.of();
        contributingFindingIds = contributingFindingIds != null ? List.copyOf(contributingFindingIds) : List.of();
        appliedRuleIdentifiers = appliedRuleIdentifiers != null ? List.copyOf(appliedRuleIdentifiers) : List.of();
        assessedAt = assessedAt != null ? assessedAt : Instant.now();
    }
}
