package com.heimdall.api.dto;

public record ReviewMetricsDto(
        int totalFindings,
        int criticalCount,
        int highCount,
        int mediumCount,
        int lowCount,
        int unverifiedCount,
        int verifiedCount
) {
}
