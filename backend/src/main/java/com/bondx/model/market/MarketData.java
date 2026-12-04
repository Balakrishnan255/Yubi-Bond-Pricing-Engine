package com.bondx.model.market;

import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;

/**
 * Market yield observation for a given date and currency.
 * Negative yields are explicitly permitted to reflect negative-rate regimes.
 */
public record MarketData(
        String observationId,
        LocalDate observationDate,
        BigDecimal yield,
        Currency currency,
        String instrumentReference
) {
    public MarketData {
        observationId = DomainInvariants.requireNonBlank(observationId, "observationId");
        observationDate = DomainInvariants.requireNonNull(observationDate, "observationDate");
        yield = DomainInvariants.requireNonNull(yield, "yield");
        currency = DomainInvariants.requireNonNull(currency, "currency");
        instrumentReference = DomainInvariants.requireNonBlankIfPresent(
                instrumentReference, "instrumentReference"
        );
    }
}
