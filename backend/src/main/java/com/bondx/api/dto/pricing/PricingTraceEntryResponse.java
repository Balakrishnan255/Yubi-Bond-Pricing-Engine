package com.bondx.api.dto.pricing;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Response DTO representing a single discounted future cash-flow row in a pricing trace.
 */
public record PricingTraceEntryResponse(
        LocalDate accrualStartDate,
        LocalDate accrualEndDate,
        LocalDate paymentDate,
        BigDecimal couponAmount,
        BigDecimal principalAmount,
        BigDecimal totalCashFlow,
        BigDecimal yearFraction,
        BigDecimal discountFactor,
        BigDecimal presentValue
) {
}
