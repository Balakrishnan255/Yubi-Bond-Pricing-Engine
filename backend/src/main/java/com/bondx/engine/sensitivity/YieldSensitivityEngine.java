package com.bondx.engine.sensitivity;

import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.engine.pricing.PricingPrecision;
import com.bondx.engine.pricing.PricingTrace;
import com.bondx.engine.pricing.PricingTraceEntry;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.ValuationRequest;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.math.BigDecimal;
import java.util.List;

/**
 * Pure Java yield-sensitivity analytics engine for BondX.
 * <p>
 * Computes analytical Macaulay duration, modified duration, DV01, and convexity strictly
 * from the Phase 6 {@link BondPricingEngine} valuation trace so cash-flow filtering, day-count
 * year fractions, compounding semantics, and high-precision arithmetic remain 100% aligned
 * with core bond pricing.
 */
public class YieldSensitivityEngine {

    private final BondPricingEngine pricingEngine;

    public YieldSensitivityEngine() {
        this(new BondPricingEngine());
    }

    public YieldSensitivityEngine(BondPricingEngine pricingEngine) {
        this.pricingEngine = DomainInvariants.requireNonNull(pricingEngine, "pricingEngine");
    }

    /**
     * Prices {@code bond} using {@code request.marketYield()} and computes yield sensitivities.
     */
    public YieldSensitivityResult calculate(Bond bond, BondTerms terms, ValuationRequest request) {
        BondValuationResult valuationResult = pricingEngine.price(bond, terms, request);
        return calculate(valuationResult);
    }

    /**
     * Prices {@code bond} using {@code marketData} and computes yield sensitivities.
     */
    public YieldSensitivityResult calculate(
            Bond bond,
            BondTerms terms,
            ValuationRequest request,
            MarketData marketData) {
        BondValuationResult valuationResult = pricingEngine.price(bond, terms, request, marketData);
        return calculate(valuationResult);
    }

    /**
     * Computes analytical yield sensitivities from an existing {@link BondValuationResult}
     * without duplicating schedule generation or discounting calculations.
     *
     * @throws DomainValidationException if {@code valuationResult} has no future cash flows,
     *                                   zero unrounded dirty price, or invalid compounding base
     */
    public YieldSensitivityResult calculate(BondValuationResult valuationResult) {
        DomainInvariants.requireNonNull(valuationResult, "valuationResult");

        PricingTrace trace = valuationResult.trace();
        List<PricingTraceEntry> entries = trace.entries();
        if (entries.isEmpty()) {
            throw new DomainValidationException(
                    "Yield sensitivities are undefined when there are no future cash flows (bondId="
                            + trace.bondId() + ", valuationDate=" + trace.valuationDate() + ")"
            );
        }

        BigDecimal dirtyPrice = trace.unroundedDirtyPrice();
        if (dirtyPrice.compareTo(BigDecimal.ZERO) <= 0) {
            throw new DomainValidationException(
                    "Yield sensitivities are undefined when unrounded dirty price is zero or non-positive (bondId="
                            + trace.bondId() + ", valuationDate=" + trace.valuationDate() + ")"
            );
        }

        int currencyScale = PricingPrecision.resolveCurrencyScale(trace.currency());
        CompoundingConvention convention = trace.compoundingConvention();
        BigDecimal yield = trace.marketYield();

        if (convention.isContinuous()) {
            return computeContinuous(trace, dirtyPrice, currencyScale);
        }

        int periodsPerYear = convention.periodsPerYear()
                .orElseThrow(() -> new DomainValidationException(
                        "Unsupported compounding convention without frequency: " + convention
                ));
        return computePeriodic(trace, yield, dirtyPrice, periodsPerYear, currencyScale);
    }

    private YieldSensitivityResult computeContinuous(
            PricingTrace trace,
            BigDecimal dirtyPrice,
            int currencyScale) {
        BigDecimal weightedPvSum = BigDecimal.ZERO;
        BigDecimal squaredWeightedPvSum = BigDecimal.ZERO;

        for (PricingTraceEntry entry : trace.entries()) {
            BigDecimal t = entry.yearFraction();
            BigDecimal pv = entry.presentValue();
            BigDecimal tPv = t.multiply(pv, SensitivityPrecision.INTERNAL_MATH_CONTEXT);
            weightedPvSum = weightedPvSum.add(tPv, SensitivityPrecision.INTERNAL_MATH_CONTEXT);
            squaredWeightedPvSum = squaredWeightedPvSum.add(
                    t.multiply(tPv, SensitivityPrecision.INTERNAL_MATH_CONTEXT),
                    SensitivityPrecision.INTERNAL_MATH_CONTEXT
            );
        }

        // Continuous compounding: D_mod = D_mac, Convexity = Sum(t_i^2 * PV_i) / P
        BigDecimal unroundedMacaulay = weightedPvSum.divide(
                dirtyPrice, SensitivityPrecision.INTERNAL_MATH_CONTEXT
        );
        BigDecimal unroundedModified = unroundedMacaulay;
        BigDecimal unroundedConvexity = squaredWeightedPvSum.divide(
                dirtyPrice, SensitivityPrecision.INTERNAL_MATH_CONTEXT
        );

        return buildResult(
                trace,
                dirtyPrice,
                currencyScale,
                unroundedMacaulay,
                unroundedModified,
                unroundedConvexity
        );
    }

    private YieldSensitivityResult computePeriodic(
            PricingTrace trace,
            BigDecimal yield,
            BigDecimal dirtyPrice,
            int periodsPerYear,
            int currencyScale) {
        BigDecimal m = BigDecimal.valueOf(periodsPerYear);
        BigDecimal periodicBase = BigDecimal.ONE.add(
                yield.divide(m, SensitivityPrecision.INTERNAL_MATH_CONTEXT),
                SensitivityPrecision.INTERNAL_MATH_CONTEXT
        );
        if (periodicBase.compareTo(BigDecimal.ZERO) <= 0) {
            throw new DomainValidationException(
                    "Discount factor base (1 + yield/m) must be strictly positive; got "
                            + periodicBase + " for yield=" + yield + ", m=" + periodsPerYear
            );
        }

        BigDecimal weightedPvSum = BigDecimal.ZERO;
        BigDecimal secondDerivativeWeightedSum = BigDecimal.ZERO;

        for (PricingTraceEntry entry : trace.entries()) {
            BigDecimal t = entry.yearFraction();
            BigDecimal pv = entry.presentValue();
            BigDecimal tPv = t.multiply(pv, SensitivityPrecision.INTERNAL_MATH_CONTEXT);
            weightedPvSum = weightedPvSum.add(tPv, SensitivityPrecision.INTERNAL_MATH_CONTEXT);

            // Second derivative factor on (1 + y/m)^(-m*t) is t * (m*t + 1) / (m * (1 + y/m)^2)
            BigDecimal mtPlusOne = m.multiply(t, SensitivityPrecision.INTERNAL_MATH_CONTEXT)
                    .add(BigDecimal.ONE, SensitivityPrecision.INTERNAL_MATH_CONTEXT);
            secondDerivativeWeightedSum = secondDerivativeWeightedSum.add(
                    mtPlusOne.multiply(tPv, SensitivityPrecision.INTERNAL_MATH_CONTEXT),
                    SensitivityPrecision.INTERNAL_MATH_CONTEXT
            );
        }

        BigDecimal unroundedMacaulay = weightedPvSum.divide(
                dirtyPrice, SensitivityPrecision.INTERNAL_MATH_CONTEXT
        );
        BigDecimal unroundedModified = unroundedMacaulay.divide(
                periodicBase, SensitivityPrecision.INTERNAL_MATH_CONTEXT
        );

        BigDecimal baseSquared = periodicBase.multiply(periodicBase, SensitivityPrecision.INTERNAL_MATH_CONTEXT);
        BigDecimal convexityDenominator = m.multiply(dirtyPrice, SensitivityPrecision.INTERNAL_MATH_CONTEXT)
                .multiply(baseSquared, SensitivityPrecision.INTERNAL_MATH_CONTEXT);
        BigDecimal unroundedConvexity = secondDerivativeWeightedSum.divide(
                convexityDenominator, SensitivityPrecision.INTERNAL_MATH_CONTEXT
        );

        return buildResult(
                trace,
                dirtyPrice,
                currencyScale,
                unroundedMacaulay,
                unroundedModified,
                unroundedConvexity
        );
    }

    private YieldSensitivityResult buildResult(
            PricingTrace trace,
            BigDecimal dirtyPrice,
            int currencyScale,
            BigDecimal unroundedMacaulay,
            BigDecimal unroundedModified,
            BigDecimal unroundedConvexity) {
        // DV01 = DirtyPrice_unrounded * ModifiedDuration_unrounded * 0.0001
        BigDecimal unroundedDv01 = dirtyPrice
                .multiply(unroundedModified, SensitivityPrecision.INTERNAL_MATH_CONTEXT)
                .multiply(SensitivityPrecision.BASIS_POINT, SensitivityPrecision.INTERNAL_MATH_CONTEXT);

        YieldSensitivityMetadata metadata = new YieldSensitivityMetadata(
                SensitivityPrecision.INTERNAL_PRECISION,
                SensitivityPrecision.METRIC_OUTPUT_SCALE,
                currencyScale,
                SensitivityPrecision.ROUNDING_MODE,
                trace.entries().size(),
                SensitivityPrecision.DV01_SIGN_CONVENTION,
                dirtyPrice,
                unroundedMacaulay,
                unroundedModified,
                unroundedDv01,
                unroundedConvexity
        );

        return new YieldSensitivityResult(
                trace.bondId(),
                trace.valuationDate(),
                trace.currency(),
                trace.marketYield(),
                trace.compoundingConvention(),
                trace.discountDayCountConvention(),
                SensitivityPrecision.roundMetric(unroundedMacaulay),
                SensitivityPrecision.roundMetric(unroundedModified),
                SensitivityPrecision.roundDv01(unroundedDv01, currencyScale),
                SensitivityPrecision.roundMetric(unroundedConvexity),
                metadata
        );
    }
}
