package com.bondx.engine.sensitivity;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;

/**
 * Immutable yield-sensitivity analytics result containing rounded output metrics alongside
 * valuation context and unrounded calculation metadata.
 */
public record YieldSensitivityResult(
        String bondId,
        LocalDate valuationDate,
        Currency currency,
        BigDecimal valuationYield,
        CompoundingConvention compoundingConvention,
        DayCountConvention discountDayCountConvention,
        BigDecimal macaulayDuration,
        BigDecimal modifiedDuration,
        BigDecimal dv01,
        BigDecimal convexity,
        YieldSensitivityMetadata metadata
) {
    public YieldSensitivityResult {
        bondId = DomainInvariants.requireNonBlank(bondId, "bondId");
        valuationDate = DomainInvariants.requireNonNull(valuationDate, "valuationDate");
        currency = DomainInvariants.requireNonNull(currency, "currency");
        valuationYield = DomainInvariants.requireNonNull(valuationYield, "valuationYield");
        compoundingConvention = DomainInvariants.requireNonNull(compoundingConvention, "compoundingConvention");
        discountDayCountConvention = DomainInvariants.requireNonNull(
                discountDayCountConvention, "discountDayCountConvention"
        );
        macaulayDuration = DomainInvariants.requireNonNull(macaulayDuration, "macaulayDuration");
        modifiedDuration = DomainInvariants.requireNonNull(modifiedDuration, "modifiedDuration");
        dv01 = DomainInvariants.requireNonNull(dv01, "dv01");
        convexity = DomainInvariants.requireNonNull(convexity, "convexity");
        metadata = DomainInvariants.requireNonNull(metadata, "metadata");
    }
}
