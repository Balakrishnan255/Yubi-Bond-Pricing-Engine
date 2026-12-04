package com.bondx.engine.daycount;

import com.bondx.model.common.DayCountConvention;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;

/**
 * Implements the ACT/ACT ISDA day-count convention over the half-open interval {@code [startDate, endDate)}.
 * <p>
 * Splits multi-year intervals at January 1 calendar-year boundaries, dividing days in ordinary years
 * by 365 and days in leap years by 366 at 34-digit decimal128 precision before rounding the final sum.
 */
public class ActualActualIsdaCalculator implements DayCountCalculator {

    @Override
    public DayCountConvention convention() {
        return DayCountConvention.ACT_ACT_ISDA;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        DayCountPrecision.validateInterval(startDate, endDate);
        if (startDate.equals(endDate)) {
            return DayCountPrecision.ZERO_YEAR_FRACTION;
        }

        BigDecimal totalFraction = BigDecimal.ZERO;
        int startYear = startDate.getYear();
        int endYear = endDate.getYear();

        for (int year = startYear; year <= endYear; year++) {
            LocalDate segmentStart = (year == startYear) ? startDate : LocalDate.of(year, 1, 1);
            LocalDate segmentEnd = (year == endYear) ? endDate : LocalDate.of(year + 1, 1, 1);

            long segmentDays = ChronoUnit.DAYS.between(segmentStart, segmentEnd);
            if (segmentDays == 0L) {
                continue;
            }

            long daysInYear = Year.isLeap(year) ? 366L : 365L;
            BigDecimal segmentFraction = BigDecimal.valueOf(segmentDays)
                    .divide(BigDecimal.valueOf(daysInYear), DayCountPrecision.INTERNAL_MATH_CONTEXT);
            totalFraction = totalFraction.add(segmentFraction, DayCountPrecision.INTERNAL_MATH_CONTEXT);
        }

        return DayCountPrecision.toOutputScale(totalFraction);
    }
}
