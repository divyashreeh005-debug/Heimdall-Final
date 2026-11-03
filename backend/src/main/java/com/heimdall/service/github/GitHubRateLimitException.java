package com.heimdall.service.github;

public class GitHubRateLimitException extends GitHubApiException {
    private final long resetTimestampEpochSeconds;

    public GitHubRateLimitException(String message, long resetTimestampEpochSeconds) {
        super(message, 429);
        this.resetTimestampEpochSeconds = resetTimestampEpochSeconds;
    }

    public long getResetTimestampEpochSeconds() {
        return resetTimestampEpochSeconds;
    }
}
