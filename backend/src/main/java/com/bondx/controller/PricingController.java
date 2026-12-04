package com.bondx.controller;

import com.bondx.api.dto.pricing.BondValuationRequest;
import com.bondx.api.dto.pricing.BondValuationResponse;
import com.bondx.application.pricing.PricingApplicationService;
import com.bondx.validation.DomainInvariants;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller exposing single-bond valuation endpoints under {@code /api/v1/pricing}.
 */
@RestController
@RequestMapping("/api/v1/pricing")
public class PricingController {

    private final PricingApplicationService pricingService;

    public PricingController(PricingApplicationService pricingService) {
        this.pricingService = DomainInvariants.requireNonNull(pricingService, "pricingService");
    }

    /**
     * Evaluates a catalog bond's clean price, accrued interest, dirty price, and pricing trace.
     */
    @PostMapping("/valuate")
    public ResponseEntity<BondValuationResponse> valuate(@Valid @RequestBody BondValuationRequest request) {
        return ResponseEntity.ok(pricingService.priceBond(request));
    }
}
