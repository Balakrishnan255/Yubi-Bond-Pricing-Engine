package com.bondx.api.dto.bond;

import com.bondx.model.common.CouponFrequency;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Lightweight API summary DTO for paginated bond listings.
 */
public record BondSummaryResponse(
        String bondId,
        String name,
        String issuer,
        String currency,
        BigDecimal faceValue,
        LocalDate issueDate,
        LocalDate maturityDate,
        BigDecimal couponRate,
        CouponFrequency couponFrequency
) {
}
