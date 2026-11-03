package com.heimdall.api.dto;

public record GitHubPullRequestFileDto(
        String filename,
        String previousFilename,
        String status,
        int additions,
        int deletions,
        int changes,
        String sha,
        String patch
) {}
