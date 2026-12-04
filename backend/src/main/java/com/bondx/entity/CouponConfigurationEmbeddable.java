package com.bondx.entity;

import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.math.BigDecimal;

/**
 * JPA embeddable mapping {@code CouponConfiguration} columns inside {@code bonds}.
 */
@Embeddable
public class CouponConfigurationEmbeddable {

    @Column(name = "coupon_rate", nullable = false, precision = 20, scale = 12)
    private BigDecimal couponRate;

    @Enumerated(EnumType.STRING)
    @Column(name = "coupon_frequency", nullable = false, length = 20)
    private CouponFrequency couponFrequency;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_rule", nullable = false, length = 20)
    private CouponPaymentRule paymentRule;

    protected CouponConfigurationEmbeddable() {
    }

    public CouponConfigurationEmbeddable(
            BigDecimal couponRate,
            CouponFrequency couponFrequency,
            CouponPaymentRule paymentRule) {
        this.couponRate = couponRate;
        this.couponFrequency = couponFrequency;
        this.paymentRule = paymentRule;
    }

    public BigDecimal getCouponRate() {
        return couponRate;
    }

    public void setCouponRate(BigDecimal couponRate) {
        this.couponRate = couponRate;
    }

    public CouponFrequency getCouponFrequency() {
        return couponFrequency;
    }

    public void setCouponFrequency(CouponFrequency couponFrequency) {
        this.couponFrequency = couponFrequency;
    }

    public CouponPaymentRule getPaymentRule() {
        return paymentRule;
    }

    public void setPaymentRule(CouponPaymentRule paymentRule) {
        this.paymentRule = paymentRule;
    }
}
