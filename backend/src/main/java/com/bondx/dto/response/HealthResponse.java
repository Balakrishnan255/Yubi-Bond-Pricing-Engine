package com.bondx.dto.response;

/**
 * Health check response payload returned by the backend readiness endpoint.
 */
public record HealthResponse(
        String status,
        String application
) {
}
