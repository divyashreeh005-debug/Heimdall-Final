package com.heimdall.service.github;

public record WebhookEventDto(
        String action,
        RepoInfo repo,
        PullRequestInfo pullRequest,
        Long installationId
) {
    public record RepoInfo(
            long id,
            String owner,
            String name,
            String fullName,
            String defaultBranch
    ) {}

    public record PullRequestInfo(
            long id,
            int number,
            String title,
            String authorLogin,
            String baseRef,
            String baseSha,
            String headRef,
            String headSha,
            String state,
            String htmlUrl
    ) {}
}
