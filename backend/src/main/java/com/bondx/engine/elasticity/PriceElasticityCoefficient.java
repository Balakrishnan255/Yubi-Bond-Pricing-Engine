package com.bondx.engine.elasticity;

import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;

/**
 * Immutable signed price elasticity coefficient {@code E} following the downward-sloping
 * demand convention ({@code E < 0}).
 * <p>
 * Rejects zero and positive coefficients so non-downward-sloping inputs cannot silently pass
 * model validation.
 */
public record PriceElasticityCoefficient(BigDecimal value) {

    private static final BigDecimal NEGATIVE_ONE = new BigDecimal("-1");

    public PriceElasticityCoefficient {
        value = DomainInvariants.requireNonNull(value, "elasticityCoefficient");
        if (value.compareTo(BigDecimal.ZERO) >= 0) {
            throw new DomainValidationException(
                    "Price elasticity coefficient must be strictly negative for downward-sloping demand; got "
                            + value
            );
        }
    }

    public static PriceElasticityCoefficient of(String decimalValue) {
        DomainInvariants.requireNonBlank(decimalValue, "elasticityCoefficient");
        try {
            return new PriceElasticityCoefficient(new BigDecimal(decimalValue.trim()));
        } catch (NumberFormatException ex) {
            throw new DomainValidationException("Invalid numeric elasticityCoefficient: " + decimalValue);
        }
    }

    /**
     * Classifies demand sensitivity into {@link ElasticityRegime}.
     */
    public ElasticityRegime regime() {
        int cmp = value.compareTo(NEGATIVE_ONE);
        if (cmp < 0) {
            return ElasticityRegime.ELASTIC;
        }
        if (cmp == 0) {
            return ElasticityRegime.UNIT_ELASTIC;
        }
        return ElasticityRegime.INELASTIC;
    }
}
