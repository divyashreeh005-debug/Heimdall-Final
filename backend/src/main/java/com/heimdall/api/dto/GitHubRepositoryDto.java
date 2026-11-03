package com.heimdall.api.dto;

public record GitHubRepositoryDto(
        long id,
        String name,
        String fullName,
        String ownerLogin,
        String description,
        String htmlUrl,
        String defaultBranch,
        boolean privateRepository,
        boolean fork
) {}
