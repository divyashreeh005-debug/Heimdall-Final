package com.heimdall.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public class AuthDtos {

    /** Requires a dot in the domain; Bean Validation's @Email alone accepts "user@localhost". */
    public static final String EMAIL_PATTERN = "^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$";

    public record RegisterRequest(
            @NotBlank(message = "Email is required")
            @Size(max = 254, message = "Email must be at most 254 characters")
            @Email(message = "Must be a valid email address")
            @Pattern(regexp = EMAIL_PATTERN, message = "Must be a valid email address")
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
            String password,

            @NotBlank(message = "Full name is required")
            @Size(max = 100, message = "Full name must be at most 100 characters")
            @Pattern(regexp = "^[^\\p{Cntrl}<>]*$", message = "Full name contains invalid characters")
            String fullName
    ) {}

    public record LoginRequest(
            @NotBlank(message = "Email is required")
            @Size(max = 254, message = "Email must be at most 254 characters")
            @Email(message = "Must be a valid email address")
            String email,

            @NotBlank(message = "Password is required")
            @Size(max = 128, message = "Password is too long")
            String password
    ) {}

    public record AuthResponse(
            String userId,
            String email,
            String fullName,
            String role,
            int connectedInstallationsCount
    ) {}

    public record CurrentUserResponse(
            String userId,
            String email,
            String fullName,
            String role,
            int connectedInstallationsCount
    ) {}

    public record ConnectGitHubResponse(
            String installUrl,
            String state
    ) {}

    public record InstallationCallbackRequest(
            @Positive(message = "Installation ID must be positive")
            long installationId,

            @NotBlank(message = "State is required")
            @Size(max = 256, message = "State is too long")
            String state,

            @NotBlank(message = "Authorization code is required")
            @Size(max = 256, message = "Authorization code is too long")
            String code
    ) {}

    public record UserInstallationDto(
            String id,
            long installationId,
            String accountLogin,
            String accountType,
            String targetType,
            String repositorySelection,
            String createdAt
    ) {}
}
