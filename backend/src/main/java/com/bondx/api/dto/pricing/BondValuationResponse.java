package com.bondx.api.dto.pricing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Response DTO containing currency-rounded bond valuation outputs and detailed trace metadata.
 */
public record BondValuationResponse(
        UUID valuationRecordId,
        String bondId,
        LocalDate valuationDate,
        String currency,
        BigDecimal cleanPrice,
        BigDecimal dirtyPrice,
        BigDecimal accruedInterest,
        BigDecimal marketYield,
        int futureCashFlowCount,
        PricingTraceResponse trace
) {
}
