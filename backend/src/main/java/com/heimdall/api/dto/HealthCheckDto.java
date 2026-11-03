package com.heimdall.api.dto;

import com.heimdall.common.ComponentStatus;

public record HealthCheckDto(String name, ComponentStatus status, String detail) {
}
