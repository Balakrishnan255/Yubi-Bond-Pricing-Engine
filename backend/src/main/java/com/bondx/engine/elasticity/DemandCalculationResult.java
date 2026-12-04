package com.bondx.engine.elasticity;

import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;

/**
 * Immutable demand-estimation output under the constant-elasticity model
 * {@code Q = Q0 * (P / P0)^E}.
 * <p>
 * Percentage fields ({@code priceChangePercentage}, {@code demandChangePercentage}, and
 * {@code localLinearDemandChangePercentage}) are expressed in percentage points
 * (e.g., {@code 1.00000000} represents {@code +1%}).
 */
public record DemandCalculationResult(
        BigDecimal referencePrice,
        BigDecimal proposedPrice,
        BigDecimal referenceDemandQuantity,
        BigDecimal estimatedDemandQuantity,
        BigDecimal priceChangePercentage,
        BigDecimal demandChangePercentage,
        BigDecimal localLinearDemandChangePercentage,
        PriceElasticityCoefficient elasticityCoefficient,
        DemandCalculationMetadata metadata
) {
    public DemandCalculationResult {
        referencePrice = DomainInvariants.requirePositive(referencePrice, "referencePrice");
        proposedPrice = DomainInvariants.requirePositive(proposedPrice, "proposedPrice");
        referenceDemandQuantity = DomainInvariants.requirePositive(
                referenceDemandQuantity, "referenceDemandQuantity"
        );
        estimatedDemandQuantity = DomainInvariants.requirePositive(
                estimatedDemandQuantity, "estimatedDemandQuantity"
        );
        priceChangePercentage = DomainInvariants.requireNonNull(
                priceChangePercentage, "priceChangePercentage"
        );
        demandChangePercentage = DomainInvariants.requireNonNull(
                demandChangePercentage, "demandChangePercentage"
        );
        localLinearDemandChangePercentage = DomainInvariants.requireNonNull(
                localLinearDemandChangePercentage, "localLinearDemandChangePercentage"
        );
        elasticityCoefficient = DomainInvariants.requireNonNull(
                elasticityCoefficient, "elasticityCoefficient"
        );
        metadata = DomainInvariants.requireNonNull(metadata, "metadata");
    }
}
