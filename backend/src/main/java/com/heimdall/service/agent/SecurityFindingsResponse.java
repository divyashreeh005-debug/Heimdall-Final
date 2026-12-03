package com.heimdall.service.agent;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public class SecurityFindingsResponse {

    @JsonProperty("findings")
    private List<SecurityFindingItem> findings = new ArrayList<>();

    public SecurityFindingsResponse() {
    }

    public SecurityFindingsResponse(List<SecurityFindingItem> findings) {
        this.findings = findings != null ? findings : new ArrayList<>();
    }

    public List<SecurityFindingItem> getFindings() {
        return findings;
    }

    public void setFindings(List<SecurityFindingItem> findings) {
        this.findings = findings != null ? findings : new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SecurityFindingItem {

        @JsonProperty("title")
        private String title;

        @JsonProperty("description")
        private String description;

        @JsonProperty("severity")
        private String severity;

        @JsonProperty("confidence")
        private Double confidence;

        @JsonProperty("filePath")
        private String filePath;

        @JsonProperty("startLine")
        private Integer startLine;

        @JsonProperty("endLine")
        private Integer endLine;

        @JsonProperty("evidenceSnippet")
        private String evidenceSnippet;

        @JsonProperty("reasoningSummary")
        private String reasoningSummary;

        @JsonProperty("suggestedRemediation")
        private String suggestedRemediation;

        public SecurityFindingItem() {
        }

        public SecurityFindingItem(String title, String description, String severity, Double confidence,
                                   String filePath, Integer startLine, Integer endLine,
                                   String evidenceSnippet, String reasoningSummary, String suggestedRemediation) {
            this.title = title;
            this.description = description;
            this.severity = severity;
            this.confidence = confidence;
            this.filePath = filePath;
            this.startLine = startLine;
            this.endLine = endLine;
            this.evidenceSnippet = evidenceSnippet;
            this.reasoningSummary = reasoningSummary;
            this.suggestedRemediation = suggestedRemediation;
        }

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public String getSeverity() {
            return severity;
        }

        public void setSeverity(String severity) {
            this.severity = severity;
        }

        public Double getConfidence() {
            return confidence;
        }

        public void setConfidence(Double confidence) {
            this.confidence = confidence;
        }

        public String getFilePath() {
            return filePath;
        }

        public void setFilePath(String filePath) {
            this.filePath = filePath;
        }

        public Integer getStartLine() {
            return startLine;
        }

        public void setStartLine(Integer startLine) {
            this.startLine = startLine;
        }

        public Integer getEndLine() {
            return endLine;
        }

        public void setEndLine(Integer endLine) {
            this.endLine = endLine;
        }

        public String getEvidenceSnippet() {
            return evidenceSnippet;
        }

        public void setEvidenceSnippet(String evidenceSnippet) {
            this.evidenceSnippet = evidenceSnippet;
        }

        public String getReasoningSummary() {
            return reasoningSummary;
        }

        public void setReasoningSummary(String reasoningSummary) {
            this.reasoningSummary = reasoningSummary;
        }

        public String getSuggestedRemediation() {
            return suggestedRemediation;
        }

        public void setSuggestedRemediation(String suggestedRemediation) {
            this.suggestedRemediation = suggestedRemediation;
        }
    }
}
