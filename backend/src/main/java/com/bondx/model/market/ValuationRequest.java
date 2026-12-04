package com.bondx.model.market;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Domain input capturing the parameters needed to value a bond on a specific date.
 * Requires either an explicit {@code marketYield} (which may be negative) or a
 * {@code marketDataReference}.
 */
public record ValuationRequest(
        String bondId,
        LocalDate valuationDate,
        BigDecimal marketYield,
        String marketDataReference,
        DayCountConvention dayCountConvention,
        CompoundingConvention compoundingConvention
) {
    public ValuationRequest {
        bondId = DomainInvariants.requireNonBlank(bondId, "bondId");
        valuationDate = DomainInvariants.requireNonNull(valuationDate, "valuationDate");
        marketDataReference = DomainInvariants.requireNonBlankIfPresent(
                marketDataReference, "marketDataReference"
        );
        dayCountConvention = DomainInvariants.requireNonNull(dayCountConvention, "dayCountConvention");
        compoundingConvention = DomainInvariants.requireNonNull(
                compoundingConvention, "compoundingConvention"
        );

        if (marketYield == null && marketDataReference == null) {
            throw new DomainValidationException(
                    "Either marketYield or marketDataReference must be provided"
            );
        }
    }
}
