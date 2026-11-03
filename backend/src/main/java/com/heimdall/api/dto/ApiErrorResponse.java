package com.heimdall.api.dto;

import com.heimdall.common.ApiErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Single error contract for every API failure, including failures raised inside the security
 * filter chain (401/403). The frontend relies on {@code error}, {@code message} and
 * {@code fieldErrors} (field name to human readable message).
 */
public record ApiErrorResponse(
        ApiErrorCode error,
        String message,
        String path,
        Instant timestamp,
        List<String> details,
        Map<String, String> fieldErrors
) {
    public static ApiErrorResponse of(ApiErrorCode error, String message, String path, List<String> details) {
        return new ApiErrorResponse(error, message, path, Instant.now(), details, Map.of());
    }

    public static ApiErrorResponse ofFields(ApiErrorCode error, String message, String path,
                                            Map<String, String> fieldErrors) {
        return new ApiErrorResponse(error, message, path, Instant.now(), List.of(), fieldErrors);
    }
}
