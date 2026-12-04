package com.bondx.api.dto.sensitivity;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Response DTO exposing Macaulay duration, modified duration, DV01, convexity,
 * and precision/sign-convention metadata.
 */
public record YieldSensitivityResponse(
        String bondId,
        LocalDate valuationDate,
        String currency,
        BigDecimal valuationYield,
        CompoundingConvention compoundingConvention,
        DayCountConvention discountDayCountConvention,
        BigDecimal macaulayDuration,
        BigDecimal modifiedDuration,
        BigDecimal dv01,
        BigDecimal convexity,
        BigDecimal unroundedDirtyPrice,
        int futureCashFlowCount,
        String dv01SignConvention
) {
}
