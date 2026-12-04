package com.bondx.engine.pricing;

import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable pricing trace entry for a single future contractual cash flow.
 */
public record PricingTraceEntry(
        LocalDate accrualStartDate,
        LocalDate accrualEndDate,
        LocalDate paymentDate,
        BigDecimal couponAmount,
        BigDecimal principalAmount,
        BigDecimal totalCashFlow,
        BigDecimal yearFraction,
        BigDecimal discountFactor,
        BigDecimal presentValue
) {
    public PricingTraceEntry {
        accrualStartDate = DomainInvariants.requireNonNull(accrualStartDate, "accrualStartDate");
        accrualEndDate = DomainInvariants.requireAfter(
                accrualEndDate, accrualStartDate, "accrualEndDate", "accrualStartDate"
        );
        paymentDate = DomainInvariants.requireOnOrAfter(
                paymentDate, accrualEndDate, "paymentDate", "accrualEndDate"
        );
        couponAmount = DomainInvariants.requireNonNegative(couponAmount, "couponAmount");
        principalAmount = DomainInvariants.requireNonNegative(principalAmount, "principalAmount");
        totalCashFlow = DomainInvariants.requireNonNegative(totalCashFlow, "totalCashFlow");
        yearFraction = DomainInvariants.requireNonNegative(yearFraction, "yearFraction");
        discountFactor = DomainInvariants.requirePositive(discountFactor, "discountFactor");
        presentValue = DomainInvariants.requireNonNegative(presentValue, "presentValue");
    }
}
