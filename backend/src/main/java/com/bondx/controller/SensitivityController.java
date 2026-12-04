package com.bondx.controller;

import com.bondx.api.dto.sensitivity.YieldSensitivityRequest;
import com.bondx.api.dto.sensitivity.YieldSensitivityResponse;
import com.bondx.application.sensitivity.SensitivityApplicationService;
import com.bondx.validation.DomainInvariants;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing yield sensitivity analytics under {@code /api/v1/analytics/sensitivity}.
 */
@RestController
@RequestMapping("/api/v1/analytics/sensitivity")
public class SensitivityController {

    private final SensitivityApplicationService sensitivityService;

    public SensitivityController(SensitivityApplicationService sensitivityService) {
        this.sensitivityService = DomainInvariants.requireNonNull(sensitivityService, "sensitivityService");
    }

    /**
     * Calculates Macaulay duration, modified duration, DV01, and convexity for a bond valuation input.
     */
    @PostMapping
    public ResponseEntity<YieldSensitivityResponse> calculateSensitivity(
            @Valid @RequestBody YieldSensitivityRequest request) {
        return ResponseEntity.ok(sensitivityService.analyzeSensitivity(request));
    }
}
