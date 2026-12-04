package com.bondx.model.common;

/**
 * Controlled coupon payment frequencies per year.
 */
public enum CouponFrequency {
    ANNUAL(1),
    SEMIANNUAL(2),
    QUARTERLY(4),
    MONTHLY(12);

    private final int periodsPerYear;

    CouponFrequency(int periodsPerYear) {
        this.periodsPerYear = periodsPerYear;
    }

    /**
     * Returns the number of coupon periods in one calendar year.
     */
    public int periodsPerYear() {
        return periodsPerYear;
    }
}
