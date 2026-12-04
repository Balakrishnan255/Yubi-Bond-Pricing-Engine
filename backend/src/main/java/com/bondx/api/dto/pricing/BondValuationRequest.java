package com.bondx.api.dto.pricing;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Request DTO to value a catalog bond identified by {@code bondId}.
 * <p>
 * {@code marketYield} follows BondX's decimal fraction convention (e.g., {@code 0.06} for 6%;
 * negative yields permitted). Provide either {@code marketYield} directly or
 * {@code snapshotId} + {@code marketDataReference}.
 */
public record BondValuationRequest(
        @NotBlank(message = "bondId must not be blank")
        @Size(max = 64, message = "bondId must not exceed 64 characters")
        String bondId,

        @NotNull(message = "valuationDate is required")
        LocalDate valuationDate,

        BigDecimal marketYield,

        @Size(max = 128, message = "snapshotId must not exceed 128 characters")
        String snapshotId,

        @Size(max = 128, message = "marketDataReference must not exceed 128 characters")
        String marketDataReference,

        @NotNull(message = "dayCountConvention is required")
        DayCountConvention dayCountConvention,

        @NotNull(message = "compoundingConvention is required")
        CompoundingConvention compoundingConvention,

        boolean persistRecord
) {
}
