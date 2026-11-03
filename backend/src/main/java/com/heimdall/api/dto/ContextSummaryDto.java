package com.heimdall.api.dto;

public record ContextSummaryDto(
        int totalFilesChanged,
        int retrievedFilesCount,
        long totalContextBytes,
        boolean truncated,
        String truncationReason
) {
}
