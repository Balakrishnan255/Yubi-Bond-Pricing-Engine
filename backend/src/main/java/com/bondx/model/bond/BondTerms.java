package com.bondx.model.bond;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;

/**
 * Contractual financial conventions governing coupon accrual, compounding, and payments.
 * Composes {@link CouponConfiguration} to avoid duplicating coupon rate and frequency fields.
 */
public record BondTerms(
        CouponConfiguration couponConfiguration,
        DayCountConvention dayCountConvention,
        CompoundingConvention compoundingConvention,
        CouponFrequency paymentFrequency
) {
    public BondTerms {
        couponConfiguration = DomainInvariants.requireNonNull(couponConfiguration, "couponConfiguration");
        dayCountConvention = DomainInvariants.requireNonNull(dayCountConvention, "dayCountConvention");
        compoundingConvention = DomainInvariants.requireNonNull(compoundingConvention, "compoundingConvention");
        paymentFrequency = DomainInvariants.requireNonNull(paymentFrequency, "paymentFrequency");
    }

    public BigDecimal couponRate() {
        return couponConfiguration.couponRate();
    }

    public CouponFrequency couponFrequency() {
        return couponConfiguration.couponFrequency();
    }

    public CouponPaymentRule paymentRule() {
        return couponConfiguration.paymentRule();
    }
}
