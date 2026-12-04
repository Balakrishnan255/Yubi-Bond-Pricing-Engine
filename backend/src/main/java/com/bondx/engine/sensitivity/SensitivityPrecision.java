package com.bondx.engine.sensitivity;

import com.bondx.engine.pricing.PricingPrecision;
import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Precision and output-boundary rounding policy for yield sensitivity analytics.
 * <p>
 * Internal arithmetic mirrors {@link PricingPrecision#INTERNAL_MATH_CONTEXT} (40 significant
 * digits, {@link RoundingMode#HALF_EVEN}). Dimensionless/time-based metrics (Macaulay duration,
 * modified duration, convexity) are rounded at the output boundary to {@value #METRIC_OUTPUT_SCALE}
 * decimal places; DV01 is rounded at the bond currency's monetary scale via
 * {@link PricingPrecision#roundMonetary(BigDecimal, int)}.
 */
public final class SensitivityPrecision {

    public static final int INTERNAL_PRECISION = PricingPrecision.INTERNAL_PRECISION;
    public static final RoundingMode ROUNDING_MODE = PricingPrecision.ROUNDING_MODE;
    public static final MathContext INTERNAL_MATH_CONTEXT = PricingPrecision.INTERNAL_MATH_CONTEXT;

    public static final int METRIC_OUTPUT_SCALE = 8;
    public static final BigDecimal BASIS_POINT = new BigDecimal("0.0001");
    public static final String DV01_SIGN_CONVENTION =
            "POSITIVE_MAGNITUDE_FOR_APPROXIMATE_PRICE_DECREASE_ON_1BP_YIELD_INCREASE";

    private SensitivityPrecision() {
    }

    public static BigDecimal roundMetric(BigDecimal value) {
        DomainInvariants.requireNonNull(value, "value");
        return value.setScale(METRIC_OUTPUT_SCALE, ROUNDING_MODE);
    }

    public static BigDecimal roundDv01(BigDecimal value, int currencyScale) {
        return PricingPrecision.roundMonetary(value, currencyScale);
    }
}
