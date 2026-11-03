package com.heimdall.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.api.dto.ApiErrorResponse;
import com.heimdall.common.ApiErrorCode;
import com.heimdall.config.HeimdallProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

/**
 * Errors raised by the Spring Security filter chain never reach {@code @RestControllerAdvice},
 * so they are rendered here using the same {@link ApiErrorResponse} contract as controller errors.
 */
@Component
public class SecurityErrorHandlers {

    /** Browser redirect target used by GitHub after an installation. It is a navigation, not an XHR. */
    public static final String GITHUB_CALLBACK_PATH = "/api/v1/auth/github/callback";

    private final ObjectMapper objectMapper;
    private final HeimdallProperties properties;

    public SecurityErrorHandlers(ObjectMapper objectMapper, HeimdallProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public AuthenticationEntryPoint authenticationEntryPoint() {
        return (request, response, ex) -> {
            if (isGitHubBrowserCallback(request)) {
                // A person landed here from github.com without a valid session: send them to the
                // sign-in page instead of showing raw JSON in the browser.
                response.sendRedirect(frontendBase() + "/login?reason=session_expired&next="
                        + URLEncoder.encode("/github", StandardCharsets.UTF_8));
                return;
            }
            write(response, HttpStatus.UNAUTHORIZED, ApiErrorResponse.of(
                    ApiErrorCode.UNAUTHORIZED, "Authentication required.", request.getRequestURI(), List.of()));
        };
    }

    public AccessDeniedHandler accessDeniedHandler() {
        return (request, response, denied) -> {
            if (denied instanceof CsrfException) {
                write(response, HttpStatus.FORBIDDEN, ApiErrorResponse.of(
                        ApiErrorCode.CSRF_INVALID,
                        "Your security token is missing or has expired. Please try again.",
                        request.getRequestURI(), List.of()));
                return;
            }
            write(response, HttpStatus.FORBIDDEN, ApiErrorResponse.of(
                    ApiErrorCode.FORBIDDEN, "Access denied.", request.getRequestURI(), List.of()));
        };
    }

    private boolean isGitHubBrowserCallback(HttpServletRequest request) {
        return "GET".equalsIgnoreCase(request.getMethod())
                && GITHUB_CALLBACK_PATH.equals(request.getRequestURI());
    }

    private String frontendBase() {
        String frontend = properties.getFrontendUrl();
        if (frontend == null || frontend.isBlank()) {
            frontend = "http://localhost:5173";
        }
        return frontend.replaceAll("/+$", "");
    }

    private void write(HttpServletResponse response, HttpStatus status, ApiErrorResponse body) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), body);
    }
}
