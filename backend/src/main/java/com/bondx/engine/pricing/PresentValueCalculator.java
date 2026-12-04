package com.bondx.engine.pricing;

import com.bondx.engine.daycount.DayCountCalculator;
import com.bondx.engine.daycount.DayCountCalculatorFactory;
import com.bondx.model.bond.CashFlow;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java calculator discounting future contractual {@link CashFlow} entries to present value
 * and assembling detailed {@link PricingTraceEntry} records.
 */
public class PresentValueCalculator {

    private final DiscountFactorCalculator discountFactorCalculator;

    public PresentValueCalculator() {
        this(new DiscountFactorCalculator());
    }

    public PresentValueCalculator(DiscountFactorCalculator discountFactorCalculator) {
        this.discountFactorCalculator =
                DomainInvariants.requireNonNull(discountFactorCalculator, "discountFactorCalculator");
    }

    /**
     * Immutable output pairing per-cash-flow trace entries with the exact unrounded sum of present values.
     */
    public record PresentValueResult(
            List<PricingTraceEntry> entries,
            BigDecimal unroundedTotalPresentValue
    ) {
        public PresentValueResult {
            DomainInvariants.requireNonNull(entries, "entries");
            entries = List.copyOf(entries);
            unroundedTotalPresentValue = DomainInvariants.requireNonNegative(
                    unroundedTotalPresentValue, "unroundedTotalPresentValue"
            );
        }
    }

    /**
     * Discounts all future cash flows ({@code paymentDate > valuationDate}) independently.
     */
    public PresentValueResult calculate(
            List<CashFlow> schedule,
            LocalDate valuationDate,
            BigDecimal marketYield,
            DayCountConvention discountDayCountConvention,
            CompoundingConvention compoundingConvention) {
        DomainInvariants.requireNonEmpty(schedule, "schedule");
        DomainInvariants.requireNonNull(valuationDate, "valuationDate");
        DomainInvariants.requireNonNull(marketYield, "marketYield");
        DomainInvariants.requireNonNull(discountDayCountConvention, "discountDayCountConvention");
        DomainInvariants.requireNonNull(compoundingConvention, "compoundingConvention");

        DayCountCalculator dayCountCalculator =
                DayCountCalculatorFactory.getCalculator(discountDayCountConvention);

        List<PricingTraceEntry> entries = new ArrayList<>();
        BigDecimal totalPv = BigDecimal.ZERO;
        LocalDate previousPaymentDate = null;

        for (CashFlow cashFlow : schedule) {
            DomainInvariants.requireNonNull(cashFlow, "schedule element");
            if (previousPaymentDate != null && !cashFlow.paymentDate().isAfter(previousPaymentDate)) {
                throw new DomainValidationException(
                        "Cash flow schedule must be strictly chronologically ordered"
                );
            }
            previousPaymentDate = cashFlow.paymentDate();

            if (!cashFlow.paymentDate().isAfter(valuationDate)) {
                continue;
            }

            BigDecimal yearFraction =
                    dayCountCalculator.yearFraction(valuationDate, cashFlow.paymentDate());
            BigDecimal discountFactor = discountFactorCalculator.calculate(
                    marketYield, yearFraction, compoundingConvention
            );
            BigDecimal presentValue = cashFlow.totalPaymentAmount()
                    .multiply(discountFactor, PricingPrecision.INTERNAL_MATH_CONTEXT);

            entries.add(new PricingTraceEntry(
                    cashFlow.accrualStartDate(),
                    cashFlow.accrualEndDate(),
                    cashFlow.paymentDate(),
                    cashFlow.couponAmount(),
                    cashFlow.principalAmount(),
                    cashFlow.totalPaymentAmount(),
                    yearFraction,
                    discountFactor,
                    presentValue
            ));
            totalPv = totalPv.add(presentValue);
        }

        return new PresentValueResult(entries, totalPv);
    }
}
