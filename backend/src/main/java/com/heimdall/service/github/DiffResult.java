package com.heimdall.service.github;

public record DiffResult(
        String content,
        int sizeBytes,
        boolean truncated
) {
}
