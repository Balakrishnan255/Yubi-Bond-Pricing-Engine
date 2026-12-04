package com.bondx.api.dto.market;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Response DTO for a single validated market yield observation.
 * {@code yield} is expressed as a signed decimal fraction (e.g., {@code 0.0325} for 3.25%).
 */
public record MarketObservationResponse(
        String observationId,
        LocalDate observationDate,
        BigDecimal yield,
        String currency,
        String instrumentReference,
        LocalDate maturityDate,
        String tenor
) {
}
