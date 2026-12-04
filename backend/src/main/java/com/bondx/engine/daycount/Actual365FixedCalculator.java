package com.bondx.engine.daycount;

import com.bondx.model.common.DayCountConvention;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Implements the ACT/365 Fixed day-count convention:
 * {@code YearFraction = ActualCalendarDays / 365}, always using 365 including leap years.
 */
public class Actual365FixedCalculator implements DayCountCalculator {

    private static final long DAYS_IN_YEAR = 365L;

    @Override
    public DayCountConvention convention() {
        return DayCountConvention.ACT_365_FIXED;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        DayCountPrecision.validateInterval(startDate, endDate);
        if (startDate.equals(endDate)) {
            return DayCountPrecision.ZERO_YEAR_FRACTION;
        }
        long actualDays = ChronoUnit.DAYS.between(startDate, endDate);
        return DayCountPrecision.divideToOutputScale(actualDays, DAYS_IN_YEAR);
    }
}
