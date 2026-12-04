package com.bondx.engine.elasticity;

import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;

/**
 * Immutable reference demand observation {@code (P0, Q0)} for constant-elasticity demand estimation.
 */
public record DemandReferencePoint(
        BigDecimal referencePrice,
        BigDecimal referenceDemandQuantity
) {
    public DemandReferencePoint {
        referencePrice = DomainInvariants.requirePositive(referencePrice, "referencePrice");
        referenceDemandQuantity = DomainInvariants.requirePositive(
                referenceDemandQuantity, "referenceDemandQuantity"
        );
    }
}
