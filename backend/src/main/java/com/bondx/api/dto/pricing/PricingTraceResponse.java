package com.bondx.api.dto.pricing;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Response DTO exposing detailed cash-flow discounting breakdown and unrounded pricing subtotals.
 */
public record PricingTraceResponse(
        String bondId,
        LocalDate valuationDate,
        BigDecimal marketYield,
        String currency,
        DayCountConvention discountDayCountConvention,
        CompoundingConvention compoundingConvention,
        List<PricingTraceEntryResponse> entries,
        BigDecimal unroundedDirtyPrice,
        BigDecimal unroundedAccruedInterest,
        BigDecimal unroundedCleanPrice
) {
}
