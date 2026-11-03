package com.heimdall.api;

import com.heimdall.api.dto.ApiErrorResponse;
import com.heimdall.common.ApiErrorCode;
import com.heimdall.service.github.GitHubApiException;
import com.heimdall.service.github.GitHubRateLimitException;
import com.heimdall.service.github.MalformedPayloadException;
import com.heimdall.service.github.WebhookSignatureException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(WebhookSignatureException.class)
    public ResponseEntity<ApiErrorResponse> handleWebhookSignature(WebhookSignatureException ex, HttpServletRequest request) {
        log.warn("Webhook signature validation failed on {}: {}", request.getRequestURI(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiErrorResponse.of(
                ApiErrorCode.UNAUTHORIZED,
                ex.getMessage(),
                request.getRequestURI(),
                List.of()
        ));
    }

    @ExceptionHandler(MalformedPayloadException.class)
    public ResponseEntity<ApiErrorResponse> handleMalformedPayload(MalformedPayloadException ex, HttpServletRequest request) {
        log.warn("Malformed webhook payload on {}: {}", request.getRequestURI(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ApiErrorResponse.of(
                ApiErrorCode.BAD_REQUEST,
                ex.getMessage(),
                request.getRequestURI(),
                List.of()
        ));
    }

    @ExceptionHandler(GitHubRateLimitException.class)
    public ResponseEntity<ApiErrorResponse> handleGitHubRateLimit(GitHubRateLimitException ex, HttpServletRequest request) {
        log.warn("GitHub rate limit encountered on {}: {}", request.getRequestURI(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(ApiErrorResponse.of(
                ApiErrorCode.TOO_MANY_REQUESTS,
                "GitHub API rate limit exceeded. Reset at " + ex.getResetTimestampEpochSeconds(),
                request.getRequestURI(),
                List.of()
        ));
    }

    @ExceptionHandler(GitHubApiException.class)
    public ResponseEntity<ApiErrorResponse> handleGitHubApi(GitHubApiException ex, HttpServletRequest request) {
        log.error("GitHub API communication failure on {}: {}", request.getRequestURI(), ex.getMessage());
        HttpStatus status = ex.getStatusCode() == 404 ? HttpStatus.NOT_FOUND : HttpStatus.BAD_GATEWAY;
        return ResponseEntity.status(status).body(ApiErrorResponse.of(
                ApiErrorCode.SERVICE_UNAVAILABLE,
                ex.getMessage(),
                request.getRequestURI(),
                List.of()
        ));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleBodyValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(error -> fieldErrors.putIfAbsent(error.getField(), messageOf(error.getDefaultMessage())));
        ex.getBindingResult().getGlobalErrors()
                .forEach(error -> fieldErrors.putIfAbsent("_form", messageOf(error.getDefaultMessage())));
        log.warn("Request body validation failed on {} fields={}", request.getRequestURI(), fieldErrors.keySet());
        return validationResponse(request, fieldErrors);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodValidation(HandlerMethodValidationException ex, HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getParameterValidationResults().forEach(result -> {
            String name = result.getMethodParameter().getParameterName();
            String key = name != null ? name : "parameter" + result.getMethodParameter().getParameterIndex();
            result.getResolvableErrors().stream().findFirst()
                    .map(MessageSourceResolvable::getDefaultMessage)
                    .ifPresent(message -> fieldErrors.putIfAbsent(key, messageOf(message)));
        });
        log.warn("Parameter validation failed on {} fields={}", request.getRequestURI(), fieldErrors.keySet());
        return validationResponse(request, fieldErrors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        ex.getConstraintViolations().forEach(violation -> {
            String path = violation.getPropertyPath().toString();
            String key = path.contains(".") ? path.substring(path.lastIndexOf('.') + 1) : path;
            fieldErrors.putIfAbsent(key, messageOf(violation.getMessage()));
        });
        log.warn("Constraint violation on {} fields={}", request.getRequestURI(), fieldErrors.keySet());
        return validationResponse(request, fieldErrors);
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiErrorResponse> handleBadParameter(Exception ex, HttpServletRequest request) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        if (ex instanceof MissingServletRequestParameterException missing) {
            fieldErrors.put(missing.getParameterName(), "This parameter is required");
        } else if (ex instanceof MethodArgumentTypeMismatchException mismatch) {
            fieldErrors.put(mismatch.getName(), "Invalid value");
        }
        log.warn("Bad request parameter on {}: {}", request.getRequestURI(), fieldErrors.keySet());
        return validationResponse(request, fieldErrors);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex, HttpServletRequest request) {
        log.warn("Unreadable request body on {}", request.getRequestURI());
        return ResponseEntity.badRequest().body(ApiErrorResponse.of(
                ApiErrorCode.BAD_REQUEST,
                "The request body is missing or is not valid JSON",
                request.getRequestURI(),
                List.of()));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).body(ApiErrorResponse.of(
                ApiErrorCode.BAD_REQUEST, "HTTP method not supported for this endpoint", request.getRequestURI(), List.of()));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ApiErrorResponse> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).body(ApiErrorResponse.of(
                ApiErrorCode.BAD_REQUEST, "Content type not supported; send application/json", request.getRequestURI(), List.of()));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiErrorResponse.of(
                ApiErrorCode.NOT_FOUND, "Requested resource was not found", request.getRequestURI(), List.of()));
    }

    private ResponseEntity<ApiErrorResponse> validationResponse(HttpServletRequest request, Map<String, String> fieldErrors) {
        return ResponseEntity.badRequest().body(ApiErrorResponse.ofFields(
                ApiErrorCode.VALIDATION_FAILED,
                "Please correct the highlighted fields",
                request.getRequestURI(),
                fieldErrors));
    }

    private static String messageOf(String message) {
        return message == null || message.isBlank() ? "Invalid value" : message;
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDenied(org.springframework.security.access.AccessDeniedException ex, HttpServletRequest request) {
        log.warn("Access denied on {}: {}", request.getRequestURI(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiErrorResponse.of(
                ApiErrorCode.FORBIDDEN,
                ex.getMessage() != null ? ex.getMessage() : "Access denied to requested repository or resource",
                request.getRequestURI(),
                List.of()
        ));
    }

    @ExceptionHandler(org.springframework.security.core.AuthenticationException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthentication(org.springframework.security.core.AuthenticationException ex, HttpServletRequest request) {
        log.warn("Authentication required on {}: {}", request.getRequestURI(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(ApiErrorResponse.of(
                ApiErrorCode.UNAUTHORIZED,
                ex.getMessage() != null ? ex.getMessage() : "Authentication required",
                request.getRequestURI(),
                List.of()
        ));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(NoSuchElementException ex, HttpServletRequest request) {
        log.warn("Resource not found on {}: {}", request.getRequestURI(), ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiErrorResponse.of(
                ApiErrorCode.NOT_FOUND,
                "Requested resource was not found",
                request.getRequestURI(),
                List.of()
        ));
    }

    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatus(org.springframework.web.server.ResponseStatusException ex, HttpServletRequest request) {
        log.warn("Response status exception on {}: {} {}", request.getRequestURI(), ex.getStatusCode(), ex.getReason());
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        ApiErrorCode code = switch (status) {
            case BAD_REQUEST -> ApiErrorCode.BAD_REQUEST;
            case UNAUTHORIZED -> ApiErrorCode.UNAUTHORIZED;
            case FORBIDDEN -> ApiErrorCode.FORBIDDEN;
            case NOT_FOUND -> ApiErrorCode.NOT_FOUND;
            case CONFLICT -> ApiErrorCode.CONFLICT;
            case TOO_MANY_REQUESTS -> ApiErrorCode.TOO_MANY_REQUESTS;
            case SERVICE_UNAVAILABLE, BAD_GATEWAY, GATEWAY_TIMEOUT -> ApiErrorCode.SERVICE_UNAVAILABLE;
            default -> status.is4xxClientError() ? ApiErrorCode.BAD_REQUEST : ApiErrorCode.INTERNAL_ERROR;
        };
        return ResponseEntity.status(status).body(ApiErrorResponse.of(
                code,
                ex.getReason() != null ? ex.getReason() : ex.getMessage(),
                request.getRequestURI(),
                List.of()
        ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error on {}", request.getRequestURI(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiErrorResponse.of(
                ApiErrorCode.INTERNAL_ERROR,
                "An unexpected error occurred",
                request.getRequestURI(),
                List.of()
        ));
    }
}
