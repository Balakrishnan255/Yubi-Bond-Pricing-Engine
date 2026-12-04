package com.bondx.engine.pricing;

import com.bondx.engine.schedule.RegularCashFlowScheduleGenerator;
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
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.data.Offset.offset;

class BondPricingEngineTest {

    private static final Currency USD = Currency.getInstance("USD");
    private static final BigDecimal ROUNDING_TOLERANCE = new BigDecimal("0.01");

    private final BondPricingEngine engine = new BondPricingEngine();
    private final RegularCashFlowScheduleGenerator scheduleGenerator = new RegularCashFlowScheduleGenerator();
    private final AccruedInterestCalculator accruedCalculator = new AccruedInterestCalculator();

    @Test
    void pricesAnnualSemiannualAndQuarterlyBondsOnIssueDate() {
        // Annual 6% bond valued at 6% on issue date -> clean = dirty = 1000.00
        Bond annualBond = bond("BOND-ANN", "1000", LocalDate.of(2025, 1, 15), LocalDate.of(2028, 1, 15));
        BondTerms annualTerms = terms("0.06", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        ValuationRequest annualReq = new ValuationRequest(
                "BOND-ANN", LocalDate.of(2025, 1, 15), new BigDecimal("0.06"), null,
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL
        );

        BondValuationResult annualResult = engine.price(annualBond, annualTerms, annualReq);
        assertThat(annualResult.futureCashFlowCount()).isEqualTo(3);
        assertThat(annualResult.dirtyPrice()).isEqualTo(new BigDecimal("1000.00"));
        assertThat(annualResult.accruedInterest()).isEqualTo(new BigDecimal("0.00"));
        assertThat(annualResult.cleanPrice()).isEqualTo(new BigDecimal("1000.00"));
        assertCoreInvariants(annualBond, annualTerms, annualResult);

        // Semiannual 8% bond valued at 8% semiannual on issue date -> clean = dirty = 1000.00
        Bond semiBond = bond("BOND-SEMI", "1000", LocalDate.of(2025, 1, 15), LocalDate.of(2027, 1, 15));
        BondTerms semiTerms = terms("0.08", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        ValuationRequest semiReq = new ValuationRequest(
                "BOND-SEMI", LocalDate.of(2025, 1, 15), new BigDecimal("0.08"), null,
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL
        );

        BondValuationResult semiResult = engine.price(semiBond, semiTerms, semiReq);
        assertThat(semiResult.futureCashFlowCount()).isEqualTo(4);
        assertThat(semiResult.dirtyPrice()).isEqualTo(new BigDecimal("1000.00"));
        assertThat(semiResult.accruedInterest()).isEqualTo(new BigDecimal("0.00"));
        assertThat(semiResult.cleanPrice()).isEqualTo(new BigDecimal("1000.00"));
        assertCoreInvariants(semiBond, semiTerms, semiResult);

        // Quarterly 6% $10,000 bond valued at 8% quarterly -> 9809.61
        Bond qtrBond = bond("BOND-QTR", "10000", LocalDate.of(2025, 1, 15), LocalDate.of(2026, 1, 15));
        BondTerms qtrTerms = terms("0.06", CouponFrequency.QUARTERLY, DayCountConvention.THIRTY_360_US, CompoundingConvention.QUARTERLY);
        ValuationRequest qtrReq = new ValuationRequest(
                "BOND-QTR", LocalDate.of(2025, 1, 15), new BigDecimal("0.08"), null,
                DayCountConvention.THIRTY_360_US, CompoundingConvention.QUARTERLY
        );

        BondValuationResult qtrResult = engine.price(qtrBond, qtrTerms, qtrReq);
        assertThat(qtrResult.futureCashFlowCount()).isEqualTo(4);
        assertThat(qtrResult.dirtyPrice()).isEqualTo(new BigDecimal("9809.61"));
        assertThat(qtrResult.accruedInterest()).isEqualTo(new BigDecimal("0.00"));
        assertThat(qtrResult.cleanPrice()).isEqualTo(new BigDecimal("9809.61"));
        assertCoreInvariants(qtrBond, qtrTerms, qtrResult);
    }

    @Test
    void pricesBetweenCouponDatesSeparatingDirtyAccruedAndCleanPrice() {
        Bond bond = bond("BOND-MID", "1000", LocalDate.of(2025, 1, 15), LocalDate.of(2026, 1, 15));
        BondTerms terms = terms("0.06", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        ValuationRequest req = new ValuationRequest(
                "BOND-MID", LocalDate.of(2025, 7, 15), new BigDecimal("0.06"), null,
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL
        );

        // t = 0.5: dirty = 1060 / 1.06^0.5 = 1029.563014... -> 1029.56; accrued = 30.00; clean = 999.56
        BondValuationResult result = engine.price(bond, terms, req);

        assertThat(result.futureCashFlowCount()).isEqualTo(1);
        assertThat(result.dirtyPrice()).isEqualTo(new BigDecimal("1029.56"));
        assertThat(result.accruedInterest()).isEqualTo(new BigDecimal("30.00"));
        assertThat(result.cleanPrice()).isEqualTo(new BigDecimal("999.56"));
        assertCoreInvariants(bond, terms, result);
    }

    @Test
    void excludesAlreadyPaidCashFlowsOnCouponDateAndAtMaturity() {
        Bond bond = bond("BOND-COUP-DATE", "1000", LocalDate.of(2025, 1, 15), LocalDate.of(2027, 1, 15));
        BondTerms terms = terms("0.06", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);

        // Valuation exactly on first coupon payment date 2026-01-15:
        // Period 1 (2026-01-15) excluded; only Period 2 (2027-01-15) remains; accrued resets to 0.00.
        ValuationRequest onCouponDate = new ValuationRequest(
                "BOND-COUP-DATE", LocalDate.of(2026, 1, 15), new BigDecimal("0.06"), null,
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL
        );
        BondValuationResult couponDateResult = engine.price(bond, terms, onCouponDate);
        assertThat(couponDateResult.futureCashFlowCount()).isEqualTo(1);
        assertThat(couponDateResult.trace().entries().get(0).paymentDate()).isEqualTo(LocalDate.of(2027, 1, 15));
        assertThat(couponDateResult.accruedInterest()).isEqualTo(new BigDecimal("0.00"));
        assertThat(couponDateResult.dirtyPrice()).isEqualTo(new BigDecimal("1000.00"));
        assertThat(couponDateResult.cleanPrice()).isEqualTo(new BigDecimal("1000.00"));
        assertCoreInvariants(bond, terms, couponDateResult);

        // Valuation at maturity 2027-01-15: all flows paid -> dirty = clean = accrued = 0.00
        ValuationRequest atMaturity = new ValuationRequest(
                "BOND-COUP-DATE", LocalDate.of(2027, 1, 15), new BigDecimal("0.06"), null,
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL
        );
        BondValuationResult maturityResult = engine.price(bond, terms, atMaturity);
        assertThat(maturityResult.futureCashFlowCount()).isZero();
        assertThat(maturityResult.dirtyPrice()).isEqualTo(new BigDecimal("0.00"));
        assertThat(maturityResult.accruedInterest()).isEqualTo(new BigDecimal("0.00"));
        assertThat(maturityResult.cleanPrice()).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    void computesLeapYearAccruedInterestAndPeriodBoundaryInvariants() {
        // 2024 leap year: 10000 * 0.0732 * (60 / 366) = 120.00 on 2024-03-01
        Bond leapBond = bond("BOND-LEAP", "10000", LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1));
        BondTerms leapTerms = terms("0.0732", CouponFrequency.ANNUAL, DayCountConvention.ACT_ACT_ISDA, CompoundingConvention.ANNUAL);
        ValuationRequest req = new ValuationRequest(
                "BOND-LEAP", LocalDate.of(2024, 3, 1), new BigDecimal("0.05"), null,
                DayCountConvention.ACT_ACT_ISDA, CompoundingConvention.ANNUAL
        );

        BondValuationResult result = engine.price(leapBond, leapTerms, req);

        assertThat(result.accruedInterest()).isEqualTo(new BigDecimal("120.00"));
        assertCoreInvariants(leapBond, leapTerms, result);

        // Accrued interest at period start = 0; at period end = full coupon accrual (732.00)
        assertThat(accruedCalculator.calculateUnroundedForPeriod(
                leapBond, leapTerms, LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1), LocalDate.of(2024, 1, 1)))
                .isEqualByComparingTo("0");
        assertThat(accruedCalculator.calculateUnroundedForPeriod(
                leapBond, leapTerms, LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 1)))
                .isEqualByComparingTo("732.00");
    }

    @Test
    void pricesBondWithNegativeMarketYieldAndViaMarketDataReference() {
        Bond bond = bond("BOND-NEG", "1000", LocalDate.of(2025, 1, 15), LocalDate.of(2026, 1, 15));
        BondTerms terms = terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        MarketData marketData = new MarketData(
                "OBS-NEG-1",
                LocalDate.of(2025, 1, 15),
                new BigDecimal("-0.01"),
                USD,
                "BOND-NEG"
        );
        ValuationRequest req = new ValuationRequest(
                "BOND-NEG", LocalDate.of(2025, 1, 15), null, "OBS-NEG-1",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL
        );

        // 1050 / 0.99 = 1060.606060... -> 1060.61
        BondValuationResult result = engine.price(bond, terms, req, marketData);

        assertThat(result.marketYield()).isEqualByComparingTo("-0.01");
        assertThat(result.dirtyPrice()).isEqualTo(new BigDecimal("1060.61"));
        assertThat(result.cleanPrice()).isEqualTo(new BigDecimal("1060.61"));
        assertThat(result.accruedInterest()).isEqualTo(new BigDecimal("0.00"));
        assertCoreInvariants(bond, terms, result);
    }

    @Test
    void guaranteesDeterminismImmutabilityAndRejectsInvalidValuationRequests() {
        Bond bond = bond("BOND-INV", "1000", LocalDate.of(2025, 1, 15), LocalDate.of(2027, 1, 15));
        BondTerms terms = terms("0.05", CouponFrequency.SEMIANNUAL, DayCountConvention.ACT_365_FIXED, CompoundingConvention.SEMIANNUAL);
        ValuationRequest req = new ValuationRequest(
                "BOND-INV", LocalDate.of(2025, 4, 10), new BigDecimal("0.055"), null,
                DayCountConvention.ACT_365_FIXED, CompoundingConvention.SEMIANNUAL
        );

        BondValuationResult first = engine.price(bond, terms, req);
        BondValuationResult second = engine.price(bond, terms, req);
        assertThat(first).isEqualTo(second);
        assertCoreInvariants(bond, terms, first);
        assertThatThrownBy(() -> first.trace().entries().clear())
                .isInstanceOf(UnsupportedOperationException.class);

        // Before issue date
        ValuationRequest beforeIssue = new ValuationRequest(
                "BOND-INV", LocalDate.of(2025, 1, 14), new BigDecimal("0.05"), null,
                DayCountConvention.ACT_365_FIXED, CompoundingConvention.SEMIANNUAL
        );
        assertThatThrownBy(() -> engine.price(bond, terms, beforeIssue))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("valuationDate");

        // After maturity date
        ValuationRequest afterMaturity = new ValuationRequest(
                "BOND-INV", LocalDate.of(2027, 1, 16), new BigDecimal("0.05"), null,
                DayCountConvention.ACT_365_FIXED, CompoundingConvention.SEMIANNUAL
        );
        assertThatThrownBy(() -> engine.price(bond, terms, afterMaturity))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("maturityDate");

        // Mismatched bondId
        ValuationRequest wrongBond = new ValuationRequest(
                "OTHER-BOND", LocalDate.of(2025, 4, 10), new BigDecimal("0.05"), null,
                DayCountConvention.ACT_365_FIXED, CompoundingConvention.SEMIANNUAL
        );
        assertThatThrownBy(() -> engine.price(bond, terms, wrongBond))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("bondId");

        // Missing marketYield when pricing without MarketData
        ValuationRequest refOnly = new ValuationRequest(
                "BOND-INV", LocalDate.of(2025, 4, 10), null, "OBS-1",
                DayCountConvention.ACT_365_FIXED, CompoundingConvention.SEMIANNUAL
        );
        assertThatThrownBy(() -> engine.price(bond, terms, refOnly))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("marketYield");
    }

    @Test
    void usesBondTermsDayCountForAccrualAndValuationRequestDayCountForDiscounting() {
        Bond bond = bond("BOND-SPLIT-DCC", "1000", LocalDate.of(2025, 1, 15), LocalDate.of(2026, 1, 15));
        BondTerms thirty360Terms = terms(
                "0.06",
                CouponFrequency.ANNUAL,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL
        );
        ValuationRequest act365DiscountReq = new ValuationRequest(
                "BOND-SPLIT-DCC",
                LocalDate.of(2025, 7, 15),
                new BigDecimal("0.06"),
                null,
                DayCountConvention.ACT_365_FIXED,
                CompoundingConvention.ANNUAL
        );

        BondValuationResult result = engine.price(bond, thirty360Terms, act365DiscountReq);

        // Accrued interest uses BondTerms THIRTY_360_US: 180/360 * 60 = 30.00 (not ACT_365_FIXED 29.75)
        assertThat(result.accruedInterest()).isEqualTo(new BigDecimal("30.00"));
        // Discount time t uses ValuationRequest ACT_365_FIXED: 184/365 = 0.5041095890410959
        assertThat(result.trace().entries().get(0).yearFraction())
                .isEqualTo(new BigDecimal("0.5041095890410959"));
        // 1060 / 1.06^(184/365) = 1029.3165... -> 1029.32 (not THIRTY_360_US 1029.56)
        assertThat(result.dirtyPrice()).isEqualTo(new BigDecimal("1029.32"));
        assertThat(result.cleanPrice()).isEqualTo(new BigDecimal("999.32"));
        assertCoreInvariants(bond, thirty360Terms, result);
    }

    @Test
    void matchesIndependentFiveYearEightPercentAnnualBondBenchmarkAtTenPercentYield() {
        // Face = 10,000, Coupon = 8% (800/yr), Maturity = 5y, Yield = 10% annual, Valuation = issue date
        // 800/1.1 + 800/1.1^2 + 800/1.1^3 + 800/1.1^4 + 10800/1.1^5 = 9241.8426461183103489...
        Bond benchmarkBond = bond("BOND-BENCH-5Y", "10000", LocalDate.of(2025, 1, 15), LocalDate.of(2030, 1, 15));
        BondTerms benchmarkTerms = terms(
                "0.08",
                CouponFrequency.ANNUAL,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL
        );
        ValuationRequest req = new ValuationRequest(
                "BOND-BENCH-5Y",
                LocalDate.of(2025, 1, 15),
                new BigDecimal("0.10"),
                null,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL
        );

        BondValuationResult result = engine.price(benchmarkBond, benchmarkTerms, req);

        assertThat(result.futureCashFlowCount()).isEqualTo(5);
        assertThat(result.trace().unroundedDirtyPrice())
                .isCloseTo(new BigDecimal("9241.8426461183103489"), offset(new BigDecimal("1E-15")));
        assertThat(result.dirtyPrice()).isEqualTo(new BigDecimal("9241.84"));
        assertThat(result.accruedInterest()).isEqualTo(new BigDecimal("0.00"));
        assertThat(result.cleanPrice()).isEqualTo(new BigDecimal("9241.84"));
        assertCoreInvariants(benchmarkBond, benchmarkTerms, result);
    }

    @Test
    void preservesExactUnroundedIdentityWhenIndependentRoundingProducesMinorUnitDifference() {
        // 1000 face, 5.2% annual ACT/360 -> 1-day accrued = 52/360 = 0.144444... -> rounds down to 0.14
        // Scheduled maturity payment = 1052.72, t = 364/360, y = 5% annual:
        // unroundedDirty = 1002.0471069... -> rounds up to 1002.05
        // unroundedClean = 1001.9026625... -> rounds down to 1001.90
        // roundedClean + roundedAccrued = 1002.04 (0.01 below roundedDirty), while unrounded identity is exact.
        Bond bond = bond("BOND-ROUND-TIE", "1000", LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1));
        BondTerms terms = terms(
                "0.052",
                CouponFrequency.ANNUAL,
                DayCountConvention.ACT_360,
                CompoundingConvention.ANNUAL
        );
        ValuationRequest req = new ValuationRequest(
                "BOND-ROUND-TIE",
                LocalDate.of(2025, 1, 2),
                new BigDecimal("0.05"),
                null,
                DayCountConvention.ACT_360,
                CompoundingConvention.ANNUAL
        );

        BondValuationResult result = engine.price(bond, terms, req);

        assertThat(result.dirtyPrice()).isEqualTo(new BigDecimal("1002.05"));
        assertThat(result.accruedInterest()).isEqualTo(new BigDecimal("0.14"));
        assertThat(result.cleanPrice()).isEqualTo(new BigDecimal("1001.90"));
        assertThat(result.dirtyPrice().subtract(result.cleanPrice().add(result.accruedInterest())))
                .isEqualTo(new BigDecimal("0.01"));
        assertCoreInvariants(bond, terms, result);
    }

    private void assertCoreInvariants(Bond bond, BondTerms terms, BondValuationResult result) {
        PricingTrace trace = result.trace();

        BigDecimal traceSum = trace.entries().stream()
                .map(PricingTraceEntry::presentValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        assertThat(traceSum).isEqualByComparingTo(trace.unroundedDirtyPrice());
        assertThat(trace.unroundedDirtyPrice().subtract(trace.unroundedAccruedInterest()))
                .isEqualByComparingTo(trace.unroundedCleanPrice());
        assertThat(result.cleanPrice().add(result.accruedInterest()))
                .isCloseTo(result.dirtyPrice(), offset(ROUNDING_TOLERANCE));

        List<CashFlow> expectedFuture = scheduleGenerator.generateSchedule(bond, terms).stream()
                .filter(cf -> cf.paymentDate().isAfter(result.valuationDate()))
                .toList();
        assertThat(trace.entries()).hasSameSizeAs(expectedFuture);
        for (int i = 0; i < expectedFuture.size(); i++) {
            CashFlow cf = expectedFuture.get(i);
            PricingTraceEntry entry = trace.entries().get(i);
            assertThat(entry.accrualStartDate()).isEqualTo(cf.accrualStartDate());
            assertThat(entry.accrualEndDate()).isEqualTo(cf.accrualEndDate());
            assertThat(entry.paymentDate()).isEqualTo(cf.paymentDate());
            assertThat(entry.couponAmount()).isEqualByComparingTo(cf.couponAmount());
            assertThat(entry.principalAmount()).isEqualByComparingTo(cf.principalAmount());
            assertThat(entry.totalCashFlow()).isEqualByComparingTo(cf.totalPaymentAmount());
        }
    }

    private static Bond bond(String id, String faceValue, LocalDate issueDate, LocalDate maturityDate) {
        return new Bond(id, "Bond " + id, "BondX", USD, new BigDecimal(faceValue), issueDate, maturityDate);
    }

    private static BondTerms terms(
            String rate,
            CouponFrequency frequency,
            DayCountConvention dayCount,
            CompoundingConvention compounding) {
        return new BondTerms(
                new CouponConfiguration(new BigDecimal(rate), frequency, CouponPaymentRule.REGULAR),
                dayCount,
                compounding,
                frequency
        );
    }
}
