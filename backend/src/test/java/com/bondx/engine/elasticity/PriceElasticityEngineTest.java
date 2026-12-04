package com.bondx.engine.elasticity;

import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.model.market.ValuationRequest;
import com.bondx.validation.DomainValidationException;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Independent verification and edge-case suite for {@link PriceElasticityEngine}
 * and {@link BondValuationDemandAdapter}.
 */
class PriceElasticityEngineTest {

    private static final Currency USD = Currency.getInstance("USD");
    private static final MathContext REF_MC = new MathContext(60, RoundingMode.HALF_EVEN);
    private static final BigDecimal HIGH_PRECISION_TOLERANCE = new BigDecimal("1E-30");

    private final PriceElasticityEngine engine = new PriceElasticityEngine();

    @Test
    void unitElasticElasticAndInelasticCoefficientsMatchIndependentClosedFormDemand() {
        DemandReferencePoint ref = new DemandReferencePoint(new BigDecimal("100.00"), new BigDecimal("1000"));
        BigDecimal proposed = new BigDecimal("125.00"); // +25% price increase, ratio = 1.25 = 5/4

        // E = -1 (unit elastic): Q = 1000 * (5/4)^(-1) = 800, P*Q = P0*Q0 = 100,000 invariant
        DemandCalculationResult unitRes = engine.calculate(
                new DemandCalculationRequest(proposed, ref, PriceElasticityCoefficient.of("-1"))
        );
        assertThat(unitRes.estimatedDemandQuantity()).isEqualByComparingTo("800.000000");
        assertThat(unitRes.priceChangePercentage()).isEqualByComparingTo("25.00000000");
        assertThat(unitRes.demandChangePercentage()).isEqualByComparingTo("-20.00000000");
        assertThat(unitRes.localLinearDemandChangePercentage()).isEqualByComparingTo("-25.00000000");
        assertThat(unitRes.metadata().elasticityRegime()).isEqualTo(ElasticityRegime.UNIT_ELASTIC);
        assertThat(unitRes.proposedPrice().multiply(unitRes.metadata().unroundedEstimatedDemandQuantity()))
                .isCloseTo(new BigDecimal("100000"), within(HIGH_PRECISION_TOLERANCE));

        // E = -2 (elastic): Q = 1000 * (5/4)^(-2) = 1000 * 0.64 = 640
        DemandCalculationResult elasticRes = engine.calculate(
                new DemandCalculationRequest(proposed, ref, PriceElasticityCoefficient.of("-2"))
        );
        assertThat(elasticRes.estimatedDemandQuantity()).isEqualByComparingTo("640.000000");
        assertThat(elasticRes.priceChangePercentage()).isEqualByComparingTo("25.00000000");
        assertThat(elasticRes.demandChangePercentage()).isEqualByComparingTo("-36.00000000");
        assertThat(elasticRes.localLinearDemandChangePercentage()).isEqualByComparingTo("-50.00000000");
        assertThat(elasticRes.metadata().elasticityRegime()).isEqualTo(ElasticityRegime.ELASTIC);

        // E = -0.5 (inelastic): Q = 1000 * (5/4)^(-0.5) = 1000 * sqrt(0.8) via independent BigDecimal.sqrt
        DemandCalculationResult inelasticRes = engine.calculate(
                new DemandCalculationRequest(proposed, ref, PriceElasticityCoefficient.of("-0.5"))
        );
        BigDecimal expectedInelasticQ = new BigDecimal("1000").multiply(new BigDecimal("0.8").sqrt(REF_MC), REF_MC);
        BigDecimal expectedInelasticPct = expectedInelasticQ.subtract(new BigDecimal("1000"), REF_MC)
                .divide(new BigDecimal("1000"), REF_MC)
                .multiply(new BigDecimal("100"), REF_MC);
        assertThat(inelasticRes.metadata().unroundedEstimatedDemandQuantity())
                .isCloseTo(expectedInelasticQ, within(HIGH_PRECISION_TOLERANCE));
        assertThat(inelasticRes.estimatedDemandQuantity())
                .isEqualByComparingTo(expectedInelasticQ.setScale(6, RoundingMode.HALF_EVEN));
        assertThat(inelasticRes.demandChangePercentage())
                .isEqualByComparingTo(expectedInelasticPct.setScale(8, RoundingMode.HALF_EVEN));
        assertThat(inelasticRes.metadata().elasticityRegime()).isEqualTo(ElasticityRegime.INELASTIC);
    }

    @Test
    void priceDecreasesAndUnchangedPriceProduceExpectedDemandAndPercentages() {
        DemandReferencePoint ref = new DemandReferencePoint(new BigDecimal("100.00"), new BigDecimal("1000"));
        PriceElasticityCoefficient elastic = PriceElasticityCoefficient.of("-2");

        // Price decrease: 100 -> 80 (-20%), Q = 1000 * (0.8)^(-2) = 1562.5 (+56.25%)
        DemandCalculationResult decreaseRes = engine.calculate(
                new DemandCalculationRequest(new BigDecimal("80.00"), ref, elastic)
        );
        assertThat(decreaseRes.estimatedDemandQuantity()).isEqualByComparingTo("1562.500000");
        assertThat(decreaseRes.priceChangePercentage()).isEqualByComparingTo("-20.00000000");
        assertThat(decreaseRes.demandChangePercentage()).isEqualByComparingTo("56.25000000");
        assertThat(decreaseRes.localLinearDemandChangePercentage()).isEqualByComparingTo("40.00000000");

        // Price unchanged: 100.000 -> 100.00 (different BigDecimal scale, numerically equal)
        DemandCalculationResult unchangedRes = engine.calculate(
                new DemandCalculationRequest(new BigDecimal("100.0000"), ref, elastic)
        );
        assertThat(unchangedRes.estimatedDemandQuantity()).isEqualByComparingTo("1000.000000");
        assertThat(unchangedRes.priceChangePercentage()).isEqualByComparingTo("0.00000000");
        assertThat(unchangedRes.demandChangePercentage()).isEqualByComparingTo("0.00000000");
        assertThat(unchangedRes.localLinearDemandChangePercentage()).isEqualByComparingTo("0.00000000");
    }

    @Test
    void verySmallPriceChangesConvergeToLocalElasticityWhileFiniteChangesDiverge() {
        DemandReferencePoint ref = new DemandReferencePoint(new BigDecimal("1000.00"), new BigDecimal("5000"));
        PriceElasticityCoefficient e = PriceElasticityCoefficient.of("-2");

        // +0.001% price bump (1000.00 -> 1000.01): exact %ΔQ ≈ -0.002% within O((1e-5)^2) ~ 3e-8%
        DemandCalculationResult smallBump = engine.calculate(
                new DemandCalculationRequest(new BigDecimal("1000.01"), ref, e)
        );
        assertThat(smallBump.priceChangePercentage()).isEqualByComparingTo("0.00100000");
        assertThat(smallBump.localLinearDemandChangePercentage()).isEqualByComparingTo("-0.00200000");
        BigDecimal localErrorSmall = smallBump.metadata().unroundedDemandChangePercentage()
                .subtract(smallBump.metadata().unroundedLocalLinearDemandChangePercentage(), REF_MC)
                .abs();
        assertThat(localErrorSmall).isLessThan(new BigDecimal("0.000001"));

        // +20% finite shock diverges substantially from linear approximation (-30.56% exact vs -40% local)
        DemandCalculationResult largeBump = engine.calculate(
                new DemandCalculationRequest(new BigDecimal("1200.00"), ref, e)
        );
        BigDecimal localErrorLarge = largeBump.metadata().unroundedDemandChangePercentage()
                .subtract(largeBump.metadata().unroundedLocalLinearDemandChangePercentage(), REF_MC)
                .abs();
        assertThat(largeBump.demandChangePercentage()).isEqualByComparingTo("-30.55555556");
        assertThat(localErrorLarge).isGreaterThan(new BigDecimal("9"));
    }

    @Test
    void supportsLargeValidPricesAndQuantitiesAndSubDoubleArbitraryPrecision() {
        // 1. Large but valid prices/quantities: P0 = $1T, P = $1.05T (+5%), Q0 = 500M, E = -1.5
        DemandReferencePoint largeRef = new DemandReferencePoint(
                new BigDecimal("1000000000000.00"),
                new BigDecimal("500000000")
        );
        DemandCalculationResult largeRes = engine.calculate(
                new DemandCalculationRequest(
                        new BigDecimal("1050000000000.00"),
                        largeRef,
                        PriceElasticityCoefficient.of("-1.5")
                )
        );
        // 500_000_000 * (1.05)^(-1.5) = 500_000_000 / (1.05 * sqrt(1.05))
        BigDecimal expectedLargeQ = new BigDecimal("500000000")
                .divide(new BigDecimal("1.05").multiply(new BigDecimal("1.05").sqrt(REF_MC), REF_MC), REF_MC);
        assertThat(largeRes.metadata().unroundedEstimatedDemandQuantity())
                .isCloseTo(expectedLargeQ, within(new BigDecimal("1E-20")));
        assertThat(largeRes.priceChangePercentage()).isEqualByComparingTo("5.00000000");

        // 2. Arbitrary precision below IEEE-754 double resolution (~1e-16): 1e-20 relative price bump
        DemandReferencePoint hpRef = new DemandReferencePoint(
                new BigDecimal("100.00000000000000000000"),
                new BigDecimal("1000")
        );
        DemandCalculationResult hpRes = engine.calculate(
                new DemandCalculationRequest(
                        new BigDecimal("100.00000000000000000001"),
                        hpRef,
                        PriceElasticityCoefficient.of("-2")
                )
        );
        assertThat(hpRes.metadata().unroundedPriceChangePercentage()).isGreaterThan(BigDecimal.ZERO);
        assertThat(hpRes.metadata().unroundedPriceChangePercentage())
                .isCloseTo(new BigDecimal("1E-20"), within(HIGH_PRECISION_TOLERANCE));
        assertThat(hpRes.metadata().unroundedEstimatedDemandQuantity()).isLessThan(new BigDecimal("1000"));
        assertThat(hpRes.metadata().unroundedDemandChangePercentage())
                .isCloseTo(new BigDecimal("-2E-20"), within(new BigDecimal("1E-32")));
    }

    @Test
    void rejectsNullZeroPositiveElasticityAndNonPositivePricesOrQuantities() {
        DemandReferencePoint validRef = new DemandReferencePoint(new BigDecimal("100"), new BigDecimal("1000"));
        PriceElasticityCoefficient validE = PriceElasticityCoefficient.of("-1.5");

        // ReferencePoint invalid inputs
        assertThatThrownBy(() -> new DemandReferencePoint(null, BigDecimal.TEN))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new DemandReferencePoint(BigDecimal.ZERO, BigDecimal.TEN))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new DemandReferencePoint(new BigDecimal("-1"), BigDecimal.TEN))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new DemandReferencePoint(BigDecimal.TEN, null))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new DemandReferencePoint(BigDecimal.TEN, BigDecimal.ZERO))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new DemandReferencePoint(BigDecimal.TEN, new BigDecimal("-5")))
                .isInstanceOf(DomainValidationException.class);

        // ElasticityCoefficient invalid inputs (null, 0, positive, malformed string)
        assertThatThrownBy(() -> new PriceElasticityCoefficient(null))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new PriceElasticityCoefficient(BigDecimal.ZERO))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new PriceElasticityCoefficient(new BigDecimal("0.5")))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> PriceElasticityCoefficient.of("not-a-number"))
                .isInstanceOf(DomainValidationException.class);

        // Request & engine null/invalid inputs
        assertThatThrownBy(() -> new DemandCalculationRequest(null, validRef, validE))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new DemandCalculationRequest(BigDecimal.ZERO, validRef, validE))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new DemandCalculationRequest(new BigDecimal("-10"), validRef, validE))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new DemandCalculationRequest(BigDecimal.TEN, null, validE))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new DemandCalculationRequest(BigDecimal.TEN, validRef, null))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> engine.calculate(null))
                .isInstanceOf(DomainValidationException.class);

        // Underflow to non-positive rounded quantity
        assertThatThrownBy(() -> engine.calculate(new DemandCalculationRequest(
                new BigDecimal("1000"),
                new DemandReferencePoint(new BigDecimal("100"), new BigDecimal("1")),
                PriceElasticityCoefficient.of("-100")
        ))).isInstanceOf(DomainValidationException.class);
    }

    @Test
    void bondValuationDemandAdapterConsumesDirtyPriceWithoutCouplingCorePricingEngine() {
        BondPricingEngine pricingEngine = new BondPricingEngine();
        BondValuationDemandAdapter adapter = new BondValuationDemandAdapter(engine);

        // 5-year 6% annual USD 1000 bond valued at 8% yield => dirty price below par (~920.15)
        Bond bond = new Bond(
                "ELAST-BOND", "Elasticity Test Bond", "BondX QA",
                USD, new BigDecimal("1000.00"), LocalDate.of(2025, 1, 1), LocalDate.of(2030, 1, 1)
        );
        BondTerms terms = new BondTerms(
                new CouponConfiguration(new BigDecimal("0.06"), CouponFrequency.ANNUAL, CouponPaymentRule.REGULAR),
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL,
                CouponFrequency.ANNUAL
        );

        BondValuationResult discountValuation = pricingEngine.price(
                bond, terms,
                new ValuationRequest("ELAST-BOND", LocalDate.of(2025, 1, 1), new BigDecimal("0.08"),
                        null, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );

        DemandReferencePoint parReference = new DemandReferencePoint(
                new BigDecimal("1000.00"), new BigDecimal("25000")
        );
        PriceElasticityCoefficient elasticity = PriceElasticityCoefficient.of("-1.25");

        DemandCalculationResult adaptedResult = adapter.estimateFromDirtyPrice(
                discountValuation, parReference, elasticity
        );

        assertThat(adaptedResult.proposedPrice()).isEqualByComparingTo(discountValuation.dirtyPrice());
        // Lower dirty price (< 1000) under downward-sloping demand increases demand (> 25000)
        assertThat(adaptedResult.estimatedDemandQuantity()).isGreaterThan(new BigDecimal("25000"));
        assertThat(adaptedResult.priceChangePercentage()).isLessThan(BigDecimal.ZERO);
        assertThat(adaptedResult.demandChangePercentage()).isGreaterThan(BigDecimal.ZERO);

        // Independent check against Math.pow on adapter output
        double expectedQ = 25000.0 * Math.pow(discountValuation.dirtyPrice().doubleValue() / 1000.0, -1.25);
        assertThat(adaptedResult.estimatedDemandQuantity().doubleValue())
                .isCloseTo(expectedQ, Offset.offset(1e-6));

        // Maturity-date valuation produces dirtyPrice = 0.00 -> rejected by adapter
        BondValuationResult maturityValuation = pricingEngine.price(
                bond, terms,
                new ValuationRequest("ELAST-BOND", bond.maturityDate(), new BigDecimal("0.08"),
                        null, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );
        assertThatThrownBy(() -> adapter.estimateFromDirtyPrice(maturityValuation, parReference, elasticity))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> adapter.estimateFromDirtyPrice(null, parReference, elasticity))
                .isInstanceOf(DomainValidationException.class);
    }

    private static Offset<BigDecimal> within(BigDecimal offset) {
        return Offset.offset(offset);
    }
}
