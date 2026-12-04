package com.bondx.api.dto.bond;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Detailed API response DTO representing a bond and its contractual terms.
 */
public record BondResponse(
        String bondId,
        String name,
        String issuer,
        String currency,
        BigDecimal faceValue,
        LocalDate issueDate,
        LocalDate maturityDate,
        BondTermsResponse terms,
        Instant createdAt
) {
}
