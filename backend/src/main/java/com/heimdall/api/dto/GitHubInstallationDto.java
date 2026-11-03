package com.heimdall.api.dto;

public record GitHubInstallationDto(
        long id,
        String accountLogin,
        String accountType,
        String targetType,
        String repositorySelection
) {}
