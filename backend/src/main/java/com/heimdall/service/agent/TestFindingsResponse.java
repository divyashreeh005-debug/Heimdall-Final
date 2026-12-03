package com.heimdall.service.agent;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record TestFindingsResponse(List<ReviewFinding> findings) {

    public TestFindingsResponse {
        findings = findings != null ? List.copyOf(findings) : List.of();
    }
}
