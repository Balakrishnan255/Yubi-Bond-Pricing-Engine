package com.bondx.engine.schedule;

import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CashFlow;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CashFlowScheduleGeneratorTest {

    private static final Currency USD = Currency.getInstance("USD");
    private static final Currency JPY = Currency.getInstance("JPY");
    private final CashFlowScheduleGenerator generator = new RegularCashFlowScheduleGenerator();

    @Test
    void generatesAnnualCouponScheduleWithSingleFinalPrincipalRepayment() {
        Bond bond = new Bond(
                "BOND-ANN-1",
                "Annual Bullet 8%",
                "BondX Corp",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2028, 1, 15)
        );
        BondTerms terms = terms(
                "0.08",
                CouponFrequency.ANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL
        );

        List<CashFlow> schedule = generator.generateSchedule(bond, terms);

        assertThat(schedule).hasSize(3);
        assertThat(schedule.get(0)).isEqualTo(new CashFlow(
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 1, 15),
                new BigDecimal("80.00"),
                new BigDecimal("0.00"),
                new BigDecimal("80.00")
        ));
        assertThat(schedule.get(1)).isEqualTo(new CashFlow(
                LocalDate.of(2027, 1, 15),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2027, 1, 15),
                new BigDecimal("80.00"),
                new BigDecimal("0.00"),
                new BigDecimal("80.00")
        ));
        assertThat(schedule.get(2)).isEqualTo(new CashFlow(
                LocalDate.of(2028, 1, 15),
                LocalDate.of(2027, 1, 15),
                LocalDate.of(2028, 1, 15),
                new BigDecimal("80.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("1080.00")
        ));
    }

    @Test
    void generatesSemiannualCouponScheduleAndInvariants() {
        Bond bond = new Bond(
                "BOND-SEMI-1",
                "Semiannual 6%",
                "BondX Corp",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 5, 15),
                LocalDate.of(2027, 5, 15)
        );
        BondTerms terms = terms(
                "0.06",
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.SEMIANNUAL
        );

        List<CashFlow> schedule = generator.generateSchedule(bond, terms);

        assertThat(schedule).hasSize(4);
        assertThat(schedule).extracting(CashFlow::paymentDate).containsExactly(
                LocalDate.of(2025, 11, 15),
                LocalDate.of(2026, 5, 15),
                LocalDate.of(2026, 11, 15),
                LocalDate.of(2027, 5, 15)
        );
        assertThat(schedule.subList(0, 3)).allSatisfy(cf -> {
            assertThat(cf.couponAmount()).isEqualByComparingTo("30.00");
            assertThat(cf.principalAmount()).isEqualByComparingTo("0.00");
            assertThat(cf.totalPaymentAmount()).isEqualByComparingTo("30.00");
        });
        assertThat(schedule.get(3).couponAmount()).isEqualByComparingTo("30.00");
        assertThat(schedule.get(3).principalAmount()).isEqualByComparingTo("1000.00");
        assertThat(schedule.get(3).totalPaymentAmount()).isEqualByComparingTo("1030.00");
        assertContiguousChronologicalAndSinglePrincipal(bond, schedule);
    }

    @Test
    void generatesQuarterlyCouponSchedule() {
        Bond bond = new Bond(
                "BOND-QTR-1",
                "Quarterly 8%",
                "BondX Corp",
                USD,
                new BigDecimal("10000"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 1, 15)
        );
        BondTerms terms = terms(
                "0.08",
                CouponFrequency.QUARTERLY,
                CouponPaymentRule.REGULAR,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.QUARTERLY
        );

        List<CashFlow> schedule = generator.generateSchedule(bond, terms);

        assertThat(schedule).hasSize(4);
        assertThat(schedule).extracting(CashFlow::paymentDate).containsExactly(
                LocalDate.of(2025, 4, 15),
                LocalDate.of(2025, 7, 15),
                LocalDate.of(2025, 10, 15),
                LocalDate.of(2026, 1, 15)
        );
        assertThat(schedule.subList(0, 3)).allMatch(cf -> cf.couponAmount().compareTo(new BigDecimal("200.00")) == 0);
        assertThat(schedule.get(3).totalPaymentAmount()).isEqualByComparingTo("10200.00");
        assertContiguousChronologicalAndSinglePrincipal(bond, schedule);
    }

    @Test
    void generatesMonthlyCouponSchedule() {
        Bond bond = new Bond(
                "BOND-MON-1",
                "Monthly 6%",
                "BondX Corp",
                USD,
                new BigDecimal("12000"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 4, 15)
        );
        BondTerms terms = terms(
                "0.06",
                CouponFrequency.MONTHLY,
                CouponPaymentRule.REGULAR,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.MONTHLY
        );

        List<CashFlow> schedule = generator.generateSchedule(bond, terms);

        assertThat(schedule).hasSize(3);
        assertThat(schedule).extracting(CashFlow::paymentDate).containsExactly(
                LocalDate.of(2025, 2, 15),
                LocalDate.of(2025, 3, 15),
                LocalDate.of(2025, 4, 15)
        );
        assertThat(schedule.get(0).couponAmount()).isEqualByComparingTo("60.00");
        assertThat(schedule.get(1).couponAmount()).isEqualByComparingTo("60.00");
        assertThat(schedule.get(2).totalPaymentAmount()).isEqualByComparingTo("12060.00");
        assertContiguousChronologicalAndSinglePrincipal(bond, schedule);
    }

    @Test
    void computesCouponsUnderAct365FixedAct360ActActIsdaAndCurrencyScale() {
        Bond bondAct365 = new Bond(
                "BOND-365",
                "ACT/365 5%",
                "BondX Corp",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2026, 1, 1)
        );
        BondTerms termsAct365 = terms(
                "0.05",
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.ACT_365_FIXED,
                CompoundingConvention.SEMIANNUAL
        );

        List<CashFlow> act365Schedule = generator.generateSchedule(bondAct365, termsAct365);
        // 181/365 * 50 = 24.7945... -> 24.79; 184/365 * 50 = 25.2054... -> 25.21
        assertThat(act365Schedule.get(0).couponAmount()).isEqualTo(new BigDecimal("24.79"));
        assertThat(act365Schedule.get(1).couponAmount()).isEqualTo(new BigDecimal("25.21"));
        assertThat(act365Schedule.get(1).totalPaymentAmount()).isEqualTo(new BigDecimal("1025.21"));

        Bond bondAct360 = new Bond(
                "BOND-360",
                "ACT/360 6%",
                "BondX Corp",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2025, 7, 1)
        );
        BondTerms termsAct360 = terms(
                "0.06",
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.ACT_360,
                CompoundingConvention.SEMIANNUAL
        );
        List<CashFlow> act360Schedule = generator.generateSchedule(bondAct360, termsAct360);
        // 181/360 * 60 = 30.1666... -> 30.17
        assertThat(act360Schedule.get(0).couponAmount()).isEqualTo(new BigDecimal("30.17"));

        Bond bondActAct = new Bond(
                "BOND-ISDA",
                "ACT/ACT ISDA 5%",
                "BondX Corp",
                USD,
                new BigDecimal("10000"),
                LocalDate.of(2023, 7, 1),
                LocalDate.of(2024, 7, 1)
        );
        BondTerms termsActAct = terms(
                "0.05",
                CouponFrequency.ANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.ACT_ACT_ISDA,
                CompoundingConvention.ANNUAL
        );
        List<CashFlow> actActSchedule = generator.generateSchedule(bondActAct, termsActAct);
        // (184/365 + 182/366) * 500 = 1.0013773486039374 * 500 = 500.6886... -> 500.69
        assertThat(actActSchedule.get(0).couponAmount()).isEqualTo(new BigDecimal("500.69"));

        Bond jpyBond = new Bond(
                "BOND-JPY",
                "JPY Bond",
                "JGB",
                JPY,
                new BigDecimal("100000"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 1, 15)
        );
        BondTerms jpyTerms = terms(
                "0.015",
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.SEMIANNUAL
        );
        List<CashFlow> jpySchedule = generator.generateSchedule(jpyBond, jpyTerms);
        assertThat(jpySchedule.get(0).couponAmount()).isEqualTo(new BigDecimal("750"));
        assertThat(jpySchedule.get(1).totalPaymentAmount()).isEqualTo(new BigDecimal("100750"));
    }

    @Test
    void generatesMonthEndAndLeapYearScheduleUnderEndOfMonthRule() {
        Bond leapEomBond = new Bond(
                "BOND-EOM-LEAP",
                "EOM Leap Bond 4%",
                "BondX Corp",
                USD,
                new BigDecimal("10000"),
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2026, 2, 28)
        );
        BondTerms terms = terms(
                "0.04",
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.END_OF_MONTH,
                DayCountConvention.ACT_ACT_ISDA,
                CompoundingConvention.SEMIANNUAL
        );

        List<CashFlow> schedule = generator.generateSchedule(leapEomBond, terms);

        assertThat(schedule).hasSize(4);
        assertThat(schedule).extracting(CashFlow::paymentDate).containsExactly(
                LocalDate.of(2024, 8, 31),
                LocalDate.of(2025, 2, 28),
                LocalDate.of(2025, 8, 31),
                LocalDate.of(2026, 2, 28)
        );
        assertThat(schedule.get(0).couponAmount()).isEqualTo(new BigDecimal("201.09"));
        assertThat(schedule.get(1).couponAmount()).isEqualTo(new BigDecimal("197.99"));
        assertThat(schedule.get(2).couponAmount()).isEqualTo(new BigDecimal("201.64"));
        assertThat(schedule.get(3).couponAmount()).isEqualTo(new BigDecimal("198.36"));
        assertThat(schedule.get(3).totalPaymentAmount()).isEqualTo(new BigDecimal("10198.36"));
        assertContiguousChronologicalAndSinglePrincipal(leapEomBond, schedule);
    }

    @Test
    void supportsZeroCouponBondWithSinglePrincipalAtMaturity() {
        Bond zeroCouponBond = new Bond(
                "BOND-ZERO",
                "Zero Coupon",
                "BondX Corp",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2027, 1, 15)
        );
        BondTerms terms = terms(
                "0",
                CouponFrequency.ANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL
        );

        List<CashFlow> schedule = generator.generateSchedule(zeroCouponBond, terms);

        assertThat(schedule).hasSize(2);
        assertThat(schedule.get(0).totalPaymentAmount()).isEqualByComparingTo("0.00");
        assertThat(schedule.get(1).couponAmount()).isEqualByComparingTo("0.00");
        assertThat(schedule.get(1).principalAmount()).isEqualByComparingTo("1000.00");
        assertThat(schedule.get(1).totalPaymentAmount()).isEqualByComparingTo("1000.00");
    }

    @Test
    void rejectsNullInputsMismatchedFrequenciesStubsAndInvalidConfigurations() {
        Bond validBond = new Bond(
                "BOND-1",
                "Valid",
                "BondX",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2027, 1, 15)
        );
        BondTerms validTerms = terms(
                "0.05",
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.ACT_365_FIXED,
                CompoundingConvention.SEMIANNUAL
        );

        assertThatThrownBy(() -> generator.generateSchedule(null, validTerms))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("bond");

        assertThatThrownBy(() -> generator.generateSchedule(validBond, null))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("terms");

        BondTerms mismatchedFrequencyTerms = new BondTerms(
                new CouponConfiguration(new BigDecimal("0.05"), CouponFrequency.SEMIANNUAL, CouponPaymentRule.REGULAR),
                DayCountConvention.ACT_365_FIXED,
                CompoundingConvention.SEMIANNUAL,
                CouponFrequency.QUARTERLY
        );
        assertThatThrownBy(() -> generator.generateSchedule(validBond, mismatchedFrequencyTerms))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("Mismatched couponFrequency");

        // Irregular stub: 15 months under SEMIANNUAL
        Bond stubBond = new Bond(
                "BOND-STUB",
                "Stub",
                "BondX",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 4, 15)
        );
        assertThatThrownBy(() -> generator.generateSchedule(stubBond, validTerms))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("stub");

        // END_OF_MONTH rejected for non-month-end dates
        BondTerms eomTerms = terms(
                "0.05",
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.END_OF_MONTH,
                DayCountConvention.ACT_365_FIXED,
                CompoundingConvention.SEMIANNUAL
        );
        assertThatThrownBy(() -> generator.generateSchedule(validBond, eomTerms))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("END_OF_MONTH");

        // Unadjusted REGULAR stepping from 2025-02-28 back 12M lands on 2024-02-28 != 2024-02-29
        Bond leapToNonLeapRegular = new Bond(
                "BOND-REG-ALIGN",
                "Misaligned Regular",
                "BondX",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2025, 2, 28)
        );
        BondTerms annualRegular = terms(
                "0.05",
                CouponFrequency.ANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.ACT_ACT_ISDA,
                CompoundingConvention.ANNUAL
        );
        assertThatThrownBy(() -> generator.generateSchedule(leapToNonLeapRegular, annualRegular))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("REGULAR");

        // Currency without standard decimal fraction digits (XXX) rejected
        Bond xxxBond = new Bond(
                "BOND-XXX",
                "Pseudo Currency",
                "BondX",
                Currency.getInstance("XXX"),
                new BigDecimal("1000"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 1, 15)
        );
        assertThatThrownBy(() -> generator.generateSchedule(xxxBond, annualRegular))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("fraction digits");

        // Invalid issue/maturity dates rejected by Bond
        assertThatThrownBy(() -> new Bond(
                "BOND-BAD-DATE",
                "Bad Dates",
                "BondX",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2025, 1, 15)
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("maturityDate");
    }

    @Test
    void returnsDeterministicAndImmutableSchedulesForIdenticalInputs() {
        Bond bond = new Bond(
                "BOND-DET",
                "Deterministic 5%",
                "BondX",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 3, 31),
                LocalDate.of(2027, 3, 31)
        );
        BondTerms terms = terms(
                "0.05",
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.END_OF_MONTH,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.SEMIANNUAL
        );

        List<CashFlow> first = generator.generateSchedule(bond, terms);
        List<CashFlow> second = generator.generateSchedule(bond, terms);

        assertThat(first).isEqualTo(second);
        assertThatThrownBy(() -> first.remove(0))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> first.add(first.get(0)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void generatesQuarterlyAndMonthlyEndOfMonthSchedulesSpanningLeapAndNonLeapFebruary() {
        Bond quarterlyEomBond = new Bond(
                "BOND-EOM-QTR",
                "Quarterly EOM Across Leap Feb",
                "BondX Corp",
                USD,
                new BigDecimal("10000"),
                LocalDate.of(2023, 11, 30),
                LocalDate.of(2025, 2, 28)
        );
        BondTerms quarterlyEomTerms = terms(
                "0.08",
                CouponFrequency.QUARTERLY,
                CouponPaymentRule.END_OF_MONTH,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.QUARTERLY
        );

        List<CashFlow> quarterlySchedule = generator.generateSchedule(quarterlyEomBond, quarterlyEomTerms);

        assertThat(quarterlySchedule).hasSize(5);
        assertThat(quarterlySchedule).extracting(CashFlow::paymentDate).containsExactly(
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2024, 5, 31),
                LocalDate.of(2024, 8, 31),
                LocalDate.of(2024, 11, 30),
                LocalDate.of(2025, 2, 28)
        );
        assertThat(quarterlySchedule).allSatisfy(cf -> {
            assertThat(cf.accrualStartDate().getDayOfMonth())
                    .isEqualTo(cf.accrualStartDate().lengthOfMonth());
            assertThat(cf.accrualEndDate().getDayOfMonth())
                    .isEqualTo(cf.accrualEndDate().lengthOfMonth());
        });
        // Under THIRTY_360_US:
        // [2023-11-30, 2024-02-29]: d1=30, d2=29 -> 89/360 * 800 = 197.78
        // [2024-02-29, 2024-05-31]: d1=30, d2=30 -> 90/360 * 800 = 200.00
        // [2024-05-31, 2024-08-31]: d1=30, d2=30 -> 90/360 * 800 = 200.00
        // [2024-08-31, 2024-11-30]: d1=30, d2=30 -> 90/360 * 800 = 200.00
        // [2024-11-30, 2025-02-28]: d1=30, d2=28 -> 88/360 * 800 = 195.56
        assertThat(quarterlySchedule.get(0).couponAmount()).isEqualTo(new BigDecimal("197.78"));
        assertThat(quarterlySchedule.get(1).couponAmount()).isEqualTo(new BigDecimal("200.00"));
        assertThat(quarterlySchedule.get(2).couponAmount()).isEqualTo(new BigDecimal("200.00"));
        assertThat(quarterlySchedule.get(3).couponAmount()).isEqualTo(new BigDecimal("200.00"));
        assertThat(quarterlySchedule.get(4).couponAmount()).isEqualTo(new BigDecimal("195.56"));
        assertThat(quarterlySchedule.get(4).totalPaymentAmount()).isEqualTo(new BigDecimal("10195.56"));
        assertContiguousChronologicalAndSinglePrincipal(quarterlyEomBond, quarterlySchedule);

        Bond monthlyEomBond = new Bond(
                "BOND-EOM-MON",
                "Monthly EOM Across Leap Feb",
                "BondX Corp",
                USD,
                new BigDecimal("12000"),
                LocalDate.of(2024, 1, 31),
                LocalDate.of(2024, 4, 30)
        );
        BondTerms monthlyEomTerms = terms(
                "0.06",
                CouponFrequency.MONTHLY,
                CouponPaymentRule.END_OF_MONTH,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.MONTHLY
        );

        List<CashFlow> monthlySchedule = generator.generateSchedule(monthlyEomBond, monthlyEomTerms);

        assertThat(monthlySchedule).hasSize(3);
        assertThat(monthlySchedule).extracting(CashFlow::paymentDate).containsExactly(
                LocalDate.of(2024, 2, 29),
                LocalDate.of(2024, 3, 31),
                LocalDate.of(2024, 4, 30)
        );
        // [2024-01-31, 2024-02-29]: d1=30, d2=29 -> 29/360 * 720 = 58.00
        assertThat(monthlySchedule.get(0).couponAmount()).isEqualTo(new BigDecimal("58.00"));
        assertThat(monthlySchedule.get(1).couponAmount()).isEqualTo(new BigDecimal("60.00"));
        assertThat(monthlySchedule.get(2).couponAmount()).isEqualTo(new BigDecimal("60.00"));
        assertThat(monthlySchedule.get(2).totalPaymentAmount()).isEqualTo(new BigDecimal("12060.00"));
        assertContiguousChronologicalAndSinglePrincipal(monthlyEomBond, monthlySchedule);
    }

    @Test
    void rejectsMisalignedRegularDatesAndVerifiesHalfEvenMonetaryBoundaryRounding() {
        Bond misalignedDayBond = new Bond(
                "BOND-REG-DAY-MISMATCH",
                "Day Mismatch",
                "BondX Corp",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 1, 20)
        );
        BondTerms annualRegular = terms(
                "0.05",
                CouponFrequency.ANNUAL,
                CouponPaymentRule.REGULAR,
                DayCountConvention.ACT_365_FIXED,
                CompoundingConvention.ANNUAL
        );
        assertThatThrownBy(() -> generator.generateSchedule(misalignedDayBond, annualRegular))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("REGULAR");

        Bond sameMonthBond = new Bond(
                "BOND-SAME-MONTH",
                "Short Sub-Month",
                "BondX Corp",
                USD,
                new BigDecimal("1000"),
                LocalDate.of(2025, 4, 15),
                LocalDate.of(2025, 4, 30)
        );
        BondTerms monthlyRegular = terms(
                "0.05",
                CouponFrequency.MONTHLY,
                CouponPaymentRule.REGULAR,
                DayCountConvention.ACT_360,
                CompoundingConvention.MONTHLY
        );
        assertThatThrownBy(() -> generator.generateSchedule(sameMonthBond, monthlyRegular))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("stub");

        // Half-cent ties verify HALF_EVEN rounding at monetary cash-flow boundary:
        // 10 * 0.05 * 0.25 = 0.125 -> 0.12; 10 * 0.054 * 0.25 = 0.135 -> 0.14
        Bond smallBond = new Bond(
                "BOND-HALF-EVEN",
                "Half Even Tie",
                "BondX Corp",
                USD,
                new BigDecimal("10"),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2025, 4, 15)
        );
        BondTerms tieDownTerms = terms(
                "0.05",
                CouponFrequency.QUARTERLY,
                CouponPaymentRule.REGULAR,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.QUARTERLY
        );
        BondTerms tieUpTerms = terms(
                "0.054",
                CouponFrequency.QUARTERLY,
                CouponPaymentRule.REGULAR,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.QUARTERLY
        );

        assertThat(generator.generateSchedule(smallBond, tieDownTerms).get(0).couponAmount())
                .isEqualTo(new BigDecimal("0.12"));
        assertThat(generator.generateSchedule(smallBond, tieUpTerms).get(0).couponAmount())
                .isEqualTo(new BigDecimal("0.14"));
    }

    private static BondTerms terms(
            String rate,
            CouponFrequency frequency,
            CouponPaymentRule paymentRule,
            DayCountConvention dayCount,
            CompoundingConvention compounding) {
        return new BondTerms(
                new CouponConfiguration(new BigDecimal(rate), frequency, paymentRule),
                dayCount,
                compounding,
                frequency
        );
    }

    private static void assertContiguousChronologicalAndSinglePrincipal(Bond bond, List<CashFlow> schedule) {
        assertThat(schedule).isNotEmpty();
        assertThat(schedule.get(0).accrualStartDate()).isEqualTo(bond.issueDate());
        assertThat(schedule.get(schedule.size() - 1).accrualEndDate()).isEqualTo(bond.maturityDate());

        int principalRepayments = 0;
        for (int i = 0; i < schedule.size(); i++) {
            CashFlow cf = schedule.get(i);
            assertThat(cf.paymentDate()).isBeforeOrEqualTo(bond.maturityDate());
            assertThat(cf.totalPaymentAmount())
                    .isEqualByComparingTo(cf.couponAmount().add(cf.principalAmount()));
            if (i > 0) {
                CashFlow prev = schedule.get(i - 1);
                assertThat(cf.accrualStartDate()).isEqualTo(prev.accrualEndDate());
                assertThat(cf.paymentDate()).isAfter(prev.paymentDate());
            }
            if (cf.principalAmount().compareTo(BigDecimal.ZERO) > 0) {
                principalRepayments++;
                assertThat(i).isEqualTo(schedule.size() - 1);
            }
        }
        assertThat(principalRepayments).isEqualTo(1);
    }
}
