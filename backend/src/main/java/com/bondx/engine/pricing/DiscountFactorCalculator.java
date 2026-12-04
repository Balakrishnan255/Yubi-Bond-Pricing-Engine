package com.bondx.engine.pricing;

import ch.obermuhlner.math.big.BigDecimalMath;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;

/**
 * Pure Java arbitrary-precision discount factor calculator supporting all
 * {@link CompoundingConvention} values without {@code double}, {@code float}, or {@code Math.pow}.
 * <p>
 * Uses {@code ch.obermuhlner:big-math} ({@link BigDecimalMath#pow} and {@link BigDecimalMath#exp})
 * at {@link PricingPrecision#INTERNAL_MATH_CONTEXT} (40 significant digits, {@code HALF_EVEN}).
 */
public class DiscountFactorCalculator {

    /**
     * Computes the discount factor for {@code yearFraction >= 0} under the specified compounding convention.
     *
     * @param marketYield  annualized yield (decimal fraction; negative yields allowed when base &gt; 0)
     * @param yearFraction non-negative time to payment in years
     * @param convention   compounding convention
     * @return strictly positive discount factor at internal precision
     */
    public BigDecimal calculate(
            BigDecimal marketYield,
            BigDecimal yearFraction,
            CompoundingConvention convention) {
        DomainInvariants.requireNonNull(marketYield, "marketYield");
        DomainInvariants.requireNonNegative(yearFraction, "yearFraction");
        DomainInvariants.requireNonNull(convention, "compoundingConvention");

        if (convention.isContinuous()) {
            return calculateContinuous(marketYield, yearFraction);
        }

        int periodsPerYear = convention.periodsPerYear()
                .orElseThrow(() -> new DomainValidationException(
                        "Unsupported compounding convention without frequency: " + convention
                ));
        return calculatePeriodic(marketYield, yearFraction, periodsPerYear);
    }

    private static BigDecimal calculatePeriodic(
            BigDecimal marketYield,
            BigDecimal yearFraction,
            int periodsPerYear) {
        BigDecimal m = BigDecimal.valueOf(periodsPerYear);
        BigDecimal base = BigDecimal.ONE.add(
                marketYield.divide(m, PricingPrecision.INTERNAL_MATH_CONTEXT),
                PricingPrecision.INTERNAL_MATH_CONTEXT
        );

        if (base.compareTo(BigDecimal.ZERO) <= 0) {
            throw new DomainValidationException(
                    "Discount factor base (1 + yield/m) must be strictly positive; got "
                            + base + " for yield=" + marketYield + ", m=" + periodsPerYear
            );
        }

        if (yearFraction.compareTo(BigDecimal.ZERO) == 0 || base.compareTo(BigDecimal.ONE) == 0) {
            return BigDecimal.ONE;
        }

        BigDecimal exponent = m.multiply(yearFraction, PricingPrecision.INTERNAL_MATH_CONTEXT);
        try {
            BigDecimal compoundingFactor =
                    BigDecimalMath.pow(base, exponent, PricingPrecision.INTERNAL_MATH_CONTEXT);
            BigDecimal discountFactor =
                    BigDecimal.ONE.divide(compoundingFactor, PricingPrecision.INTERNAL_MATH_CONTEXT);
            if (discountFactor.compareTo(BigDecimal.ZERO) <= 0) {
                throw new DomainValidationException("Computed discount factor underflowed to non-positive value");
            }
            return discountFactor;
        } catch (ArithmeticException ex) {
            throw new DomainValidationException(
                    "Discount factor calculation overflowed supported numeric bounds: " + ex.getMessage()
            );
        }
    }

    private static BigDecimal calculateContinuous(BigDecimal marketYield, BigDecimal yearFraction) {
        if (yearFraction.compareTo(BigDecimal.ZERO) == 0 || marketYield.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ONE;
        }

        BigDecimal exponent = marketYield.negate()
                .multiply(yearFraction, PricingPrecision.INTERNAL_MATH_CONTEXT);
        try {
            BigDecimal discountFactor =
                    BigDecimalMath.exp(exponent, PricingPrecision.INTERNAL_MATH_CONTEXT);
            if (discountFactor.compareTo(BigDecimal.ZERO) <= 0) {
                throw new DomainValidationException("Computed continuous discount factor is non-positive");
            }
            return discountFactor;
        } catch (ArithmeticException ex) {
            throw new DomainValidationException(
                    "Continuous discount factor calculation overflowed supported numeric bounds: " + ex.getMessage()
            );
        }
    }
}
