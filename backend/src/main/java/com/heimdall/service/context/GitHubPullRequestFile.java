package com.heimdall.service.context;

import com.heimdall.common.ChangeType;

public record GitHubPullRequestFile(
        String sha,
        String filename,
        String previousFilename,
        String status,
        int additions,
        int deletions,
        int changes,
        String patch,
        String rawUrl,
        String contentsUrl
) {
    public ChangeType getChangeType() {
        return ChangeType.fromGitHubStatus(status);
    }
}
