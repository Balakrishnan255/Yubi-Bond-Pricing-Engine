package com.bondx.api.dto.batch;

import com.bondx.api.dto.pricing.BondValuationRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request DTO representing a single correlated item within a {@link BatchValuationRequest}.
 */
public record BatchValuationItemRequest(
        @NotBlank(message = "correlationId must not be blank")
        @Size(max = 128, message = "correlationId must not exceed 128 characters")
        String correlationId,

        @NotNull(message = "valuationRequest is required")
        @Valid
        BondValuationRequest valuationRequest
) {
}
