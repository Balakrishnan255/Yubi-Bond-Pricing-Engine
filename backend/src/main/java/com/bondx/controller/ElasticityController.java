package com.bondx.controller;

import com.bondx.api.dto.elasticity.DemandCalculationRequest;
import com.bondx.api.dto.elasticity.DemandCalculationResponse;
import com.bondx.application.elasticity.ElasticityApplicationService;
import com.bondx.validation.DomainInvariants;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing constant-elasticity demand analytics under {@code /api/v1/analytics/elasticity}.
 */
@RestController
@RequestMapping("/api/v1/analytics/elasticity")
public class ElasticityController {

    private final ElasticityApplicationService elasticityService;

    public ElasticityController(ElasticityApplicationService elasticityService) {
        this.elasticityService = DomainInvariants.requireNonNull(elasticityService, "elasticityService");
    }

    /**
     * Estimates constant-elasticity demand from either an explicit price or a bond valuation dirty price.
     */
    @PostMapping
    public ResponseEntity<DemandCalculationResponse> calculateDemand(
            @Valid @RequestBody DemandCalculationRequest request) {
        return ResponseEntity.ok(elasticityService.calculateDemand(request));
    }
}
