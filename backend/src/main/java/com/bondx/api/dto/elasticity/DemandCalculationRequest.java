package com.bondx.api.dto.elasticity;

import com.bondx.api.dto.pricing.BondValuationRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Request DTO for constant-elasticity demand calculation ({@code Q = Q0 * (P / P0)^E}).
 * <p>
 * Supply either an explicit {@code proposedPrice} or a {@code valuationRequest} whose calculated
 * dirty price serves as {@code P} via {@code BondValuationDemandAdapter}.
 * {@code elasticityCoefficient} must be strictly negative for downward-sloping demand.
 */
public record DemandCalculationRequest(
        @DecimalMin(value = "0.0", inclusive = false, message = "proposedPrice must be strictly positive")
        BigDecimal proposedPrice,

        @Valid
        BondValuationRequest valuationRequest,

        @NotNull(message = "referencePrice is required")
        @DecimalMin(value = "0.0", inclusive = false, message = "referencePrice must be strictly positive")
        BigDecimal referencePrice,

        @NotNull(message = "referenceDemandQuantity is required")
        @DecimalMin(value = "0.0", inclusive = false, message = "referenceDemandQuantity must be strictly positive")
        BigDecimal referenceDemandQuantity,

        @NotNull(message = "elasticityCoefficient is required")
        @DecimalMax(value = "0.0", inclusive = false, message = "elasticityCoefficient must be strictly negative")
        BigDecimal elasticityCoefficient
) {
}
