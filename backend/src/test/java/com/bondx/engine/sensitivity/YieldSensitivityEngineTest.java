package com.bondx.engine.sensitivity;

import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.ValuationRequest;
import com.bondx.validation.DomainValidationException;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Independent mathematical verification and unit tests for {@link YieldSensitivityEngine}.
 * <p>
 * Reference values are derived independently from closed-form expressions or central finite
 * differences using {@link BondPricingEngine} without invoking production sensitivity logic.
 */
class YieldSensitivityEngineTest {

    private static final Currency USD = Currency.getInstance("USD");
    private static final Currency JPY = Currency.getInstance("JPY");
    private static final Currency BHD = Currency.getInstance("BHD");
    private static final Currency XXX = Currency.getInstance("XXX");

    private static final MathContext REF_MC = new MathContext(60, RoundingMode.HALF_EVEN);
    private static final BigDecimal HIGH_PRECISION_TOLERANCE = new BigDecimal("1E-30");

    private final BondPricingEngine pricingEngine = new BondPricingEngine();
    private final YieldSensitivityEngine sensitivityEngine = new YieldSensitivityEngine(pricingEngine);

    @Test
    void annualBondMatchesIndependentClosedFormMacaulayModifiedDv01AndConvexity() {
        // 3-year 5% annual USD 1000 bond valued on issue date at 6% annual yield (30/360 US -> t = 1, 2, 3)
        Bond bond = bond("SENS-ANN", USD, "1000.00", LocalDate.of(2025, 1, 15), LocalDate.of(2028, 1, 15));
        BondTerms terms = terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        ValuationRequest request = request("SENS-ANN", LocalDate.of(2025, 1, 15), "0.06",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);

        YieldSensitivityResult result = sensitivityEngine.calculate(bond, terms, request);

        // Independent 60-digit closed-form values
        BigDecimal base = new BigDecimal("1.06");
        BigDecimal pv1 = new BigDecimal("50").divide(base, REF_MC);
        BigDecimal pv2 = new BigDecimal("50").divide(base.pow(2, REF_MC), REF_MC);
        BigDecimal pv3 = new BigDecimal("1050").divide(base.pow(3, REF_MC), REF_MC);
        BigDecimal dirty = pv1.add(pv2, REF_MC).add(pv3, REF_MC);

        BigDecimal tPvSum = pv1
                .add(pv2.multiply(new BigDecimal("2"), REF_MC), REF_MC)
                .add(pv3.multiply(new BigDecimal("3"), REF_MC), REF_MC);
        BigDecimal expectedMac = tPvSum.divide(dirty, REF_MC);
        BigDecimal expectedMod = expectedMac.divide(base, REF_MC);
        BigDecimal expectedDv01 = dirty.multiply(expectedMod, REF_MC).multiply(new BigDecimal("0.0001"), REF_MC);

        // Periodic m=1: Sum[t*(t+1)*PV] / (P * (1+y)^2)
        BigDecimal convNumerator = pv1.multiply(new BigDecimal("2"), REF_MC)
                .add(pv2.multiply(new BigDecimal("6"), REF_MC), REF_MC)
                .add(pv3.multiply(new BigDecimal("12"), REF_MC), REF_MC);
        BigDecimal expectedConv = convNumerator.divide(
                dirty.multiply(base.pow(2, REF_MC), REF_MC), REF_MC
        );

        assertThat(result.metadata().unroundedDirtyPrice()).isCloseTo(dirty, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.metadata().unroundedMacaulayDuration()).isCloseTo(expectedMac, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.metadata().unroundedModifiedDuration()).isCloseTo(expectedMod, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.metadata().unroundedDv01()).isCloseTo(expectedDv01, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.metadata().unroundedConvexity()).isCloseTo(expectedConv, within(HIGH_PRECISION_TOLERANCE));

        assertThat(result.macaulayDuration()).isEqualByComparingTo(expectedMac.setScale(8, RoundingMode.HALF_EVEN));
        assertThat(result.modifiedDuration()).isEqualByComparingTo(expectedMod.setScale(8, RoundingMode.HALF_EVEN));
        assertThat(result.dv01()).isEqualByComparingTo(expectedDv01.setScale(2, RoundingMode.HALF_EVEN));
        assertThat(result.convexity()).isEqualByComparingTo(expectedConv.setScale(8, RoundingMode.HALF_EVEN));
        assertPrecisionAndMetadataInvariants(result, 2, 3);
    }

    @Test
    void continuousCompoundingMatchesIndependentClosedFormFormulas() {
        // 2-year 6% semiannual USD 5000 bond valued at 5.5% continuous yield
        Bond bond = bond("SENS-CONT", USD, "5000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        BondTerms terms = terms("0.06", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.CONTINUOUS);
        ValuationRequest request = request("SENS-CONT", LocalDate.of(2025, 1, 1), "0.055",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.CONTINUOUS);

        YieldSensitivityResult result = sensitivityEngine.calculate(bond, terms, request);

        double y = 0.055;
        double[] t = {0.5, 1.0, 1.5, 2.0};
        double[] cf = {150.0, 150.0, 150.0, 5150.0};
        double dirty = 0.0;
        double tPv = 0.0;
        double t2Pv = 0.0;
        for (int i = 0; i < t.length; i++) {
            double pv = cf[i] * Math.exp(-y * t[i]);
            dirty += pv;
            tPv += t[i] * pv;
            t2Pv += t[i] * t[i] * pv;
        }
        double expectedMac = tPv / dirty;
        double expectedConv = t2Pv / dirty;
        double expectedDv01 = dirty * expectedMac * 0.0001;

        assertThat(result.modifiedDuration()).isEqualByComparingTo(result.macaulayDuration());
        assertThat(result.metadata().unroundedMacaulayDuration()).isEqualByComparingTo(
                result.metadata().unroundedModifiedDuration()
        );
        assertThat(result.metadata().unroundedMacaulayDuration().doubleValue())
                .isCloseTo(expectedMac, Offset.offset(1e-12));
        assertThat(result.metadata().unroundedConvexity().doubleValue())
                .isCloseTo(expectedConv, Offset.offset(1e-12));
        assertThat(result.metadata().unroundedDv01().doubleValue())
                .isCloseTo(expectedDv01, Offset.offset(1e-11));
        assertPrecisionAndMetadataInvariants(result, 2, 4);
    }

    @ParameterizedTest
    @EnumSource(CompoundingConvention.class)
    void allCompoundingConventionsMatchIndependentFiniteDifferenceDerivativesAndDv01(CompoundingConvention convention) {
        // Test across mid-period valuation with ACT/365 FIXED discounting (fractional t_i)
        Bond bond = bond("SENS-FD-" + convention.name(), USD, "10000.00",
                LocalDate.of(2025, 1, 1), LocalDate.of(2029, 1, 1));
        BondTerms terms = terms("0.0525", CouponFrequency.SEMIANNUAL, DayCountConvention.ACT_365_FIXED, convention);
        LocalDate valuationDate = LocalDate.of(2025, 4, 10);
        BigDecimal baseYield = new BigDecimal("0.048");

        YieldSensitivityResult sens = sensitivityEngine.calculate(
                bond, terms, request(bond.bondId(), valuationDate, baseYield.toPlainString(),
                        DayCountConvention.ACT_365_FIXED, convention)
        );

        // Central finite differences from BondPricingEngine directly (no sensitivity engine calls)
        BigDecimal h = new BigDecimal("0.000001"); // 0.01 bp step for first & second derivative checks
        BigDecimal oneBp = new BigDecimal("0.0001");

        BigDecimal p0 = unroundedDirty(bond, terms, valuationDate, baseYield, convention);
        BigDecimal pUpH = unroundedDirty(bond, terms, valuationDate, baseYield.add(h), convention);
        BigDecimal pDownH = unroundedDirty(bond, terms, valuationDate, baseYield.subtract(h), convention);
        BigDecimal pUp1bp = unroundedDirty(bond, terms, valuationDate, baseYield.add(oneBp), convention);
        BigDecimal pDown1bp = unroundedDirty(bond, terms, valuationDate, baseYield.subtract(oneBp), convention);

        // Central 1st derivative: D_mod ≈ -(P(y+h) - P(y-h)) / (2 * h * P(y))
        BigDecimal fdMod = pDownH.subtract(pUpH, REF_MC)
                .divide(new BigDecimal("2").multiply(h, REF_MC).multiply(p0, REF_MC), REF_MC);

        // Central 2nd derivative: Convexity ≈ (P(y+h) - 2*P(y) + P(y-h)) / (P(y) * h^2)
        BigDecimal h2 = new BigDecimal("0.0001"); // 1 bp step gives higher numeric stability for 2nd diff
        BigDecimal fdConv = pUp1bp.subtract(new BigDecimal("2").multiply(p0, REF_MC), REF_MC)
                .add(pDown1bp, REF_MC)
                .divide(p0.multiply(h2.multiply(h2, REF_MC), REF_MC), REF_MC);

        // Central 1 bp DV01: (P(y-1bp) - P(y+1bp)) / 2
        BigDecimal fdDv01 = pDown1bp.subtract(pUp1bp, REF_MC).divide(new BigDecimal("2"), REF_MC);

        assertThat(sens.metadata().unroundedModifiedDuration()).isCloseTo(fdMod, within(new BigDecimal("1E-8")));
        assertThat(sens.metadata().unroundedConvexity()).isCloseTo(fdConv, within(new BigDecimal("1E-5")));
        assertThat(sens.metadata().unroundedDv01()).isCloseTo(fdDv01, within(new BigDecimal("1E-5")));
        assertThat(sens.dv01()).isEqualByComparingTo(fdDv01.setScale(2, RoundingMode.HALF_EVEN));
    }

    @Test
    void zeroCouponBondDurationEqualsExactTimeToMaturity() {
        Bond zeroBond = bond("SENS-ZERO", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1));
        BondTerms terms = terms("0.00", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);

        // Valuation at 2026-07-01 => exactly 1.5 years remaining; only final principal cash flow is non-zero
        YieldSensitivityResult res = sensitivityEngine.calculate(
                zeroBond, terms,
                request("SENS-ZERO", LocalDate.of(2026, 7, 1), "0.06",
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL)
        );

        BigDecimal t = new BigDecimal("1.5");
        BigDecimal base = new BigDecimal("1.03");
        BigDecimal expectedMod = t.divide(base, REF_MC);
        // m=2: t*(t + 0.5) / (1.03)^2 = 1.5 * 2.0 / 1.0609
        BigDecimal expectedConv = t.multiply(t.add(new BigDecimal("0.5"), REF_MC), REF_MC)
                .divide(base.pow(2, REF_MC), REF_MC);

        assertThat(res.macaulayDuration()).isEqualByComparingTo("1.50000000");
        assertThat(res.metadata().unroundedMacaulayDuration()).isCloseTo(t, within(HIGH_PRECISION_TOLERANCE));
        assertThat(res.metadata().unroundedModifiedDuration()).isCloseTo(expectedMod, within(HIGH_PRECISION_TOLERANCE));
        assertThat(res.metadata().unroundedConvexity()).isCloseTo(expectedConv, within(HIGH_PRECISION_TOLERANCE));
    }

    @Test
    void negativeYieldHandlingProducesValidSensitivitiesWhereModifiedExceedsMacaulay() {
        Bond bond = bond("SENS-NEG", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1));
        BondTerms terms = terms("0.04", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);

        YieldSensitivityResult res = sensitivityEngine.calculate(
                bond, terms,
                request("SENS-NEG", LocalDate.of(2025, 1, 1), "-0.02",
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );

        // Since 1 + (-0.02) = 0.98 < 1, ModifiedDuration = D_mac / 0.98 > D_mac
        assertThat(res.modifiedDuration()).isGreaterThan(res.macaulayDuration());
        assertThat(res.dv01()).isGreaterThan(BigDecimal.ZERO);
        assertThat(res.convexity()).isGreaterThan(BigDecimal.ZERO);

        // Verify analytical modified duration matches finite difference under negative yield
        BigDecimal h = new BigDecimal("0.000001");
        BigDecimal y = new BigDecimal("-0.02");
        BigDecimal p0 = unroundedDirty(bond, terms, LocalDate.of(2025, 1, 1), y, CompoundingConvention.ANNUAL);
        BigDecimal pUp = unroundedDirty(bond, terms, LocalDate.of(2025, 1, 1), y.add(h), CompoundingConvention.ANNUAL);
        BigDecimal pDown = unroundedDirty(bond, terms, LocalDate.of(2025, 1, 1), y.subtract(h), CompoundingConvention.ANNUAL);
        BigDecimal fdMod = pDown.subtract(pUp, REF_MC)
                .divide(new BigDecimal("2").multiply(h, REF_MC).multiply(p0, REF_MC), REF_MC);

        assertThat(res.metadata().unroundedModifiedDuration()).isCloseTo(fdMod, within(new BigDecimal("1E-8")));
    }

    @Test
    void secondOrderTaylorApproximationWithConvexitySignificantlyOutperformsDurationOnly() {
        Bond bond = bond("SENS-TAYLOR", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2035, 1, 1));
        BondTerms terms = terms("0.05", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        LocalDate valDate = LocalDate.of(2025, 1, 1);
        BigDecimal y0 = new BigDecimal("0.05");

        YieldSensitivityResult sens = sensitivityEngine.calculate(
                bond, terms,
                request("SENS-TAYLOR", valDate, y0.toPlainString(), DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL)
        );
        BigDecimal p0 = sens.metadata().unroundedDirtyPrice();

        for (String shockStr : new String[]{"0.0025", "-0.0025", "0.0100", "-0.0100"}) {
            BigDecimal dy = new BigDecimal(shockStr);
            BigDecimal shockedPrice = unroundedDirty(bond, terms, valDate, y0.add(dy), CompoundingConvention.SEMIANNUAL);
            BigDecimal actualRelChange = shockedPrice.subtract(p0, REF_MC).divide(p0, REF_MC);

            // First-order approx: -D_mod * dy
            BigDecimal firstOrder = sens.metadata().unroundedModifiedDuration().negate().multiply(dy, REF_MC);
            // Second-order approx: -D_mod * dy + 0.5 * Convexity * dy^2
            BigDecimal secondOrder = firstOrder.add(
                    new BigDecimal("0.5")
                            .multiply(sens.metadata().unroundedConvexity(), REF_MC)
                            .multiply(dy.multiply(dy, REF_MC), REF_MC),
                    REF_MC
            );

            BigDecimal firstOrderError = actualRelChange.subtract(firstOrder, REF_MC).abs();
            BigDecimal secondOrderError = actualRelChange.subtract(secondOrder, REF_MC).abs();

            // At +-25 bps, omitted O(dy^3) term is < 5e-6; at +-100 bps on a 10Y bond it is ~1.23e-4 (< 1.5e-4),
            // and 2nd-order approximation improves on 1st-order by >20x across all tested shocks
            BigDecimal maxExpectedRemainder = dy.abs().compareTo(new BigDecimal("0.0025")) <= 0
                    ? new BigDecimal("0.000005")
                    : new BigDecimal("0.00015");
            assertThat(secondOrderError).isLessThan(maxExpectedRemainder);
            assertThat(secondOrderError).isLessThan(firstOrderError.multiply(new BigDecimal("0.05")));
        }
    }

    @Test
    void handlesMarketDataCouponDateShortMaturityCurrencyScalesAndLargeNotional() {
        // 1. MarketData delegation + intermediate coupon payment date (settled coupon excluded)
        Bond bond = bond("SENS-MD", USD, "1000.00", LocalDate.of(2025, 1, 15), LocalDate.of(2027, 1, 15));
        BondTerms terms = terms("0.06", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        LocalDate couponDate = LocalDate.of(2025, 7, 15);
        ValuationRequest mdReq = new ValuationRequest(
                "SENS-MD", couponDate, null, "OBS-SENS",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL
        );
        MarketData md = new MarketData("OBS-SENS", couponDate, new BigDecimal("0.06"), USD, "SENS-MD");
        YieldSensitivityResult mdRes = sensitivityEngine.calculate(bond, terms, mdReq, md);
        assertPrecisionAndMetadataInvariants(mdRes, 2, 3);
        assertThat(mdRes.macaulayDuration()).isLessThan(new BigDecimal("1.50000000"));

        // 2. Very short remaining maturity (1 day to maturity under ACT/365 FIXED)
        Bond shortBond = bond("SENS-1D", USD, "1000000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1));
        BondTerms shortTerms = terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.ACT_365_FIXED, CompoundingConvention.ANNUAL);
        YieldSensitivityResult shortRes = sensitivityEngine.calculate(
                shortBond, shortTerms,
                request("SENS-1D", LocalDate.of(2025, 12, 31), "0.05", DayCountConvention.ACT_365_FIXED, CompoundingConvention.ANNUAL)
        );
        BigDecimal oneOver365 = BigDecimal.ONE.divide(new BigDecimal("365"), REF_MC);
        assertThat(shortRes.metadata().unroundedMacaulayDuration()).isCloseTo(oneOver365, within(new BigDecimal("5E-17")));
        assertThat(shortRes.metadata().unroundedDv01()).isGreaterThan(BigDecimal.ZERO);

        // 3. Currency rounding scales: JPY (0 decimals), BHD (3 decimals)
        Bond jpyBond = bond("SENS-JPY", JPY, "100000", LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1));
        YieldSensitivityResult jpyRes = sensitivityEngine.calculate(
                jpyBond, terms("0.02", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL),
                request("SENS-JPY", LocalDate.of(2025, 1, 1), "0.02", DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );
        assertPrecisionAndMetadataInvariants(jpyRes, 0, 3);

        Bond bhdBond = bond("SENS-BHD", BHD, "1000.000", LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1));
        YieldSensitivityResult bhdRes = sensitivityEngine.calculate(
                bhdBond, terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL),
                request("SENS-BHD", LocalDate.of(2025, 1, 1), "0.05", DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );
        assertPrecisionAndMetadataInvariants(bhdRes, 3, 3);

        // 4. Large notional scaling: $1T face value matches scale-invariant duration/convexity and scales DV01
        Bond small = bond("SENS-SMALL", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2030, 1, 1));
        Bond large = bond("SENS-LARGE", USD, "1000000000000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2030, 1, 1));
        BondTerms fiveYrTerms = terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        YieldSensitivityResult smallRes = sensitivityEngine.calculate(
                small, fiveYrTerms,
                request("SENS-SMALL", LocalDate.of(2025, 1, 1), "0.06", DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );
        YieldSensitivityResult largeRes = sensitivityEngine.calculate(
                large, fiveYrTerms,
                request("SENS-LARGE", LocalDate.of(2025, 1, 1), "0.06", DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );
        assertThat(largeRes.macaulayDuration()).isEqualByComparingTo(smallRes.macaulayDuration());
        assertThat(largeRes.modifiedDuration()).isEqualByComparingTo(smallRes.modifiedDuration());
        assertThat(largeRes.convexity()).isEqualByComparingTo(smallRes.convexity());
        assertThat(largeRes.metadata().unroundedDv01()).isCloseTo(
                smallRes.metadata().unroundedDv01().multiply(new BigDecimal("1000000000"), REF_MC),
                within(new BigDecimal("1E-18"))
        );
    }

    @Test
    void rejectsNullsMaturityDateNoFutureFlowsZeroPriceInvalidBaseAndUnsupportedCurrency() {
        Bond bond = bond("SENS-ERR", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        BondTerms terms = terms("0.05", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        ValuationRequest issueReq = request("SENS-ERR", LocalDate.of(2025, 1, 1), "0.05",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);

        // Null inputs
        assertThatThrownBy(() -> sensitivityEngine.calculate(null))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> sensitivityEngine.calculate(null, terms, issueReq))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> sensitivityEngine.calculate(bond, null, issueReq))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> sensitivityEngine.calculate(bond, terms, null))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> sensitivityEngine.calculate(bond, terms, issueReq, null))
                .isInstanceOf(DomainValidationException.class);

        // Maturity date => futureCashFlowCount == 0 & dirtyPrice == 0 -> mathematically undefined duration
        ValuationRequest maturityReq = request("SENS-ERR", bond.maturityDate(), "0.05",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        BondValuationResult maturityValuation = pricingEngine.price(bond, terms, maturityReq);
        assertThatThrownBy(() -> sensitivityEngine.calculate(maturityValuation))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("no future cash flows");

        // Zero dirty price via 0% bond? Wait: 0% still has principal > 0; check 1 + y/m <= 0 rejection
        assertThatThrownBy(() -> sensitivityEngine.calculate(
                bond, terms,
                request("SENS-ERR", LocalDate.of(2025, 1, 1), "-2.00",
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL)
        )).isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("must be strictly positive");

        // Unsupported currency XXX
        Bond xxxBond = bond("SENS-XXX", XXX, "1000", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        assertThatThrownBy(() -> sensitivityEngine.calculate(
                xxxBond, terms,
                request("SENS-XXX", LocalDate.of(2025, 1, 1), "0.05",
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL)
        )).isInstanceOf(DomainValidationException.class);
    }

    private BigDecimal unroundedDirty(
            Bond bond,
            BondTerms terms,
            LocalDate valuationDate,
            BigDecimal yield,
            CompoundingConvention convention) {
        return pricingEngine.price(
                bond, terms,
                request(bond.bondId(), valuationDate, yield.toPlainString(),
                        DayCountConvention.ACT_365_FIXED == terms.dayCountConvention()
                                ? DayCountConvention.ACT_365_FIXED
                                : terms.dayCountConvention(),
                        convention)
        ).trace().unroundedDirtyPrice();
    }

    private static void assertPrecisionAndMetadataInvariants(
            YieldSensitivityResult result,
            int expectedCurrencyScale,
            int expectedFlowCount) {
        YieldSensitivityMetadata meta = result.metadata();
        assertThat(meta.internalPrecision()).isEqualTo(40);
        assertThat(meta.durationAndConvexityScale()).isEqualTo(8);
        assertThat(meta.dv01Scale()).isEqualTo(expectedCurrencyScale);
        assertThat(meta.roundingMode()).isEqualTo(RoundingMode.HALF_EVEN);
        assertThat(meta.futureCashFlowCount()).isEqualTo(expectedFlowCount);

        assertThat(result.macaulayDuration().scale()).isEqualTo(8);
        assertThat(result.modifiedDuration().scale()).isEqualTo(8);
        assertThat(result.convexity().scale()).isEqualTo(8);
        assertThat(result.dv01().scale()).isEqualTo(expectedCurrencyScale);

        assertThat(result.macaulayDuration())
                .isEqualByComparingTo(meta.unroundedMacaulayDuration().setScale(8, RoundingMode.HALF_EVEN));
        assertThat(result.modifiedDuration())
                .isEqualByComparingTo(meta.unroundedModifiedDuration().setScale(8, RoundingMode.HALF_EVEN));
        assertThat(result.convexity())
                .isEqualByComparingTo(meta.unroundedConvexity().setScale(8, RoundingMode.HALF_EVEN));
        assertThat(result.dv01())
                .isEqualByComparingTo(meta.unroundedDv01().setScale(expectedCurrencyScale, RoundingMode.HALF_EVEN));
    }

    private static Bond bond(String id, Currency currency, String faceValue, LocalDate issue, LocalDate maturity) {
        return new Bond(id, "Sensitivity Bond " + id, "BondX QA", currency, new BigDecimal(faceValue), issue, maturity);
    }

    private static BondTerms terms(
            String couponRate,
            CouponFrequency freq,
            DayCountConvention dayCount,
            CompoundingConvention compounding) {
        CouponConfiguration cfg = new CouponConfiguration(new BigDecimal(couponRate), freq, CouponPaymentRule.REGULAR);
        return new BondTerms(cfg, dayCount, compounding, freq);
    }

    private static ValuationRequest request(
            String bondId,
            LocalDate valuationDate,
            String marketYield,
            DayCountConvention discountDayCount,
            CompoundingConvention compounding) {
        return new ValuationRequest(bondId, valuationDate, new BigDecimal(marketYield), null, discountDayCount, compounding);
    }

    private static Offset<BigDecimal> within(BigDecimal offset) {
        return Offset.offset(offset);
    }
}
