package com.heimdall.service.agent;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ImpactFindingsResponse(List<ReviewFinding> findings) {

    public ImpactFindingsResponse {
        findings = findings != null ? List.copyOf(findings) : List.of();
    }
}
