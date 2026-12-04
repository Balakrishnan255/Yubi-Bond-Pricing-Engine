package com.bondx.model.bond;

import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;

/**
 * Immutable output model representing a bond valuation result.
 * Populated by future pricing engine phases.
 */
public record PricingResult(
        String bondId,
        LocalDate valuationDate,
        BigDecimal cleanPrice,
        BigDecimal dirtyPrice,
        BigDecimal accruedInterest,
        Currency currency
) {
    public PricingResult {
        bondId = DomainInvariants.requireNonBlank(bondId, "bondId");
        valuationDate = DomainInvariants.requireNonNull(valuationDate, "valuationDate");
        cleanPrice = DomainInvariants.requireNonNegative(cleanPrice, "cleanPrice");
        dirtyPrice = DomainInvariants.requireNonNegative(dirtyPrice, "dirtyPrice");
        accruedInterest = DomainInvariants.requireNonNegative(accruedInterest, "accruedInterest");
        currency = DomainInvariants.requireNonNull(currency, "currency");

        if (dirtyPrice.compareTo(cleanPrice) < 0) {
            throw new DomainValidationException("dirtyPrice must not be less than cleanPrice");
        }
    }
}
