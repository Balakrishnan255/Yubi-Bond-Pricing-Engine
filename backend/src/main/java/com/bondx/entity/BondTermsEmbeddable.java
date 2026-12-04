package com.bondx.entity;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.DayCountConvention;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * JPA embeddable mapping {@code BondTerms} columns inside {@code bonds}.
 */
@Embeddable
public class BondTermsEmbeddable {

    @Embedded
    private CouponConfigurationEmbeddable couponConfiguration;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_count_convention", nullable = false, length = 30)
    private DayCountConvention dayCountConvention;

    @Enumerated(EnumType.STRING)
    @Column(name = "compounding_convention", nullable = false, length = 20)
    private CompoundingConvention compoundingConvention;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_frequency", nullable = false, length = 20)
    private CouponFrequency paymentFrequency;

    protected BondTermsEmbeddable() {
    }

    public BondTermsEmbeddable(
            CouponConfigurationEmbeddable couponConfiguration,
            DayCountConvention dayCountConvention,
            CompoundingConvention compoundingConvention,
            CouponFrequency paymentFrequency) {
        this.couponConfiguration = couponConfiguration;
        this.dayCountConvention = dayCountConvention;
        this.compoundingConvention = compoundingConvention;
        this.paymentFrequency = paymentFrequency;
    }

    public CouponConfigurationEmbeddable getCouponConfiguration() {
        return couponConfiguration;
    }

    public void setCouponConfiguration(CouponConfigurationEmbeddable couponConfiguration) {
        this.couponConfiguration = couponConfiguration;
    }

    public DayCountConvention getDayCountConvention() {
        return dayCountConvention;
    }

    public void setDayCountConvention(DayCountConvention dayCountConvention) {
        this.dayCountConvention = dayCountConvention;
    }

    public CompoundingConvention getCompoundingConvention() {
        return compoundingConvention;
    }

    public void setCompoundingConvention(CompoundingConvention compoundingConvention) {
        this.compoundingConvention = compoundingConvention;
    }

    public CouponFrequency getPaymentFrequency() {
        return paymentFrequency;
    }

    public void setPaymentFrequency(CouponFrequency paymentFrequency) {
        this.paymentFrequency = paymentFrequency;
    }
}
