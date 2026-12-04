package com.bondx.api.dto.sensitivity;

import com.bondx.api.dto.pricing.BondValuationRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * Request DTO for analytical yield sensitivity computation based on a bond valuation input.
 */
public record YieldSensitivityRequest(
        @NotNull(message = "valuationRequest is required")
        @Valid
        BondValuationRequest valuationRequest
) {
}
