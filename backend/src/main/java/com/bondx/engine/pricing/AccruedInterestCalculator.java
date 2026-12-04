package com.bondx.engine.pricing;

import com.bondx.engine.daycount.DayCountCalculator;
import com.bondx.engine.daycount.DayCountCalculatorFactory;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CashFlow;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Pure Java calculator computing accrued coupon interest for the active coupon period
 * using the bond's contractual {@link com.bondx.model.common.DayCountConvention}.
 * <p>
 * Under BondX's cash-bond valuation policy:
 * <ul>
 *   <li>Valuation dates before {@code issueDate} or after {@code maturityDate} are rejected.</li>
 *   <li>On a coupon payment date before maturity, the prior coupon is settled/paid and accrual for
 *       the new period starts at zero.</li>
 *   <li>At {@code maturityDate}, all coupons and principal are settled and accrued interest is zero.</li>
 * </ul>
 */
public class AccruedInterestCalculator {

    /**
     * Computes unrounded accrued interest for {@code valuationDate} within the generated schedule.
     */
    public BigDecimal calculateUnrounded(
            Bond bond,
            BondTerms terms,
            List<CashFlow> schedule,
            LocalDate valuationDate) {
        DomainInvariants.requireNonNull(bond, "bond");
        DomainInvariants.requireNonNull(terms, "terms");
        DomainInvariants.requireNonEmpty(schedule, "schedule");
        DomainInvariants.requireOnOrAfter(valuationDate, bond.issueDate(), "valuationDate", "issueDate");
        if (valuationDate.isAfter(bond.maturityDate())) {
            throw new DomainValidationException("valuationDate must not be after bond maturityDate");
        }

        if (valuationDate.equals(bond.maturityDate())) {
            return BigDecimal.ZERO;
        }

        CashFlow activePeriod = findActivePeriod(schedule, valuationDate);
        return calculateUnroundedForPeriod(
                bond,
                terms,
                activePeriod.accrualStartDate(),
                activePeriod.accrualEndDate(),
                valuationDate
        );
    }

    /**
     * Computes unrounded accrued interest within a single accrual period {@code [accrualStartDate, accrualEndDate]}.
     * Supports evaluating {@code asOfDate == accrualEndDate} to observe the full-period accrual amount.
     */
    public BigDecimal calculateUnroundedForPeriod(
            Bond bond,
            BondTerms terms,
            LocalDate accrualStartDate,
            LocalDate accrualEndDate,
            LocalDate asOfDate) {
        DomainInvariants.requireNonNull(bond, "bond");
        DomainInvariants.requireNonNull(terms, "terms");
        DomainInvariants.requireNonNull(accrualStartDate, "accrualStartDate");
        DomainInvariants.requireAfter(accrualEndDate, accrualStartDate, "accrualEndDate", "accrualStartDate");
        DomainInvariants.requireOnOrAfter(asOfDate, accrualStartDate, "asOfDate", "accrualStartDate");
        if (asOfDate.isAfter(accrualEndDate)) {
            throw new DomainValidationException("asOfDate must not be after accrualEndDate");
        }

        if (asOfDate.equals(accrualStartDate)) {
            return BigDecimal.ZERO;
        }

        DayCountCalculator dayCountCalculator =
                DayCountCalculatorFactory.getCalculator(terms.dayCountConvention());
        BigDecimal accrualFraction = dayCountCalculator.yearFraction(accrualStartDate, asOfDate);

        return bond.faceValue()
                .multiply(terms.couponRate(), PricingPrecision.INTERNAL_MATH_CONTEXT)
                .multiply(accrualFraction, PricingPrecision.INTERNAL_MATH_CONTEXT);
    }

    private static CashFlow findActivePeriod(List<CashFlow> schedule, LocalDate valuationDate) {
        for (CashFlow cashFlow : schedule) {
            boolean onOrAfterStart = !valuationDate.isBefore(cashFlow.accrualStartDate());
            boolean beforeEnd = valuationDate.isBefore(cashFlow.accrualEndDate());
            if (onOrAfterStart && beforeEnd) {
                return cashFlow;
            }
        }
        throw new DomainValidationException(
                "No active coupon accrual period found for valuationDate=" + valuationDate
        );
    }
}
