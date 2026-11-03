package com.heimdall.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Client identifies the resource and selection only; all PR metadata is fetched from GitHub. */
public record TriggerReviewRequest(
        @NotNull(message = "Installation ID is required")
        @Positive(message = "Installation ID must be positive")
        Long installationId,

        @NotBlank(message = "Owner is required")
        @Pattern(regexp = "^[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})$", message = "Owner is not a valid GitHub account name")
        String owner,

        @NotBlank(message = "Repository name is required")
        @Pattern(regexp = "^[A-Za-z0-9._-]{1,100}$", message = "Repository is not a valid GitHub repository name")
        String repo,

        @NotNull(message = "Pull request number is required")
        @Positive(message = "Pull request number must be positive")
        Integer prNumber,

        @NotEmpty(message = "Select at least one changed file")
        @Size(max = 300, message = "At most 300 files can be reviewed at once")
        List<@NotBlank(message = "File path must not be blank")
             @Size(max = 1024, message = "File path is too long") String> selectedFiles
) {}
