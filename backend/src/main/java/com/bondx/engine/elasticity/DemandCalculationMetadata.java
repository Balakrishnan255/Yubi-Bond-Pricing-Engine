package com.bondx.engine.elasticity;

import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Immutable calculation metadata and unrounded 40-digit intermediate values
 * for {@link DemandCalculationResult}.
 */
public record DemandCalculationMetadata(
        int internalPrecision,
        int quantityScale,
        int percentageScale,
        RoundingMode roundingMode,
        String signConvention,
        ElasticityRegime elasticityRegime,
        BigDecimal priceRatio,
        BigDecimal unroundedEstimatedDemandQuantity,
        BigDecimal unroundedPriceChangePercentage,
        BigDecimal unroundedDemandChangePercentage,
        BigDecimal unroundedLocalLinearDemandChangePercentage
) {
    public DemandCalculationMetadata {
        if (internalPrecision <= 0) {
            throw new DomainValidationException("internalPrecision must be positive");
        }
        if (quantityScale < 0) {
            throw new DomainValidationException("quantityScale must be non-negative");
        }
        if (percentageScale < 0) {
            throw new DomainValidationException("percentageScale must be non-negative");
        }
        roundingMode = DomainInvariants.requireNonNull(roundingMode, "roundingMode");
        signConvention = DomainInvariants.requireNonBlank(signConvention, "signConvention");
        elasticityRegime = DomainInvariants.requireNonNull(elasticityRegime, "elasticityRegime");
        priceRatio = DomainInvariants.requirePositive(priceRatio, "priceRatio");
        unroundedEstimatedDemandQuantity = DomainInvariants.requirePositive(
                unroundedEstimatedDemandQuantity, "unroundedEstimatedDemandQuantity"
        );
        unroundedPriceChangePercentage = DomainInvariants.requireNonNull(
                unroundedPriceChangePercentage, "unroundedPriceChangePercentage"
        );
        unroundedDemandChangePercentage = DomainInvariants.requireNonNull(
                unroundedDemandChangePercentage, "unroundedDemandChangePercentage"
        );
        unroundedLocalLinearDemandChangePercentage = DomainInvariants.requireNonNull(
                unroundedLocalLinearDemandChangePercentage, "unroundedLocalLinearDemandChangePercentage"
        );
    }
}
