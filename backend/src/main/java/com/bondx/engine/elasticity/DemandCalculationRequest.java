package com.bondx.engine.elasticity;

import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;

/**
 * Immutable demand calculation request binding a proposed bond price {@code P},
 * a reference point {@code (P0, Q0)}, and a signed elasticity coefficient {@code E}.
 */
public record DemandCalculationRequest(
        BigDecimal proposedPrice,
        DemandReferencePoint referencePoint,
        PriceElasticityCoefficient elasticityCoefficient
) {
    public DemandCalculationRequest {
        proposedPrice = DomainInvariants.requirePositive(proposedPrice, "proposedPrice");
        referencePoint = DomainInvariants.requireNonNull(referencePoint, "referencePoint");
        elasticityCoefficient = DomainInvariants.requireNonNull(
                elasticityCoefficient, "elasticityCoefficient"
        );
    }
}
