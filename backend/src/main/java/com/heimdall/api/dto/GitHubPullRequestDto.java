package com.heimdall.api.dto;

import java.time.Instant;

public record GitHubPullRequestDto(
        long id,
        int number,
        String title,
        String state,
        String authorLogin,
        String htmlUrl,
        String baseRef,
        String headRef,
        String headSha,
        Instant updatedAt,
        int additions,
        int deletions,
        int changedFiles
) {}
