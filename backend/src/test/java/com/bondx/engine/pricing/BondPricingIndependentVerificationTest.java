package com.bondx.engine.pricing;

import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CashFlow;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.ValuationRequest;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 7 independent verification and mathematical audit suite for {@link BondPricingEngine}
 * and its supporting pricing components.
 * <p>
 * All expected values are derived independently from closed-form formulas using either high-precision
 * {@link BigDecimal} arithmetic ({@link MathContext} precision 60) or JDK {@link Math#exp}/{@link Math#pow}
 * without calling production pricing calculators to generate reference expectations.
 */
class BondPricingIndependentVerificationTest {

    private static final Currency USD = Currency.getInstance("USD");
    private static final Currency JPY = Currency.getInstance("JPY");
    private static final Currency BHD = Currency.getInstance("BHD");
    private static final Currency XXX = Currency.getInstance("XXX");

    /**
     * Independent reference arithmetic context (60 digits vs engine's 40-digit {@link PricingPrecision#INTERNAL_PRECISION}).
     */
    private static final MathContext REF_MC = new MathContext(60, RoundingMode.HALF_EVEN);

    /**
     * Tolerance for closed-form algebraic/sqrt {@link BigDecimal} reference comparisons against 40-digit engine outputs.
     */
    private static final BigDecimal HIGH_PRECISION_TOLERANCE = new BigDecimal("1E-30");

    /**
     * Phase 4 day-count calculators round non-terminating year fractions to 16 decimal places.
     */
    private static final BigDecimal DAY_COUNT_SCALE_16_TOLERANCE = new BigDecimal("5E-17");

    /**
     * Propagated accrued-interest tolerance when multiplying Phase 4's 16-decimal day-count fraction by notional and coupon rate.
     */
    private static final BigDecimal DAY_COUNT_PROPAGATED_ACCRUED_TOLERANCE = new BigDecimal("1E-13");

    /**
     * Tolerance for IEEE-754 double ({@link Math#exp}, {@link Math#pow}) reference comparisons against 40-digit engine outputs.
     */
    private static final double DOUBLE_REF_TOLERANCE = 1e-12;

    private final BondPricingEngine engine = new BondPricingEngine();

    // =========================================================================
    // TASK 1: Independent Reference Calculations
    // =========================================================================

    @Test
    void task1_annualCompoundingBondMatchesIndependentClosedFormPresentValues() {
        // 3-year 5% annual USD 1000 bond valued on issue date at 6% annual yield
        // CF1 = 50, CF2 = 50, CF3 = 1050; 30/360 US => t_k = 1, 2, 3
        Bond bond = bond("IND-ANN", USD, "1000.00", LocalDate.of(2025, 1, 15), LocalDate.of(2028, 1, 15));
        BondTerms terms = terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        ValuationRequest request = request("IND-ANN", LocalDate.of(2025, 1, 15), "0.06",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);

        BondValuationResult result = engine.price(bond, terms, request);

        BigDecimal base = new BigDecimal("1.06");
        BigDecimal df1 = BigDecimal.ONE.divide(base, REF_MC);
        BigDecimal df2 = BigDecimal.ONE.divide(base.pow(2, REF_MC), REF_MC);
        BigDecimal df3 = BigDecimal.ONE.divide(base.pow(3, REF_MC), REF_MC);

        BigDecimal pv1 = new BigDecimal("50").multiply(df1, REF_MC);
        BigDecimal pv2 = new BigDecimal("50").multiply(df2, REF_MC);
        BigDecimal pv3 = new BigDecimal("1050").multiply(df3, REF_MC);
        BigDecimal expectedUnroundedDirty = pv1.add(pv2, REF_MC).add(pv3, REF_MC);

        assertThat(result.futureCashFlowCount()).isEqualTo(3);
        assertThat(result.trace().entries().get(0).discountFactor()).isCloseTo(df1, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.trace().entries().get(1).discountFactor()).isCloseTo(df2, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.trace().entries().get(2).discountFactor()).isCloseTo(df3, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.trace().entries().get(0).presentValue()).isCloseTo(pv1, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.trace().entries().get(1).presentValue()).isCloseTo(pv2, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.trace().entries().get(2).presentValue()).isCloseTo(pv3, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.trace().unroundedDirtyPrice()).isCloseTo(expectedUnroundedDirty, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.dirtyPrice()).isEqualByComparingTo("973.27");
        assertThat(result.accruedInterest()).isEqualByComparingTo("0.00");
        assertThat(result.cleanPrice()).isEqualByComparingTo("973.27");
        assertTraceAndIdentityInvariants(result);
    }

    @Test
    void task1_semiannualCompoundingBondMatchesIndependentDiscountFactors() {
        // 2-year 5% semiannual USD 2000 bond valued on issue date at 4% semiannual yield
        // Coupons = 50 every 0.5 yr; periodic rate = 0.02; CF4 = 2050
        Bond bond = bond("IND-SEMI", USD, "2000.00", LocalDate.of(2025, 1, 15), LocalDate.of(2027, 1, 15));
        BondTerms terms = terms("0.05", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        ValuationRequest request = request("IND-SEMI", LocalDate.of(2025, 1, 15), "0.04",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);

        BondValuationResult result = engine.price(bond, terms, request);

        BigDecimal periodicFactor = new BigDecimal("1.02");
        BigDecimal expectedDirty = BigDecimal.ZERO;
        List<PricingTraceEntry> entries = result.trace().entries();
        assertThat(entries).hasSize(4);

        for (int k = 1; k <= 4; k++) {
            BigDecimal expectedDf = BigDecimal.ONE.divide(periodicFactor.pow(k, REF_MC), REF_MC);
            BigDecimal cashFlow = k < 4 ? new BigDecimal("50") : new BigDecimal("2050");
            BigDecimal expectedPv = cashFlow.multiply(expectedDf, REF_MC);
            expectedDirty = expectedDirty.add(expectedPv, REF_MC);

            assertThat(entries.get(k - 1).discountFactor()).isCloseTo(expectedDf, within(HIGH_PRECISION_TOLERANCE));
            assertThat(entries.get(k - 1).presentValue()).isCloseTo(expectedPv, within(HIGH_PRECISION_TOLERANCE));
        }

        assertThat(result.trace().unroundedDirtyPrice()).isCloseTo(expectedDirty, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.dirtyPrice()).isEqualByComparingTo(expectedDirty.setScale(2, RoundingMode.HALF_EVEN));
        assertThat(result.dirtyPrice()).isEqualByComparingTo("2038.08");
        assertTraceAndIdentityInvariants(result);
    }

    @Test
    void task1_continuousCompoundingBondMatchesIndependentExponentialReference() {
        // 2-year 6% semiannual USD 5000 bond (30/360 US fixed $150 coupons), valued mid-period at 5.5% CONTINUOUS
        // using ACT/365 FIXED for discounting -> fractional exponents and accrued interest both active
        Bond bond = bond("IND-CONT", USD, "5000.00", LocalDate.of(2025, 3, 1), LocalDate.of(2027, 3, 1));
        BondTerms terms = terms("0.06", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.CONTINUOUS);
        LocalDate valuationDate = LocalDate.of(2025, 6, 15);
        ValuationRequest request = request("IND-CONT", valuationDate, "0.055",
                DayCountConvention.ACT_365_FIXED, CompoundingConvention.CONTINUOUS);

        BondValuationResult result = engine.price(bond, terms, request);

        LocalDate[] paymentDates = {
                LocalDate.of(2025, 9, 1),
                LocalDate.of(2026, 3, 1),
                LocalDate.of(2026, 9, 1),
                LocalDate.of(2027, 3, 1)
        };
        double yield = 0.055;
        double expectedUnroundedDirty = 0.0;
        List<PricingTraceEntry> entries = result.trace().entries();
        assertThat(entries).hasSize(4);

        for (int i = 0; i < paymentDates.length; i++) {
            double t = ChronoUnit.DAYS.between(valuationDate, paymentDates[i]) / 365.0;
            double expectedDf = Math.exp(-yield * t);
            double cf = (i == paymentDates.length - 1) ? 5150.0 : 150.0;
            double expectedPv = cf * expectedDf;
            expectedUnroundedDirty += expectedPv;

            assertThat(entries.get(i).discountFactor().doubleValue())
                    .isCloseTo(expectedDf, org.assertj.core.data.Offset.offset(DOUBLE_REF_TOLERANCE));
            assertThat(entries.get(i).presentValue().doubleValue())
                    .isCloseTo(expectedPv, org.assertj.core.data.Offset.offset(DOUBLE_REF_TOLERANCE * cf));
        }

        // 30/360 US accrued from 2025-03-01 to 2025-06-15 = (3 * 30 + 14) / 360 = 104 / 360
        BigDecimal expectedUnroundedAccrued = new BigDecimal("5000")
                .multiply(new BigDecimal("0.06"), REF_MC)
                .multiply(new BigDecimal("104"), REF_MC)
                .divide(new BigDecimal("360"), REF_MC);

        assertThat(result.trace().unroundedDirtyPrice().doubleValue())
                .isCloseTo(expectedUnroundedDirty, org.assertj.core.data.Offset.offset(1e-8));
        assertThat(result.trace().unroundedAccruedInterest())
                .isCloseTo(expectedUnroundedAccrued, within(DAY_COUNT_PROPAGATED_ACCRUED_TOLERANCE));
        assertTraceAndIdentityInvariants(result);
    }

    @Test
    void task1_zeroCouponBondMatchesClosedFormDiscountedPrincipal() {
        // 3-year 0% coupon USD 1000 bond valued at 5% annual yield on issue date and mid-life
        Bond bond = bond("IND-ZERO", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1));
        BondTerms terms = terms("0.00", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);

        ValuationRequest issueReq = request("IND-ZERO", LocalDate.of(2025, 1, 1), "0.05",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        BondValuationResult issueResult = engine.price(bond, terms, issueReq);

        BigDecimal expectedIssueDirty = new BigDecimal("1000").divide(new BigDecimal("1.05").pow(3, REF_MC), REF_MC);
        assertThat(issueResult.trace().unroundedDirtyPrice()).isCloseTo(expectedIssueDirty, within(HIGH_PRECISION_TOLERANCE));
        assertThat(issueResult.dirtyPrice()).isEqualByComparingTo("863.84");
        assertThat(issueResult.accruedInterest()).isEqualByComparingTo("0.00");
        assertThat(issueResult.cleanPrice()).isEqualByComparingTo("863.84");
        assertTraceAndIdentityInvariants(issueResult);

        // Mid-period valuation on 2026-07-01 => 1.5 years remaining under 30/360 US => 1000 / (1.05 * sqrt(1.05))
        ValuationRequest midReq = request("IND-ZERO", LocalDate.of(2026, 7, 1), "0.05",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        BondValuationResult midResult = engine.price(bond, terms, midReq);

        BigDecimal sqrt105 = new BigDecimal("1.05").sqrt(REF_MC);
        BigDecimal expectedMidDirty = new BigDecimal("1000")
                .divide(new BigDecimal("1.05").multiply(sqrt105, REF_MC), REF_MC);
        assertThat(midResult.trace().unroundedDirtyPrice()).isCloseTo(expectedMidDirty, within(HIGH_PRECISION_TOLERANCE));
        assertThat(midResult.accruedInterest()).isEqualByComparingTo("0.00");
        assertThat(midResult.cleanPrice()).isEqualByComparingTo(midResult.dirtyPrice());
        assertTraceAndIdentityInvariants(midResult);
    }

    @Test
    void task1_midCouponPeriodBondWithAccruedInterestMatchesClosedFormAlgebra() {
        // 1.5-year (3 semiannual periods) 6% USD 10,000 bond valued on 2025-10-01 at 8% semiannual yield
        // Prior coupon: 2025-07-01, Next coupon: 2026-01-01, Final: 2026-07-01
        // 30/360 US: 2025-07-01..2025-10-01 = 90/360 = 0.25 yr; 2025-10-01..2026-01-01 = 0.25 yr; ..2026-07-01 = 0.75 yr
        // Periodic factor 1 + 0.08/2 = 1.04; exponents 2*0.25 = 0.5 and 2*0.75 = 1.5 (exact BigDecimal.sqrt!)
        Bond bond = bond("IND-ACCR", USD, "10000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 7, 1));
        BondTerms terms = terms("0.06", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        ValuationRequest request = request("IND-ACCR", LocalDate.of(2025, 10, 1), "0.08",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);

        BondValuationResult result = engine.price(bond, terms, request);

        BigDecimal sqrt104 = new BigDecimal("1.04").sqrt(REF_MC);
        BigDecimal df1 = BigDecimal.ONE.divide(sqrt104, REF_MC);
        BigDecimal df2 = BigDecimal.ONE.divide(new BigDecimal("1.04").multiply(sqrt104, REF_MC), REF_MC);

        BigDecimal pv1 = new BigDecimal("300").multiply(df1, REF_MC);
        BigDecimal pv2 = new BigDecimal("10300").multiply(df2, REF_MC);
        BigDecimal expectedDirty = pv1.add(pv2, REF_MC);
        BigDecimal expectedAccrued = new BigDecimal("150"); // 10000 * 0.06 * (90 / 360)
        BigDecimal expectedClean = expectedDirty.subtract(expectedAccrued, REF_MC);

        assertThat(result.futureCashFlowCount()).isEqualTo(2);
        assertThat(result.trace().unroundedDirtyPrice()).isCloseTo(expectedDirty, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.trace().unroundedAccruedInterest()).isCloseTo(expectedAccrued, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.trace().unroundedCleanPrice()).isCloseTo(expectedClean, within(HIGH_PRECISION_TOLERANCE));
        assertThat(result.accruedInterest()).isEqualByComparingTo("150.00");
        assertThat(result.dirtyPrice()).isEqualByComparingTo(expectedDirty.setScale(2, RoundingMode.HALF_EVEN));
        assertThat(result.cleanPrice()).isEqualByComparingTo(expectedClean.setScale(2, RoundingMode.HALF_EVEN));
        assertTraceAndIdentityInvariants(result);
    }

    // =========================================================================
    // TASK 2: Financial & Structural Invariants
    // =========================================================================

    @Test
    void task2_positiveYieldCurveStrictlyDecreasesDirtyAndCleanPrices() {
        Bond bond = bond("INV-MONO", USD, "1000.00", LocalDate.of(2025, 2, 1), LocalDate.of(2030, 2, 1));
        BondTerms terms = terms("0.05", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        LocalDate valuationDate = LocalDate.of(2025, 5, 1);

        String[] yields = {"0.005", "0.02", "0.05", "0.08", "0.15"};
        BigDecimal prevDirty = null;
        BigDecimal prevClean = null;

        for (String y : yields) {
            ValuationRequest req = request("INV-MONO", valuationDate, y,
                    DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
            BondValuationResult res = engine.price(bond, terms, req);
            assertTraceAndIdentityInvariants(res);

            if (prevDirty != null) {
                assertThat(res.trace().unroundedDirtyPrice()).isLessThan(prevDirty);
                assertThat(res.trace().unroundedCleanPrice()).isLessThan(prevClean);
            }
            prevDirty = res.trace().unroundedDirtyPrice();
            prevClean = res.trace().unroundedCleanPrice();
        }
    }

    @Test
    void task2_zeroYieldProducesUnitDiscountFactorsAndUndiscountedCashFlowSum() {
        Bond bond = bond("INV-ZERO-Y", USD, "1000.00", LocalDate.of(2025, 1, 15), LocalDate.of(2028, 1, 15));
        BondTerms terms = terms("0.04", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);

        // Mid-period valuation leaving 5 remaining semiannual coupons ($20 each) + $1000 principal = $1100.00
        ValuationRequest req = request("INV-ZERO-Y", LocalDate.of(2025, 10, 15), "0.00",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        BondValuationResult res = engine.price(bond, terms, req);

        assertThat(res.futureCashFlowCount()).isEqualTo(5);
        for (PricingTraceEntry entry : res.trace().entries()) {
            assertThat(entry.discountFactor()).isEqualByComparingTo(BigDecimal.ONE);
            assertThat(entry.presentValue()).isEqualByComparingTo(entry.totalCashFlow());
        }
        assertThat(res.dirtyPrice()).isEqualByComparingTo("1100.00");
        assertThat(res.accruedInterest()).isEqualByComparingTo("10.00");
        assertThat(res.cleanPrice()).isEqualByComparingTo("1090.00");
        assertTraceAndIdentityInvariants(res);
    }

    @Test
    void task2_negativePeriodicYieldsProduceFinitePositiveDiscountFactorsGreaterThanOne() {
        Bond bond = bond("INV-NEG-Y", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        BondTerms semiTerms = terms("0.04", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        ValuationRequest semiReq = request("INV-NEG-Y", LocalDate.of(2025, 1, 1), "-0.50",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);

        BondValuationResult semiRes = engine.price(bond, semiTerms, semiReq);
        assertTraceAndIdentityInvariants(semiRes);
        for (PricingTraceEntry entry : semiRes.trace().entries()) {
            assertThat(entry.discountFactor()).isGreaterThan(BigDecimal.ONE);
        }
        // Undiscounted sum = 4 * 20 + 1000 = 1080; with negative yield DF > 1, dirtyPrice > 1080
        assertThat(semiRes.trace().unroundedDirtyPrice()).isGreaterThan(new BigDecimal("1080"));
    }

    @Test
    void task2_couponPaymentDateExcludesSettledFlowAndZeroesAccruedAndMaturityIsZeroPostPayment() {
        Bond bond = bond("INV-DATES", USD, "1000.00", LocalDate.of(2025, 1, 15), LocalDate.of(2026, 7, 15));
        BondTerms terms = terms("0.06", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);

        // On first coupon date 2025-07-15, only 2026-01-15 and 2026-07-15 remain
        BondValuationResult onCouponDate = engine.price(
                bond,
                terms,
                request("INV-DATES", LocalDate.of(2025, 7, 15), "0.06",
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL)
        );
        assertThat(onCouponDate.futureCashFlowCount()).isEqualTo(2);
        assertThat(onCouponDate.trace().entries().get(0).paymentDate()).isEqualTo(LocalDate.of(2026, 1, 15));
        assertThat(onCouponDate.accruedInterest()).isEqualByComparingTo("0.00");
        assertThat(onCouponDate.dirtyPrice()).isEqualByComparingTo("1000.00");
        assertThat(onCouponDate.cleanPrice()).isEqualByComparingTo("1000.00");
        assertTraceAndIdentityInvariants(onCouponDate);

        // On maturity date 2026-07-15, post-payment convention produces zero future flows and zero prices
        BondValuationResult onMaturity = engine.price(
                bond,
                terms,
                request("INV-DATES", LocalDate.of(2026, 7, 15), "0.06",
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL)
        );
        assertThat(onMaturity.futureCashFlowCount()).isZero();
        assertThat(onMaturity.dirtyPrice()).isEqualByComparingTo("0.00");
        assertThat(onMaturity.accruedInterest()).isEqualByComparingTo("0.00");
        assertThat(onMaturity.cleanPrice()).isEqualByComparingTo("0.00");
        assertTraceAndIdentityInvariants(onMaturity);
    }

    // =========================================================================
    // TASK 3: Metamorphic Properties
    // =========================================================================

    @Test
    void task3_doublingFaceValueDoublesCashFlowsAndPricesWithinMonetaryRoundingTolerance() {
        Bond smallBond = bond("META-SCALE-1", USD, "1000.00", LocalDate.of(2025, 3, 15), LocalDate.of(2028, 3, 15));
        Bond largeBond = bond("META-SCALE-2", USD, "2000.00", LocalDate.of(2025, 3, 15), LocalDate.of(2028, 3, 15));
        BondTerms terms = terms("0.0525", CouponFrequency.SEMIANNUAL, DayCountConvention.ACT_ACT_ISDA, CompoundingConvention.SEMIANNUAL);
        LocalDate valDate = LocalDate.of(2025, 5, 20);

        BondValuationResult smallRes = engine.price(smallBond, terms,
                request("META-SCALE-1", valDate, "0.0475", DayCountConvention.ACT_ACT_ISDA, CompoundingConvention.SEMIANNUAL));
        BondValuationResult largeRes = engine.price(largeBond, terms,
                request("META-SCALE-2", valDate, "0.0475", DayCountConvention.ACT_ACT_ISDA, CompoundingConvention.SEMIANNUAL));

        assertThat(largeRes.futureCashFlowCount()).isEqualTo(smallRes.futureCashFlowCount());

        // Each scheduled cash flow rounds independently to 0.01, so scaling PV by 2 can differ by at most a few cents
        BigDecimal two = new BigDecimal("2");
        assertThat(largeRes.dirtyPrice().subtract(smallRes.dirtyPrice().multiply(two)).abs())
                .isLessThanOrEqualTo(new BigDecimal("0.05"));
        assertThat(largeRes.accruedInterest().subtract(smallRes.accruedInterest().multiply(two)).abs())
                .isLessThanOrEqualTo(new BigDecimal("0.02"));
        assertThat(largeRes.cleanPrice().subtract(smallRes.cleanPrice().multiply(two)).abs())
                .isLessThanOrEqualTo(new BigDecimal("0.05"));

        // With round-friendly 6% semiannual coupons on 30/360 US ($30 vs $60), unrounded scale factor is exact 2x
        Bond exactSmall = bond("META-EXACT-1", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        Bond exactLarge = bond("META-EXACT-2", USD, "2000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        BondTerms exactTerms = terms("0.06", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        BondValuationResult exactSmallRes = engine.price(exactSmall, exactTerms,
                request("META-EXACT-1", LocalDate.of(2025, 4, 1), "0.07", DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL));
        BondValuationResult exactLargeRes = engine.price(exactLarge, exactTerms,
                request("META-EXACT-2", LocalDate.of(2025, 4, 1), "0.07", DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL));

        assertThat(exactLargeRes.trace().unroundedDirtyPrice())
                .isCloseTo(exactSmallRes.trace().unroundedDirtyPrice().multiply(two, REF_MC), within(HIGH_PRECISION_TOLERANCE));
        assertThat(exactLargeRes.trace().unroundedAccruedInterest())
                .isCloseTo(exactSmallRes.trace().unroundedAccruedInterest().multiply(two, REF_MC), within(HIGH_PRECISION_TOLERANCE));
        assertThat(exactLargeRes.trace().unroundedCleanPrice())
                .isCloseTo(exactSmallRes.trace().unroundedCleanPrice().multiply(two, REF_MC), within(HIGH_PRECISION_TOLERANCE));
    }

    @Test
    void task3_higherCouponRateStrictlyIncreasesPriceWhenYieldIsHeldConstant() {
        Bond bond = bond("META-COUPON", USD, "1000.00", LocalDate.of(2025, 1, 15), LocalDate.of(2029, 1, 15));
        LocalDate valDate = LocalDate.of(2025, 7, 15);
        ValuationRequest req = request("META-COUPON", valDate, "0.06",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);

        BondValuationResult lowCoupon = engine.price(bond,
                terms("0.03", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL), req);
        BondValuationResult highCoupon = engine.price(bond,
                terms("0.08", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL), req);

        assertThat(highCoupon.trace().unroundedDirtyPrice()).isGreaterThan(lowCoupon.trace().unroundedDirtyPrice());
        assertThat(highCoupon.trace().unroundedCleanPrice()).isGreaterThan(lowCoupon.trace().unroundedCleanPrice());
    }

    @Test
    void task3_higherYieldStrictlyDecreasesPriceForPositiveCashFlows() {
        Bond bond = bond("META-YIELD", USD, "1000.00", LocalDate.of(2025, 1, 15), LocalDate.of(2029, 1, 15));
        BondTerms terms = terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        LocalDate valDate = LocalDate.of(2025, 4, 15);

        BondValuationResult lowerYield = engine.price(bond, terms,
                request("META-YIELD", valDate, "0.04", DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL));
        BondValuationResult higherYield = engine.price(bond, terms,
                request("META-YIELD", valDate, "0.045", DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL));

        assertThat(higherYield.trace().unroundedDirtyPrice()).isLessThan(lowerYield.trace().unroundedDirtyPrice());
        assertThat(higherYield.trace().unroundedCleanPrice()).isLessThan(lowerYield.trace().unroundedCleanPrice());
    }

    @Test
    void task3_movingValuationDateForwardWithinCouponPeriodStrictlyIncreasesAccruedInterest() {
        Bond bond = bond("META-ACCRUAL", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        BondTerms terms = terms("0.06", CouponFrequency.SEMIANNUAL, DayCountConvention.ACT_365_FIXED, CompoundingConvention.SEMIANNUAL);

        LocalDate[] datesWithinFirstPeriod = {
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2025, 2, 1),
                LocalDate.of(2025, 4, 15),
                LocalDate.of(2025, 6, 30)
        };

        BigDecimal prevAccrued = null;
        for (LocalDate date : datesWithinFirstPeriod) {
            BondValuationResult res = engine.price(bond, terms,
                    request("META-ACCRUAL", date, "0.06", DayCountConvention.ACT_365_FIXED, CompoundingConvention.SEMIANNUAL));
            if (prevAccrued != null) {
                assertThat(res.trace().unroundedAccruedInterest()).isGreaterThan(prevAccrued);
            }
            prevAccrued = res.trace().unroundedAccruedInterest();
        }
    }

    @Test
    void task3_equivalentAnnualSemiannualAndContinuousYieldsProduceIdenticalDirtyPrices() {
        // Effective rate equivalence on 30/360 US timeline:
        // y_semi = 0.06 => (1 + y_semi/2)^2 = 1.03^2 = 1.0609 => equivalent y_annual = 0.0609
        // and continuous y_cont = 2 * ln(1.03)
        Bond bond = bond("META-EQUIV", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1));
        BondTerms terms = terms("0.05", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        LocalDate valDate = LocalDate.of(2025, 4, 1);

        BondValuationResult semiRes = engine.price(bond, terms,
                request("META-EQUIV", valDate, "0.06", DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL));
        BondValuationResult annualRes = engine.price(bond, terms,
                request("META-EQUIV", valDate, "0.0609", DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL));

        assertThat(annualRes.trace().unroundedDirtyPrice())
                .isCloseTo(semiRes.trace().unroundedDirtyPrice(), within(HIGH_PRECISION_TOLERANCE));
        assertThat(annualRes.dirtyPrice()).isEqualByComparingTo(semiRes.dirtyPrice());

        BigDecimal equivalentContinuousYield = new BigDecimal(Double.toString(2.0 * Math.log(1.03)));
        BondValuationResult contRes = engine.price(bond, terms,
                request("META-EQUIV", valDate, equivalentContinuousYield.toPlainString(),
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.CONTINUOUS));

        assertThat(contRes.trace().unroundedDirtyPrice().doubleValue())
                .isCloseTo(semiRes.trace().unroundedDirtyPrice().doubleValue(), org.assertj.core.data.Offset.offset(1e-10));
        assertThat(contRes.dirtyPrice()).isEqualByComparingTo(semiRes.dirtyPrice());
    }

    // =========================================================================
    // TASK 4: Boundary & Robustness Tests
    // =========================================================================

    @Test
    void task4_oneDayToMaturityPricesAccurately() {
        // 1-year 7.3% annual USD 1000 bond valued 1 day before maturity on ACT/365 FIXED
        Bond bond = bond("BND-1DAY", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1));
        BondTerms terms = terms("0.073", CouponFrequency.ANNUAL, DayCountConvention.ACT_365_FIXED, CompoundingConvention.ANNUAL);
        LocalDate valDate = LocalDate.of(2025, 12, 31);

        BondValuationResult res = engine.price(bond, terms,
                request("BND-1DAY", valDate, "0.05", DayCountConvention.ACT_365_FIXED, CompoundingConvention.ANNUAL));

        assertThat(res.futureCashFlowCount()).isEqualTo(1);
        PricingTraceEntry finalEntry = res.trace().entries().get(0);
        // 1 / 365 (Phase 4 DayCountCalculator outputs scale 16)
        BigDecimal expectedT = BigDecimal.ONE.divide(new BigDecimal("365"), REF_MC);
        assertThat(finalEntry.yearFraction()).isCloseTo(expectedT, within(DAY_COUNT_SCALE_16_TOLERANCE));
        // Double ref for 1.05^(-1/365)
        double expectedDf = Math.pow(1.05, -1.0 / 365.0);
        assertThat(finalEntry.discountFactor().doubleValue())
                .isCloseTo(expectedDf, org.assertj.core.data.Offset.offset(DOUBLE_REF_TOLERANCE));
        // Accrued 364/365 * 73.00 = 72.80
        assertThat(res.accruedInterest()).isEqualByComparingTo("72.80");
        assertTraceAndIdentityInvariants(res);
    }

    @Test
    void task4_nearLimitNegativeYieldsSucceedAndZeroOrNegativeBasesFailWithDomainValidationException() {
        Bond bond = bond("BND-NEGLIM", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1));

        // Near-limit positive compounding bases succeed without overflow or NaN
        assertFinitePositivePricing(bond, CouponFrequency.ANNUAL, CompoundingConvention.ANNUAL, "-0.999999");
        assertFinitePositivePricing(bond, CouponFrequency.QUARTERLY, CompoundingConvention.QUARTERLY, "-3.999");
        assertFinitePositivePricing(bond, CouponFrequency.MONTHLY, CompoundingConvention.MONTHLY, "-11.999");

        // Zero or negative periodic compounding base (1 + y/m <= 0) must be rejected via engine
        assertRejectedYield(bond, CouponFrequency.ANNUAL, CompoundingConvention.ANNUAL, "-1.00");
        assertRejectedYield(bond, CouponFrequency.SEMIANNUAL, CompoundingConvention.SEMIANNUAL, "-2.00");
        assertRejectedYield(bond, CouponFrequency.QUARTERLY, CompoundingConvention.QUARTERLY, "-4.00");
        assertRejectedYield(bond, CouponFrequency.MONTHLY, CompoundingConvention.MONTHLY, "-12.00");
        assertRejectedYield(bond, CouponFrequency.SEMIANNUAL, CompoundingConvention.SEMIANNUAL, "-2.50");
    }

    @Test
    void task4_extremeFaceValueAndHighPrecisionYieldInputsPreserveExactPrecision() {
        // $1 trillion face value priced with high-precision decimal yield and coupon
        Bond bond = bond("BND-TRILLION", USD, "1000000000000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        BondTerms terms = terms("0.0425", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        ValuationRequest req = request("BND-TRILLION", LocalDate.of(2025, 1, 1), "0.0425",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);

        BondValuationResult parRes = engine.price(bond, terms, req);
        assertThat(parRes.dirtyPrice()).isEqualByComparingTo("1000000000000.00");
        assertThat(parRes.cleanPrice()).isEqualByComparingTo("1000000000000.00");
        assertTraceAndIdentityInvariants(parRes);
    }

    @Test
    void task4_currencyPrecisionEdgesHandleZeroAndThreeDecimalsAndRejectUnsupportedCurrency() {
        // JPY (0 fraction digits)
        Bond jpyBond = bond("BND-JPY", JPY, "100000", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1));
        BondTerms jpyTerms = terms("0.015", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        BondValuationResult jpyRes = engine.price(jpyBond, jpyTerms,
                request("BND-JPY", LocalDate.of(2025, 4, 1), "0.02", DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL));
        assertThat(jpyRes.dirtyPrice().scale()).isZero();
        assertThat(jpyRes.accruedInterest().scale()).isZero();
        assertThat(jpyRes.cleanPrice().scale()).isZero();

        // BHD (3 fraction digits)
        Bond bhdBond = bond("BND-BHD", BHD, "1000.000", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1));
        BondTerms bhdTerms = terms("0.04", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        BondValuationResult bhdRes = engine.price(bhdBond, bhdTerms,
                request("BND-BHD", LocalDate.of(2025, 4, 1), "0.05", DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL));
        assertThat(bhdRes.dirtyPrice().scale()).isEqualTo(3);
        assertThat(bhdRes.accruedInterest().scale()).isEqualTo(3);
        assertThat(bhdRes.cleanPrice().scale()).isEqualTo(3);

        // XXX (no standard decimal fraction digits, getDefaultFractionDigits() == -1) -> rejected
        Bond xxxBond = bond("BND-XXX", XXX, "1000", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1));
        assertThatThrownBy(() -> engine.price(xxxBond, jpyTerms,
                request("BND-XXX", LocalDate.of(2025, 1, 1), "0.02", DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL)))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("fraction digits");
    }

    @Test
    void task4_publicApisRejectNullMismatchedMarketDataAndMalformedSchedules() {
        Bond bond = bond("BND-ERR", USD, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        BondTerms terms = terms("0.05", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        LocalDate valDate = LocalDate.of(2025, 7, 1);
        ValuationRequest refReq = new ValuationRequest(
                "BND-ERR", valDate, null, "OBS-1",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL
        );

        // BondPricingEngine null checks & MarketData mismatches
        assertThatThrownBy(() -> engine.price(null, terms, refReq))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> engine.price(bond, terms, null))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> engine.price(bond, terms, refReq, null))
                .isInstanceOf(DomainValidationException.class);

        MarketData wrongCurrency = new MarketData("OBS-1", valDate, new BigDecimal("0.05"), JPY, "BND-ERR");
        assertThatThrownBy(() -> engine.price(bond, terms, refReq, wrongCurrency))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("currency");

        MarketData wrongDate = new MarketData("OBS-1", valDate.plusDays(1), new BigDecimal("0.05"), USD, "BND-ERR");
        assertThatThrownBy(() -> engine.price(bond, terms, refReq, wrongDate))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("observationDate");

        MarketData wrongObsId = new MarketData("OBS-OTHER", valDate, new BigDecimal("0.05"), USD, "BND-ERR");
        assertThatThrownBy(() -> engine.price(bond, terms, refReq, wrongObsId))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("observationId");

        // PresentValueCalculator rejects empty or non-chronological schedules
        PresentValueCalculator pvCalc = new PresentValueCalculator();
        CashFlow cfLater = new CashFlow(
                LocalDate.of(2026, 1, 1), LocalDate.of(2025, 7, 1), LocalDate.of(2026, 1, 1),
                new BigDecimal("25"), BigDecimal.ZERO, new BigDecimal("25"));
        CashFlow cfEarlier = new CashFlow(
                LocalDate.of(2025, 7, 1), LocalDate.of(2025, 1, 1), LocalDate.of(2025, 7, 1),
                new BigDecimal("25"), BigDecimal.ZERO, new BigDecimal("25"));

        assertThatThrownBy(() -> pvCalc.calculate(List.of(), valDate, new BigDecimal("0.05"),
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> pvCalc.calculate(List.of(cfLater, cfEarlier), valDate, new BigDecimal("0.05"),
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("chronologically");

        // AccruedInterestCalculator rejects out-of-period dates and nulls
        AccruedInterestCalculator accruedCalc = new AccruedInterestCalculator();
        assertThatThrownBy(() -> accruedCalc.calculateUnrounded(null, terms, List.of(cfEarlier), valDate))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> accruedCalc.calculateUnroundedForPeriod(
                bond, terms, LocalDate.of(2025, 7, 1), LocalDate.of(2026, 1, 1), LocalDate.of(2025, 6, 30)))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> accruedCalc.calculateUnroundedForPeriod(
                bond, terms, LocalDate.of(2025, 7, 1), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2)))
                .isInstanceOf(DomainValidationException.class);
    }

    // =========================================================================
    // Helpers & Shared Invariant Assertions
    // =========================================================================

    private void assertFinitePositivePricing(
            Bond bond,
            CouponFrequency freq,
            CompoundingConvention comp,
            String yield) {
        BondTerms terms = terms("0.04", freq, DayCountConvention.THIRTY_360_US, comp);
        BondValuationResult res = engine.price(bond, terms,
                request(bond.bondId(), bond.issueDate(), yield, DayCountConvention.THIRTY_360_US, comp));
        assertThat(res.dirtyPrice()).isGreaterThan(BigDecimal.ZERO);
        assertTraceAndIdentityInvariants(res);
    }

    private void assertRejectedYield(
            Bond bond,
            CouponFrequency freq,
            CompoundingConvention comp,
            String yield) {
        BondTerms terms = terms("0.04", freq, DayCountConvention.THIRTY_360_US, comp);
        ValuationRequest req = request(bond.bondId(), bond.issueDate(), yield, DayCountConvention.THIRTY_360_US, comp);
        assertThatThrownBy(() -> engine.price(bond, terms, req))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("must be strictly positive");
    }

    private static void assertTraceAndIdentityInvariants(BondValuationResult result) {
        PricingTrace trace = result.trace();
        List<PricingTraceEntry> entries = trace.entries();

        assertThat(entries).hasSize(result.futureCashFlowCount());

        BigDecimal summedPv = BigDecimal.ZERO;
        LocalDate prevPaymentDate = null;
        for (PricingTraceEntry entry : entries) {
            assertThat(entry.accrualStartDate()).isBefore(entry.accrualEndDate());
            assertThat(entry.paymentDate()).isAfterOrEqualTo(entry.accrualEndDate());
            assertThat(entry.paymentDate()).isAfter(result.valuationDate());
            if (prevPaymentDate != null) {
                assertThat(entry.paymentDate()).isAfter(prevPaymentDate);
            }
            prevPaymentDate = entry.paymentDate();

            assertThat(entry.discountFactor()).isGreaterThan(BigDecimal.ZERO);
            assertThat(entry.presentValue()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
            summedPv = summedPv.add(entry.presentValue());
        }

        // Trace entries must sum to unrounded dirty price, and dirty - accrued == clean unrounded
        assertThat(summedPv).isEqualByComparingTo(trace.unroundedDirtyPrice());
        assertThat(trace.unroundedDirtyPrice().subtract(trace.unroundedAccruedInterest()))
                .isEqualByComparingTo(trace.unroundedCleanPrice());
    }

    private static Bond bond(String id, Currency currency, String faceValue, LocalDate issue, LocalDate maturity) {
        return new Bond(id, "Test Bond " + id, "BondX QA", currency, new BigDecimal(faceValue), issue, maturity);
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

    private static org.assertj.core.data.Offset<BigDecimal> within(BigDecimal offset) {
        return org.assertj.core.data.Offset.offset(offset);
    }
}
