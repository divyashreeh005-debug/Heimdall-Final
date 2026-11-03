package com.heimdall.api.dto;

import com.heimdall.common.ComponentStatus;
import java.time.Instant;
import java.util.List;

public record SystemHealthResponse(
        String application,
        String version,
        String phase,
        ComponentStatus status,
        Instant timestamp,
        List<HealthCheckDto> checks,
        List<UpcomingCapabilityDto> upcomingCapabilities
) {
}
