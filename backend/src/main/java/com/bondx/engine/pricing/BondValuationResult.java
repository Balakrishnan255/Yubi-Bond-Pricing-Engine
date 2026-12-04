package com.bondx.engine.pricing;

import com.bondx.model.bond.PricingResult;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;

/**
 * Complete immutable bond valuation output combining the rounded {@link PricingResult}
 * with the {@link PricingTrace} and market valuation metadata.
 */
public record BondValuationResult(
        PricingResult pricingResult,
        BigDecimal marketYield,
        int futureCashFlowCount,
        PricingTrace trace
) {
    public BondValuationResult {
        pricingResult = DomainInvariants.requireNonNull(pricingResult, "pricingResult");
        marketYield = DomainInvariants.requireNonNull(marketYield, "marketYield");
        trace = DomainInvariants.requireNonNull(trace, "trace");
        if (futureCashFlowCount < 0 || futureCashFlowCount != trace.entries().size()) {
            throw new DomainValidationException(
                    "futureCashFlowCount must equal trace.entries().size()"
            );
        }
    }

    public String bondId() {
        return pricingResult.bondId();
    }

    public LocalDate valuationDate() {
        return pricingResult.valuationDate();
    }

    public Currency currency() {
        return pricingResult.currency();
    }

    public BigDecimal dirtyPrice() {
        return pricingResult.dirtyPrice();
    }

    public BigDecimal accruedInterest() {
        return pricingResult.accruedInterest();
    }

    public BigDecimal cleanPrice() {
        return pricingResult.cleanPrice();
    }
}
