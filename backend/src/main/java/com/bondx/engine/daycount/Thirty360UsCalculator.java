package com.bondx.engine.daycount;

import com.bondx.model.common.DayCountConvention;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;

/**
 * Implements the US 30/360 (30U/360 with unconditional SIA/Bloomberg February End-of-Month adjustment)
 * convention:
 * <ol>
 *   <li>If both {@code startDate} and {@code endDate} are the last day of February, adjust {@code d2 = 30}.</li>
 *   <li>If {@code startDate} is the last day of February, adjust {@code d1 = 30}.</li>
 *   <li>If {@code d2 == 31} and ({@code d1 == 30} or {@code d1 == 31}), adjust {@code d2 = 30}.</li>
 *   <li>If {@code d1 == 31}, adjust {@code d1 = 30}.</li>
 * </ol>
 * <p>
 * <strong>Assumption:</strong> February end-of-month rules are applied unconditionally (equivalent
 * to an EOM-enabled US 30/360 security). Non-EOM US 30/360 (ISDA 2006 Section 4.16(f) Bond Basis
 * without February adjustment) is not separately implemented under {@code THIRTY_360_US}.
 * <p>
 * {@code Days = 360 * (y2 - y1) + 30 * (m2 - m1) + (d2 - d1)}, {@code YearFraction = Days / 360}.
 */
public class Thirty360UsCalculator implements DayCountCalculator {

    private static final long DAYS_IN_YEAR = 360L;

    @Override
    public DayCountConvention convention() {
        return DayCountConvention.THIRTY_360_US;
    }

    @Override
    public BigDecimal yearFraction(LocalDate startDate, LocalDate endDate) {
        DayCountPrecision.validateInterval(startDate, endDate);
        if (startDate.equals(endDate)) {
            return DayCountPrecision.ZERO_YEAR_FRACTION;
        }

        int d1 = startDate.getDayOfMonth();
        int m1 = startDate.getMonthValue();
        int y1 = startDate.getYear();

        int d2 = endDate.getDayOfMonth();
        int m2 = endDate.getMonthValue();
        int y2 = endDate.getYear();

        boolean startIsEndOfFeb = isEndOfFebruary(startDate);
        boolean endIsEndOfFeb = isEndOfFebruary(endDate);

        if (startIsEndOfFeb && endIsEndOfFeb) {
            d2 = 30;
        }
        if (startIsEndOfFeb) {
            d1 = 30;
        }
        if (d2 == 31 && (d1 == 30 || d1 == 31)) {
            d2 = 30;
        }
        if (d1 == 31) {
            d1 = 30;
        }

        long adjustedDays = 360L * (y2 - y1) + 30L * (m2 - m1) + (d2 - d1);
        return DayCountPrecision.divideToOutputScale(adjustedDays, DAYS_IN_YEAR);
    }

    private static boolean isEndOfFebruary(LocalDate date) {
        return date.getMonth() == Month.FEBRUARY
                && date.getDayOfMonth() == date.lengthOfMonth();
    }
}
