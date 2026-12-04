package com.bondx.model.bond;

import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;

/**
 * Coupon rate and payment scheduling rules for a bond.
 * {@code couponRate} is expressed as a non-negative decimal fraction (for example, 0.05 for 5%).
 */
public record CouponConfiguration(
        BigDecimal couponRate,
        CouponFrequency couponFrequency,
        CouponPaymentRule paymentRule
) {
    public CouponConfiguration {
        couponRate = DomainInvariants.requireNonNegative(couponRate, "couponRate");
        couponFrequency = DomainInvariants.requireNonNull(couponFrequency, "couponFrequency");
        paymentRule = DomainInvariants.requireNonNull(paymentRule, "paymentRule");
    }
}
