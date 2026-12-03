package com.heimdall.api.dto;

import java.util.List;
import java.util.Map;

public record AnalyticsSummaryDto(
    long totalJobs,
    long completedJobs,
    long failedJobs,
    double averageDurationMs,
    Map<String, Long> findingsBySeverity,
    Map<String, Long> findingsByAgent,
    List<DailyActivity> activityHistory,
    long totalFindings,
    long verifiedFindings,
    long unverifiedFindings,
    long rejectedFindings,
    double hallucinationRate,
    Map<String, AgentPerformanceMetrics> agentPerformance,
    Map<String, Long> riskDecisions
) {
    public record DailyActivity(String date, long jobsCreated, long findingsCount) {}

    public record AgentPerformanceMetrics(long totalRuns, long successRuns, double avgDurationMs) {}
}
