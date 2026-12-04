package com.bondx.api.dto.bond;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;

import java.math.BigDecimal;

/**
 * Response DTO exposing contractual coupon and convention terms for a bond.
 * {@code couponRate} is a decimal fraction (e.g., {@code 0.05} for 5%).
 */
public record BondTermsResponse(
        BigDecimal couponRate,
        CouponFrequency couponFrequency,
        CouponPaymentRule paymentRule,
        DayCountConvention dayCountConvention,
        CompoundingConvention compoundingConvention,
        CouponFrequency paymentFrequency
) {
}
