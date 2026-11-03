package com.heimdall.api.dto;

import com.heimdall.common.ComponentStatus;
import java.time.Instant;
import java.util.List;

public record SystemReadinessResponse(
        ComponentStatus status,
        Instant timestamp,
        List<HealthCheckDto> checks
) {
}
