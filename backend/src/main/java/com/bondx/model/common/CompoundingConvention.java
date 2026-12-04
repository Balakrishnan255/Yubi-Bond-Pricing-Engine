package com.bondx.model.common;

import java.util.OptionalInt;

/**
 * Interest rate compounding conventions for discounting and yield quotation.
 */
public enum CompoundingConvention {
    ANNUAL(1),
    SEMIANNUAL(2),
    QUARTERLY(4),
    MONTHLY(12),
    CONTINUOUS(null);

    private final Integer periodsPerYear;

    CompoundingConvention(Integer periodsPerYear) {
        this.periodsPerYear = periodsPerYear;
    }

    /**
     * Returns compounding frequency per year, or empty for continuous compounding.
     */
    public OptionalInt periodsPerYear() {
        return periodsPerYear == null ? OptionalInt.empty() : OptionalInt.of(periodsPerYear);
    }

    public boolean isContinuous() {
        return periodsPerYear == null;
    }
}
