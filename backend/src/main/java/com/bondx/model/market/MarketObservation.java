package com.bondx.model.market;

import com.bondx.validation.DomainInvariants;

import java.time.LocalDate;

/**
 * Market observation pairing a {@link MarketData} quote with an optional maturity date
 * and tenor code for term-structure construction.
 */
public record MarketObservation(
        MarketData marketData,
        LocalDate maturityDate,
        String tenor
) {
    public MarketObservation {
        marketData = DomainInvariants.requireNonNull(marketData, "marketData");
        tenor = DomainInvariants.requireNonBlankIfPresent(tenor, "tenor");
        if (maturityDate != null) {
            DomainInvariants.requireAfter(
                    maturityDate,
                    marketData.observationDate(),
                    "maturityDate",
                    "observationDate"
            );
        }
    }

    /**
     * Converts this observation to a {@link YieldCurvePoint}.
     * Requires {@code maturityDate} to be present.
     */
    public YieldCurvePoint toYieldCurvePoint() {
        DomainInvariants.requireNonNull(maturityDate, "maturityDate");
        return new YieldCurvePoint(maturityDate, marketData.yield());
    }
}
