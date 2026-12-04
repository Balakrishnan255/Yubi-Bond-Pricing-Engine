package com.bondx.engine.schedule;

import com.bondx.engine.daycount.DayCountCalculator;
import com.bondx.engine.daycount.DayCountCalculatorFactory;
import com.bondx.engine.daycount.DayCountPrecision;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CashFlow;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic pure Java generator for regular bullet-bond cash-flow schedules.
 * <p>
 * Supports all {@link CouponFrequency} values ({@code ANNUAL}, {@code SEMIANNUAL}, {@code QUARTERLY},
 * {@code MONTHLY}) and both {@link CouponPaymentRule} variants ({@code REGULAR}, {@code END_OF_MONTH}).
 * <p>
 * <strong>Coupon &amp; Rounding Policy:</strong>
 * {@code Coupon = FaceValue * CouponRate * YearFraction}. Intermediate multiplication uses
 * {@link DayCountPrecision#INTERNAL_MATH_CONTEXT} (34 digits), and monetary rounding is applied
 * once per cash flow at {@code bond.currency().getDefaultFractionDigits()} using
 * {@link RoundingMode#HALF_EVEN}.
 * <p>
 * <strong>Limitations:</strong>
 * <ul>
 *   <li>Only bullet principal repayment at maturity is modeled by {@link Bond}.</li>
 *   <li>Irregular front/back stub periods are rejected when dates do not align to an integer
 *       number of regular periods, because reference coupon dates/stub types are not modeled.</li>
 *   <li>Payment dates equal accrual end dates (no holiday calendars or business-day rolls).</li>
 *   <li>Requires {@code terms.couponFrequency() == terms.paymentFrequency()}.</li>
 * </ul>
 */
public class RegularCashFlowScheduleGenerator implements CashFlowScheduleGenerator {

    private static final int MONTHS_PER_YEAR = 12;
    private static final RoundingMode MONETARY_ROUNDING_MODE = RoundingMode.HALF_EVEN;

    @Override
    public List<CashFlow> generateSchedule(Bond bond, BondTerms terms) {
        DomainInvariants.requireNonNull(bond, "bond");
        DomainInvariants.requireNonNull(terms, "terms");

        CouponFrequency couponFrequency = terms.couponFrequency();
        if (couponFrequency != terms.paymentFrequency()) {
            throw new DomainValidationException(
                    "Mismatched couponFrequency (" + couponFrequency
                            + ") and paymentFrequency (" + terms.paymentFrequency()
                            + ") is not supported without explicit reset/compounding rules"
            );
        }

        int currencyScale = resolveCurrencyScale(bond);
        DayCountCalculator dayCountCalculator =
                DayCountCalculatorFactory.getCalculator(terms.dayCountConvention());

        List<LocalDate> scheduleBoundaries = buildBoundaries(
                bond.issueDate(),
                bond.maturityDate(),
                couponFrequency,
                terms.paymentRule()
        );

        int periodCount = scheduleBoundaries.size() - 1;
        List<CashFlow> cashFlows = new ArrayList<>(periodCount);
        BigDecimal roundedZeroPrincipal = BigDecimal.ZERO.setScale(currencyScale, MONETARY_ROUNDING_MODE);
        BigDecimal roundedMaturityPrincipal =
                bond.faceValue().setScale(currencyScale, MONETARY_ROUNDING_MODE);

        for (int i = 0; i < periodCount; i++) {
            LocalDate accrualStart = scheduleBoundaries.get(i);
            LocalDate accrualEnd = scheduleBoundaries.get(i + 1);
            LocalDate paymentDate = accrualEnd;

            BigDecimal yearFraction = dayCountCalculator.yearFraction(accrualStart, accrualEnd);
            BigDecimal unroundedCoupon = bond.faceValue()
                    .multiply(terms.couponRate(), DayCountPrecision.INTERNAL_MATH_CONTEXT)
                    .multiply(yearFraction, DayCountPrecision.INTERNAL_MATH_CONTEXT);
            BigDecimal couponAmount = unroundedCoupon.setScale(currencyScale, MONETARY_ROUNDING_MODE);

            boolean isFinalPeriod = (i == periodCount - 1);
            BigDecimal principalAmount = isFinalPeriod ? roundedMaturityPrincipal : roundedZeroPrincipal;
            BigDecimal totalPayment = couponAmount.add(principalAmount);

            cashFlows.add(new CashFlow(
                    paymentDate,
                    accrualStart,
                    accrualEnd,
                    couponAmount,
                    principalAmount,
                    totalPayment
            ));
        }

        validateGeneratedSchedule(bond, cashFlows);
        return List.copyOf(cashFlows);
    }

    private static int resolveCurrencyScale(Bond bond) {
        int fractionDigits = bond.currency().getDefaultFractionDigits();
        if (fractionDigits < 0) {
            throw new DomainValidationException(
                    "Unsupported currency without standard decimal fraction digits: "
                            + bond.currency().getCurrencyCode()
            );
        }
        return fractionDigits;
    }

    private static List<LocalDate> buildBoundaries(
            LocalDate issueDate,
            LocalDate maturityDate,
            CouponFrequency frequency,
            CouponPaymentRule paymentRule) {
        int periodsPerYear = frequency.periodsPerYear();
        if (MONTHS_PER_YEAR % periodsPerYear != 0) {
            throw new DomainValidationException("Unsupported coupon frequency: " + frequency);
        }
        int periodMonths = MONTHS_PER_YEAR / periodsPerYear;

        YearMonth issueMonth = YearMonth.from(issueDate);
        YearMonth maturityMonth = YearMonth.from(maturityDate);
        long totalCalendarMonths = ChronoUnit.MONTHS.between(issueMonth, maturityMonth);

        if (totalCalendarMonths <= 0 || totalCalendarMonths % periodMonths != 0) {
            throw new DomainValidationException(
                    "Irregular stub schedules are not supported without explicit stub-period definitions "
                            + "(issueDate=" + issueDate + ", maturityDate=" + maturityDate
                            + ", frequency=" + frequency + ")"
            );
        }

        int periodCount = (int) (totalCalendarMonths / periodMonths);
        List<LocalDate> boundaries = new ArrayList<>(periodCount + 1);

        if (paymentRule == CouponPaymentRule.END_OF_MONTH) {
            if (!isEndOfMonth(issueDate) || !isEndOfMonth(maturityDate)) {
                throw new DomainValidationException(
                        "END_OF_MONTH payment rule requires both issueDate and maturityDate to be month-end dates"
                );
            }
            for (int i = 0; i <= periodCount; i++) {
                boundaries.add(issueMonth.plusMonths((long) i * periodMonths).atEndOfMonth());
            }
        } else if (paymentRule == CouponPaymentRule.REGULAR) {
            for (int i = 0; i <= periodCount; i++) {
                long monthsBack = (long) (periodCount - i) * periodMonths;
                boundaries.add(maturityDate.minusMonths(monthsBack));
            }
            if (!boundaries.get(0).equals(issueDate)) {
                throw new DomainValidationException(
                        "Irregular schedule alignment under REGULAR payment rule: issueDate ("
                                + issueDate + ") does not align with unadjusted periodic stepping from maturityDate ("
                                + maturityDate + ")"
                );
            }
        } else {
            throw new DomainValidationException("Unsupported coupon payment rule: " + paymentRule);
        }

        return boundaries;
    }

    private static boolean isEndOfMonth(LocalDate date) {
        return date.getDayOfMonth() == date.lengthOfMonth();
    }

    private static void validateGeneratedSchedule(Bond bond, List<CashFlow> cashFlows) {
        DomainInvariants.requireNonEmpty(cashFlows, "cashFlows");

        if (!cashFlows.get(0).accrualStartDate().equals(bond.issueDate())) {
            throw new DomainValidationException("First cash flow must start on bond issueDate");
        }

        LocalDate lastEnd = cashFlows.get(cashFlows.size() - 1).accrualEndDate();
        if (!lastEnd.equals(bond.maturityDate())) {
            throw new DomainValidationException("Final cash flow must end on bond maturityDate");
        }

        int principalRepaymentCount = 0;
        for (int i = 0; i < cashFlows.size(); i++) {
            CashFlow current = cashFlows.get(i);
            if (current.paymentDate().isAfter(bond.maturityDate())) {
                throw new DomainValidationException("Cash flow paymentDate exceeds bond maturityDate");
            }
            if (i > 0) {
                CashFlow previous = cashFlows.get(i - 1);
                if (!current.accrualStartDate().equals(previous.accrualEndDate())) {
                    throw new DomainValidationException("Cash flow accrual periods must be contiguous");
                }
                if (!current.paymentDate().isAfter(previous.paymentDate())) {
                    throw new DomainValidationException("Cash flow payment dates must be strictly increasing");
                }
            }
            boolean isFinal = (i == cashFlows.size() - 1);
            if (current.principalAmount().compareTo(BigDecimal.ZERO) > 0) {
                principalRepaymentCount++;
                if (!isFinal) {
                    throw new DomainValidationException("Intermediate cash flows must not repay principal");
                }
            }
            if (isFinal && current.principalAmount().compareTo(bond.faceValue()) != 0) {
                throw new DomainValidationException("Final cash flow principal must equal bond faceValue");
            }
        }

        if (principalRepaymentCount != 1) {
            throw new DomainValidationException("Bullet bond schedule must contain exactly one principal repayment");
        }
    }
}
