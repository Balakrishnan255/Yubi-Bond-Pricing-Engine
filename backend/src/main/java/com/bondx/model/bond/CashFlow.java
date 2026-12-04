package com.bondx.model.bond;

import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Immutable representation of a single scheduled contractual bond payment.
 */
public record CashFlow(
        LocalDate paymentDate,
        LocalDate accrualStartDate,
        LocalDate accrualEndDate,
        BigDecimal couponAmount,
        BigDecimal principalAmount,
        BigDecimal totalPaymentAmount
) {
    public CashFlow {
        accrualStartDate = DomainInvariants.requireNonNull(accrualStartDate, "accrualStartDate");
        accrualEndDate = DomainInvariants.requireAfter(
                accrualEndDate, accrualStartDate, "accrualEndDate", "accrualStartDate"
        );
        paymentDate = DomainInvariants.requireOnOrAfter(
                paymentDate, accrualEndDate, "paymentDate", "accrualEndDate"
        );
        couponAmount = DomainInvariants.requireNonNegative(couponAmount, "couponAmount");
        principalAmount = DomainInvariants.requireNonNegative(principalAmount, "principalAmount");
        totalPaymentAmount = DomainInvariants.requireNonNegative(totalPaymentAmount, "totalPaymentAmount");

        if (totalPaymentAmount.compareTo(couponAmount.add(principalAmount)) != 0) {
            throw new DomainValidationException(
                    "totalPaymentAmount must equal couponAmount + principalAmount"
            );
        }
    }
}
