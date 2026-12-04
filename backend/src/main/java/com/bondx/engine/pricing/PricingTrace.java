package com.bondx.engine.pricing;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;

/**
 * Immutable valuation trace explaining every discounted cash flow and unrounded subtotal
 * produced during bond pricing.
 */
public record PricingTrace(
        String bondId,
        LocalDate valuationDate,
        BigDecimal marketYield,
        Currency currency,
        DayCountConvention discountDayCountConvention,
        CompoundingConvention compoundingConvention,
        List<PricingTraceEntry> entries,
        BigDecimal unroundedDirtyPrice,
        BigDecimal unroundedAccruedInterest,
        BigDecimal unroundedCleanPrice
) {
    public PricingTrace {
        bondId = DomainInvariants.requireNonBlank(bondId, "bondId");
        valuationDate = DomainInvariants.requireNonNull(valuationDate, "valuationDate");
        marketYield = DomainInvariants.requireNonNull(marketYield, "marketYield");
        currency = DomainInvariants.requireNonNull(currency, "currency");
        discountDayCountConvention = DomainInvariants.requireNonNull(
                discountDayCountConvention, "discountDayCountConvention"
        );
        compoundingConvention = DomainInvariants.requireNonNull(
                compoundingConvention, "compoundingConvention"
        );
        DomainInvariants.requireNonNull(entries, "entries");
        entries = List.copyOf(entries);
        unroundedDirtyPrice = DomainInvariants.requireNonNegative(unroundedDirtyPrice, "unroundedDirtyPrice");
        unroundedAccruedInterest = DomainInvariants.requireNonNegative(
                unroundedAccruedInterest, "unroundedAccruedInterest"
        );
        unroundedCleanPrice = DomainInvariants.requireNonNull(unroundedCleanPrice, "unroundedCleanPrice");
    }
}
