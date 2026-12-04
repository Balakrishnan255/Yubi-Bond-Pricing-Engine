package com.bondx.exception;

import java.time.Instant;
import java.util.Map;

/**
 * Standardized error payload returned by {@link GlobalExceptionHandler}.
 */
public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        Map<String, String> fieldErrors
) {
}
