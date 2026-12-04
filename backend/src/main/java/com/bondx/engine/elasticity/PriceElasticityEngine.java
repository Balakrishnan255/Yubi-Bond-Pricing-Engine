package com.bondx.engine.elasticity;

import ch.obermuhlner.math.big.BigDecimalMath;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;

/**
 * Pure Java constant-elasticity economic demand analytics engine:
 * {@code Q = Q0 * (P / P0)^E}, where {@code E < 0}.
 * <p>
 * Uses arbitrary-precision {@link BigDecimal} arithmetic via {@code ch.obermuhlner:big-math}
 * at {@link ElasticityPrecision#INTERNAL_MATH_CONTEXT} (40 significant digits) without binary
 * floating-point conversions, completely independent of bond pricing and yield sensitivity engines.
 */
public class PriceElasticityEngine {

    /**
     * Estimates demand quantity and finite/local percentage changes for {@code request}.
     *
     * @throws DomainValidationException if inputs are null/invalid or numeric exponentiation overflows/underflows
     */
    public DemandCalculationResult calculate(DemandCalculationRequest request) {
        DomainInvariants.requireNonNull(request, "request");

        BigDecimal p0 = request.referencePoint().referencePrice();
        BigDecimal q0 = request.referencePoint().referenceDemandQuantity();
        BigDecimal p = request.proposedPrice();
        PriceElasticityCoefficient elasticity = request.elasticityCoefficient();
        BigDecimal e = elasticity.value();

        BigDecimal priceRatio = p.divide(p0, ElasticityPrecision.INTERNAL_MATH_CONTEXT);
        BigDecimal priceDeltaRatio = p.subtract(p0, ElasticityPrecision.INTERNAL_MATH_CONTEXT)
                .divide(p0, ElasticityPrecision.INTERNAL_MATH_CONTEXT);
        BigDecimal unroundedPriceChangePct = priceDeltaRatio.multiply(
                ElasticityPrecision.ONE_HUNDRED, ElasticityPrecision.INTERNAL_MATH_CONTEXT
        );

        BigDecimal unroundedQuantity;
        BigDecimal unroundedDemandChangePct;
        if (p.compareTo(p0) == 0) {
            unroundedQuantity = q0;
            unroundedDemandChangePct = BigDecimal.ZERO;
        } else {
            BigDecimal multiplier = powElasticity(priceRatio, e);
            unroundedQuantity = q0.multiply(multiplier, ElasticityPrecision.INTERNAL_MATH_CONTEXT);
            if (unroundedQuantity.compareTo(BigDecimal.ZERO) <= 0) {
                throw new DomainValidationException(
                        "Estimated demand quantity underflowed to non-positive value"
                );
            }
            unroundedDemandChangePct = unroundedQuantity
                    .subtract(q0, ElasticityPrecision.INTERNAL_MATH_CONTEXT)
                    .divide(q0, ElasticityPrecision.INTERNAL_MATH_CONTEXT)
                    .multiply(ElasticityPrecision.ONE_HUNDRED, ElasticityPrecision.INTERNAL_MATH_CONTEXT);
        }

        BigDecimal unroundedLocalLinearPct = e.multiply(
                unroundedPriceChangePct, ElasticityPrecision.INTERNAL_MATH_CONTEXT
        );

        BigDecimal roundedQuantity = ElasticityPrecision.roundQuantity(unroundedQuantity);
        if (roundedQuantity.compareTo(BigDecimal.ZERO) <= 0) {
            throw new DomainValidationException(
                    "Rounded estimated demand quantity at scale "
                            + ElasticityPrecision.QUANTITY_OUTPUT_SCALE
                            + " must remain positive; unrounded=" + unroundedQuantity
            );
        }

        DemandCalculationMetadata metadata = new DemandCalculationMetadata(
                ElasticityPrecision.INTERNAL_PRECISION,
                ElasticityPrecision.QUANTITY_OUTPUT_SCALE,
                ElasticityPrecision.PERCENTAGE_OUTPUT_SCALE,
                ElasticityPrecision.ROUNDING_MODE,
                ElasticityPrecision.SIGN_CONVENTION,
                elasticity.regime(),
                priceRatio,
                unroundedQuantity,
                unroundedPriceChangePct,
                unroundedDemandChangePct,
                unroundedLocalLinearPct
        );

        return new DemandCalculationResult(
                p0,
                p,
                q0,
                roundedQuantity,
                ElasticityPrecision.roundPercentage(unroundedPriceChangePct),
                ElasticityPrecision.roundPercentage(unroundedDemandChangePct),
                ElasticityPrecision.roundPercentage(unroundedLocalLinearPct),
                elasticity,
                metadata
        );
    }

    private static BigDecimal powElasticity(BigDecimal priceRatio, BigDecimal elasticity) {
        try {
            BigDecimal result = BigDecimalMath.pow(
                    priceRatio, elasticity, ElasticityPrecision.INTERNAL_MATH_CONTEXT
            );
            if (result.compareTo(BigDecimal.ZERO) <= 0) {
                throw new DomainValidationException(
                        "Constant-elasticity demand multiplier underflowed to non-positive value"
                );
            }
            return result;
        } catch (ArithmeticException ex) {
            throw new DomainValidationException(
                    "Constant-elasticity demand calculation overflowed numeric bounds: " + ex.getMessage()
            );
        }
    }
}
