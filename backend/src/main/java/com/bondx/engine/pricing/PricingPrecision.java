package com.bondx.engine.pricing;

import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Currency;

/**
 * Explicit high-precision arithmetic and final monetary rounding policy for bond pricing.
 * <p>
 * Internal pricing calculations (discount factors, cash-flow present values, summations, and
 * unrounded accrued interest) operate at 40 significant digits (34 decimal128 digits + 6 guard digits)
 * using {@link RoundingMode#HALF_EVEN}. Monetary rounding is applied once at the final
 * {@code PricingResult} boundary using the bond currency's {@link Currency#getDefaultFractionDigits()}.
 */
public final class PricingPrecision {

    public static final int INTERNAL_PRECISION = 40;
    public static final RoundingMode ROUNDING_MODE = RoundingMode.HALF_EVEN;
    public static final MathContext INTERNAL_MATH_CONTEXT =
            new MathContext(INTERNAL_PRECISION, ROUNDING_MODE);

    private PricingPrecision() {
    }

    /**
     * Resolves and validates the currency's standard monetary fraction digits.
     */
    public static int resolveCurrencyScale(Currency currency) {
        DomainInvariants.requireNonNull(currency, "currency");
        int scale = currency.getDefaultFractionDigits();
        if (scale < 0) {
            throw new DomainValidationException(
                    "Unsupported currency without standard decimal fraction digits: "
                            + currency.getCurrencyCode()
            );
        }
        return scale;
    }

    /**
     * Rounds an unrounded internal monetary amount to the currency's monetary boundary scale.
     */
    public static BigDecimal roundMonetary(BigDecimal value, int currencyScale) {
        DomainInvariants.requireNonNull(value, "value");
        return value.setScale(currencyScale, ROUNDING_MODE);
    }
}
