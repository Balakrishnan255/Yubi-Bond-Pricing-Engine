package com.bondx.model.bond;

import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;

/**
 * Core identity and instrument characteristics of a fixed-income bond.
 */
public record Bond(
        String bondId,
        String name,
        String issuer,
        Currency currency,
        BigDecimal faceValue,
        LocalDate issueDate,
        LocalDate maturityDate
) {
    public Bond {
        bondId = DomainInvariants.requireNonBlank(bondId, "bondId");
        name = DomainInvariants.requireNonBlank(name, "name");
        issuer = DomainInvariants.requireNonBlank(issuer, "issuer");
        currency = DomainInvariants.requireNonNull(currency, "currency");
        faceValue = DomainInvariants.requirePositive(faceValue, "faceValue");
        issueDate = DomainInvariants.requireNonNull(issueDate, "issueDate");
        maturityDate = DomainInvariants.requireAfter(maturityDate, issueDate, "maturityDate", "issueDate");
    }
}
