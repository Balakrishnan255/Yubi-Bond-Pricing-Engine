package com.bondx.controller;

import com.bondx.dto.response.HealthResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes application availability status for startup and readiness checks.
 */
@RestController
public class HealthController {

    private final String applicationName;

    public HealthController(@Value("${spring.application.name:bond-pricing-engine}") String applicationName) {
        this.applicationName = applicationName;
    }

    /**
     * Returns basic service availability metadata.
     */
    @GetMapping({"/api/v1/health", "/api/health"})
    public ResponseEntity<HealthResponse> health() {
        return ResponseEntity.ok(new HealthResponse("UP", applicationName));
    }
}
