package com.bondx.api.dto.elasticity;

import com.bondx.engine.elasticity.ElasticityRegime;

import java.math.BigDecimal;

/**
 * Response DTO exposing estimated demand quantity, finite price/demand percentages (in percentage points,
 * e.g. {@code 1.00000000} for {@code 1%}), local linear elasticity change, and regime classification.
 */
public record DemandCalculationResponse(
        BigDecimal referencePrice,
        BigDecimal proposedPrice,
        BigDecimal referenceDemandQuantity,
        BigDecimal estimatedDemandQuantity,
        BigDecimal priceChangePercentage,
        BigDecimal demandChangePercentage,
        BigDecimal localLinearDemandChangePercentage,
        BigDecimal elasticityCoefficient,
        ElasticityRegime elasticityRegime,
        String signConvention
) {
}
