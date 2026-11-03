package com.heimdall.service.agent;

import com.heimdall.common.AgentType;
import com.heimdall.common.FindingSeverity;
import com.heimdall.common.VerificationStatus;
import java.util.Objects;
import java.util.UUID;

public record ReviewFinding(
        UUID id,
        UUID executionId,
        AgentType agentType,
        String title,
        String description,
        FindingSeverity severity,
        double confidence,
        String filePath,
        int startLine,
        int endLine,
        String evidenceSnippet,
        String reasoningSummary,
        String suggestedRemediation,
        VerificationStatus verificationStatus
) {
    public ReviewFinding {
        if (id == null) {
            id = UUID.randomUUID();
        }
        Objects.requireNonNull(agentType, "agentType must not be null");
        Objects.requireNonNull(severity, "severity must not be null");

        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("title must not be null or blank");
        }
        if (title.length() > 256) {
            throw new IllegalArgumentException("title must not exceed 256 characters");
        }

        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("description must not be null or blank");
        }

        if (Double.isNaN(confidence) || Double.isInfinite(confidence) || confidence < 0.0 || confidence > 1.0) {
            throw new IllegalArgumentException("confidence must be between 0.0 and 1.0 inclusive (was: " + confidence + ")");
        }

        if (filePath == null || filePath.isBlank()) {
            throw new IllegalArgumentException("filePath must not be null or blank");
        }
        if (filePath.length() > 512) {
            throw new IllegalArgumentException("filePath must not exceed 512 characters");
        }
        validateSafeRelativePath(filePath);

        if (startLine <= 0) {
            throw new IllegalArgumentException("startLine must be greater than 0 (was: " + startLine + ")");
        }
        if (endLine < startLine) {
            throw new IllegalArgumentException("endLine (" + endLine + ") cannot be less than startLine (" + startLine + ")");
        }

        if (evidenceSnippet == null || evidenceSnippet.isBlank()) {
            throw new IllegalArgumentException("evidenceSnippet must not be null or blank");
        }

        if (reasoningSummary == null || reasoningSummary.isBlank()) {
            throw new IllegalArgumentException("reasoningSummary must not be null or blank");
        }

        if (suggestedRemediation == null || suggestedRemediation.isBlank()) {
            throw new IllegalArgumentException("suggestedRemediation must not be null or blank");
        }

        if (verificationStatus == null) {
            verificationStatus = VerificationStatus.UNVERIFIED;
        }
    }

    private static void validateSafeRelativePath(String path) {
        String normalized = path.replace('\\', '/').trim();
        if (normalized.startsWith("/") || (normalized.length() >= 2 && Character.isLetter(normalized.charAt(0)) && normalized.charAt(1) == ':')) {
            throw new IllegalArgumentException("filePath must be a repository-relative path, not absolute: " + path);
        }
        for (String segment : normalized.split("/")) {
            if ("..".equals(segment)) {
                throw new IllegalArgumentException("filePath must not contain path traversal ('..'): " + path);
            }
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private UUID id;
        private UUID executionId;
        private AgentType agentType;
        private String title;
        private String description;
        private FindingSeverity severity;
        private double confidence;
        private String filePath;
        private int startLine;
        private int endLine;
        private String evidenceSnippet;
        private String reasoningSummary;
        private String suggestedRemediation;
        private VerificationStatus verificationStatus = VerificationStatus.UNVERIFIED;

        public Builder id(UUID id) {
            this.id = id;
            return this;
        }

        public Builder executionId(UUID executionId) {
            this.executionId = executionId;
            return this;
        }

        public Builder agentType(AgentType agentType) {
            this.agentType = agentType;
            return this;
        }

        public Builder title(String title) {
            this.title = title;
            return this;
        }

        public Builder description(String description) {
            this.description = description;
            return this;
        }

        public Builder severity(FindingSeverity severity) {
            this.severity = severity;
            return this;
        }

        public Builder confidence(double confidence) {
            this.confidence = confidence;
            return this;
        }

        public Builder filePath(String filePath) {
            this.filePath = filePath;
            return this;
        }

        public Builder lineRange(int startLine, int endLine) {
            this.startLine = startLine;
            this.endLine = endLine;
            return this;
        }

        public Builder evidenceSnippet(String evidenceSnippet) {
            this.evidenceSnippet = evidenceSnippet;
            return this;
        }

        public Builder reasoningSummary(String reasoningSummary) {
            this.reasoningSummary = reasoningSummary;
            return this;
        }

        public Builder suggestedRemediation(String suggestedRemediation) {
            this.suggestedRemediation = suggestedRemediation;
            return this;
        }

        public Builder verificationStatus(VerificationStatus verificationStatus) {
            this.verificationStatus = verificationStatus;
            return this;
        }

        public ReviewFinding build() {
            return new ReviewFinding(
                    id != null ? id : UUID.randomUUID(),
                    executionId,
                    agentType,
                    title,
                    description,
                    severity,
                    confidence,
                    filePath,
                    startLine,
                    endLine,
                    evidenceSnippet,
                    reasoningSummary,
                    suggestedRemediation,
                    verificationStatus
            );
        }
    }
}
