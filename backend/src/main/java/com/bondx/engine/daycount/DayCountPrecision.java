package com.bondx.engine.daycount;

import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * Explicit precision, rounding, and date-interval validation policy for day-count calculations.
 * <p>
 * Intermediate divisions and multi-segment sums use 34-digit IEEE 754 decimal128 precision
 * ({@link MathContext#DECIMAL128}) to avoid early rounding drift, and final output year
 * fractions are rounded once to {@link #OUTPUT_SCALE} decimal places using {@link #OUTPUT_ROUNDING_MODE}.
 */
public final class DayCountPrecision {

    public static final MathContext INTERNAL_MATH_CONTEXT = MathContext.DECIMAL128;
    public static final int OUTPUT_SCALE = 16;
    public static final RoundingMode OUTPUT_ROUNDING_MODE = RoundingMode.HALF_EVEN;
    public static final BigDecimal ZERO_YEAR_FRACTION =
            BigDecimal.ZERO.setScale(OUTPUT_SCALE, OUTPUT_ROUNDING_MODE);

    private DayCountPrecision() {
    }

    /**
     * Validates accrual interval bounds, rejecting null or reversed dates.
     */
    public static void validateInterval(LocalDate startDate, LocalDate endDate) {
        DomainInvariants.requireNonNull(startDate, "startDate");
        DomainInvariants.requireOnOrAfter(endDate, startDate, "endDate", "startDate");
    }

    /**
     * Rounds a high-precision intermediate result to the documented output scale.
     */
    public static BigDecimal toOutputScale(BigDecimal value) {
        return value.setScale(OUTPUT_SCALE, OUTPUT_ROUNDING_MODE);
    }

    /**
     * Divides {@code numerator} by {@code denominator} and rounds to the documented output scale.
     */
    public static BigDecimal divideToOutputScale(long numerator, long denominator) {
        if (numerator == 0L) {
            return ZERO_YEAR_FRACTION;
        }
        return BigDecimal.valueOf(numerator)
                .divide(BigDecimal.valueOf(denominator), OUTPUT_SCALE, OUTPUT_ROUNDING_MODE);
    }
}
