package com.bondx.engine.daycount;

import com.bondx.model.common.DayCountConvention;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Pure Java calculator computing accrual year fractions between two dates under a
 * specific {@link DayCountConvention}.
 */
public interface DayCountCalculator {

    /**
     * Returns the convention implemented by this calculator.
     */
    DayCountConvention convention();

    /**
     * Computes the year fraction over the half-open interval {@code [startDate, endDate)}.
     *
     * @param startDate inclusive accrual start date (non-null)
     * @param endDate   exclusive accrual end date (non-null, on or after {@code startDate})
     * @return year fraction as a {@link BigDecimal} under {@link DayCountPrecision}
     */
    BigDecimal yearFraction(LocalDate startDate, LocalDate endDate);
}
