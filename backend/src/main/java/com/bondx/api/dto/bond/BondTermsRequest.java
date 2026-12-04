package com.bondx.api.dto.bond;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

/**
 * Request DTO representing contractual coupon and accrual terms for a bond.
 * {@code couponRate} is expressed as a non-negative decimal fraction (e.g., {@code 0.05} for 5%).
 */
public record BondTermsRequest(
        @NotNull(message = "couponRate is required")
        @DecimalMin(value = "0.0", inclusive = true, message = "couponRate must not be negative")
        BigDecimal couponRate,

        @NotNull(message = "couponFrequency is required")
        CouponFrequency couponFrequency,

        @NotNull(message = "paymentRule is required")
        CouponPaymentRule paymentRule,

        @NotNull(message = "dayCountConvention is required")
        DayCountConvention dayCountConvention,

        @NotNull(message = "compoundingConvention is required")
        CompoundingConvention compoundingConvention,

        @NotNull(message = "paymentFrequency is required")
        CouponFrequency paymentFrequency
) {
}
