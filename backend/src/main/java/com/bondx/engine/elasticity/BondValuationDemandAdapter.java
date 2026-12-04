package com.bondx.engine.elasticity;

import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;

/**
 * Optional boundary adapter connecting a Phase 6 {@link BondValuationResult}'s dirty price
 * as the proposed bond price input to {@link PriceElasticityEngine}.
 * <p>
 * Keeps core bond pricing completely decoupled from economic demand analytics.
 */
public class BondValuationDemandAdapter {

    private final PriceElasticityEngine elasticityEngine;

    public BondValuationDemandAdapter() {
        this(new PriceElasticityEngine());
    }

    public BondValuationDemandAdapter(PriceElasticityEngine elasticityEngine) {
        this.elasticityEngine = DomainInvariants.requireNonNull(elasticityEngine, "elasticityEngine");
    }

    /**
     * Evaluates constant-elasticity demand using {@code valuationResult.dirtyPrice()} as proposed price {@code P}.
     *
     * @throws DomainValidationException if {@code valuationResult} is null or its dirty price is non-positive
     */
    public DemandCalculationResult estimateFromDirtyPrice(
            BondValuationResult valuationResult,
            DemandReferencePoint referencePoint,
            PriceElasticityCoefficient elasticityCoefficient) {
        DomainInvariants.requireNonNull(valuationResult, "valuationResult");
        BigDecimal proposedDirtyPrice = DomainInvariants.requirePositive(
                valuationResult.dirtyPrice(), "valuationResult.dirtyPrice"
        );
        DemandCalculationRequest request = new DemandCalculationRequest(
                proposedDirtyPrice, referencePoint, elasticityCoefficient
        );
        return elasticityEngine.calculate(request);
    }
}
