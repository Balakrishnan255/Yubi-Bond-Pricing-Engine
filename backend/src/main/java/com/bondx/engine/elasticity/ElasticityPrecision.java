package com.bondx.engine.elasticity;

import com.bondx.engine.pricing.PricingPrecision;
import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Precision and output-boundary rounding policy for the constant-elasticity demand model.
 * <p>
 * Internal arithmetic mirrors {@link PricingPrecision#INTERNAL_MATH_CONTEXT} (40 significant
 * digits, {@link RoundingMode#HALF_EVEN}). Outputs round once at the result boundary:
 * estimated demand quantity to {@value #QUANTITY_OUTPUT_SCALE} decimal places and percentage
 * figures (expressed in percentage points, e.g. {@code 1.00000000} for {@code 1%}) to
 * {@value #PERCENTAGE_OUTPUT_SCALE} decimal places.
 */
public final class ElasticityPrecision {

    public static final int INTERNAL_PRECISION = PricingPrecision.INTERNAL_PRECISION;
    public static final RoundingMode ROUNDING_MODE = PricingPrecision.ROUNDING_MODE;
    public static final MathContext INTERNAL_MATH_CONTEXT = PricingPrecision.INTERNAL_MATH_CONTEXT;

    public static final int QUANTITY_OUTPUT_SCALE = 6;
    public static final int PERCENTAGE_OUTPUT_SCALE = 8;
    public static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    public static final String SIGN_CONVENTION =
            "NEGATIVE_ELASTICITY_DOWNWARD_SLOPING_DEMAND";

    private ElasticityPrecision() {
    }

    public static BigDecimal roundQuantity(BigDecimal quantity) {
        DomainInvariants.requireNonNull(quantity, "quantity");
        return quantity.setScale(QUANTITY_OUTPUT_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal roundPercentage(BigDecimal percentage) {
        DomainInvariants.requireNonNull(percentage, "percentage");
        return percentage.setScale(PERCENTAGE_OUTPUT_SCALE, ROUNDING_MODE);
    }
}
