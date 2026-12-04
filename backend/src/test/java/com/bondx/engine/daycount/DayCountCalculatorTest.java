package com.bondx.engine.daycount;

import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DayCountCalculatorTest {

    @ParameterizedTest
    @EnumSource(DayCountConvention.class)
    void resolvesEveryConventionAndReturnsZeroForSameDay(DayCountConvention convention) {
        DayCountCalculator calculator = DayCountCalculatorFactory.getCalculator(convention);
        LocalDate date = LocalDate.of(2025, 6, 15);

        BigDecimal fraction = calculator.yearFraction(date, date);

        assertThat(calculator.convention()).isEqualTo(convention);
        assertThat(fraction).isEqualByComparingTo("0");
        assertThat(fraction.scale()).isEqualTo(DayCountPrecision.OUTPUT_SCALE);
    }

    @ParameterizedTest
    @EnumSource(DayCountConvention.class)
    void rejectsNullAndReversedDatesForEveryConvention(DayCountConvention convention) {
        DayCountCalculator calculator = DayCountCalculatorFactory.getCalculator(convention);
        LocalDate date = LocalDate.of(2025, 6, 15);

        assertThatThrownBy(() -> calculator.yearFraction(null, date))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("startDate");

        assertThatThrownBy(() -> calculator.yearFraction(date, null))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("endDate");

        assertThatThrownBy(() -> calculator.yearFraction(date, date.minusDays(1)))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("endDate");
    }

    @Test
    void factoryRejectsNullConventionAndDelegatesConvenienceYearFraction() {
        assertThatThrownBy(() -> DayCountCalculatorFactory.getCalculator(null))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("dayCountConvention");

        assertThatThrownBy(() -> DayCountCalculatorFactory.yearFraction(
                null,
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2025, 2, 1)
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("dayCountConvention");

        assertThat(DayCountCalculatorFactory.yearFraction(
                DayCountConvention.ACT_360,
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2025, 4, 1)
        )).isEqualByComparingTo("0.25");
    }

    @Test
    void actual360ComputesExpectedReferenceFractions() {
        DayCountCalculator calc = DayCountCalculatorFactory.getCalculator(DayCountConvention.ACT_360);

        // 1 day = 1 / 360
        assertThat(calc.yearFraction(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 2)))
                .isEqualTo(new BigDecimal("0.0027777777777778"));

        // Ordinary year (365 days) = 365 / 360
        assertThat(calc.yearFraction(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1)))
                .isEqualTo(new BigDecimal("1.0138888888888889"));

        // Leap year (366 days) = 366 / 360
        assertThat(calc.yearFraction(LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1)))
                .isEqualTo(new BigDecimal("1.0166666666666667"));

        // Dec-to-Jan boundary = 31 days / 360
        assertThat(calc.yearFraction(LocalDate.of(2024, 12, 15), LocalDate.of(2025, 1, 15)))
                .isEqualTo(new BigDecimal("0.0861111111111111"));
    }

    @Test
    void actual365FixedAlwaysDividesBy365IncludingLeapYears() {
        DayCountCalculator calc = DayCountCalculatorFactory.getCalculator(DayCountConvention.ACT_365_FIXED);

        // 1 day = 1 / 365
        assertThat(calc.yearFraction(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 2)))
                .isEqualTo(new BigDecimal("0.0027397260273973"));

        // Ordinary year (365 days) = 1.0
        assertThat(calc.yearFraction(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1)))
                .isEqualByComparingTo("1");

        // Leap year (366 days, includes Feb 29) = 366 / 365
        assertThat(calc.yearFraction(LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1)))
                .isEqualTo(new BigDecimal("1.0027397260273973"));

        // Across Feb 28 -> Mar 1 in leap year = 2 / 365
        assertThat(calc.yearFraction(LocalDate.of(2024, 2, 28), LocalDate.of(2024, 3, 1)))
                .isEqualTo(new BigDecimal("0.0054794520547945"));
    }

    @Test
    void actualActualIsdaSplitsAtYearBoundariesWithExactLeapDenominators() {
        DayCountCalculator calc = DayCountCalculatorFactory.getCalculator(DayCountConvention.ACT_ACT_ISDA);

        // Single leap day [2024-02-29, 2024-03-01) = 1 / 366
        assertThat(calc.yearFraction(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 1)))
                .isEqualTo(new BigDecimal("0.0027322404371585"));

        // Full leap year = 366 / 366 = 1
        assertThat(calc.yearFraction(LocalDate.of(2024, 1, 1), LocalDate.of(2025, 1, 1)))
                .isEqualByComparingTo("1");

        // Full ordinary year = 365 / 365 = 1
        assertThat(calc.yearFraction(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1)))
                .isEqualByComparingTo("1");

        // Dec-to-Jan across leap boundary: 12/365 + 9/366 = 0.0574668762631934
        assertThat(calc.yearFraction(LocalDate.of(2023, 12, 20), LocalDate.of(2024, 1, 10)))
                .isEqualTo(new BigDecimal("0.0574668762631934"));

        // Asymmetric ordinary + leap span: 184/365 + 182/366 = 1.0013773486039374
        assertThat(calc.yearFraction(LocalDate.of(2023, 7, 1), LocalDate.of(2024, 7, 1)))
                .isEqualTo(new BigDecimal("1.0013773486039374"));

        // Multi-year span crossing ordinary, full leap, and ordinary: 184/365 + 366/366 + 181/365 = 2
        assertThat(calc.yearFraction(LocalDate.of(2023, 7, 1), LocalDate.of(2025, 7, 1)))
                .isEqualByComparingTo("2");

        // Half-open [2023-12-31, 2024-01-01) belongs entirely to ordinary 2023 -> 1 / 365
        assertThat(calc.yearFraction(LocalDate.of(2023, 12, 31), LocalDate.of(2024, 1, 1)))
                .isEqualTo(new BigDecimal("0.0027397260273973"));

        // Half-open [2024-12-31, 2025-01-01) belongs entirely to leap 2024 -> 1 / 366
        assertThat(calc.yearFraction(LocalDate.of(2024, 12, 31), LocalDate.of(2025, 1, 1)))
                .isEqualTo(new BigDecimal("0.0027322404371585"));

        // Century non-leap year 2100 boundary: [2099-12-31, 2100-03-01) = 1/365 + 59/365 = 60/365
        assertThat(calc.yearFraction(LocalDate.of(2099, 12, 31), LocalDate.of(2100, 3, 1)))
                .isEqualTo(new BigDecimal("0.1643835616438356"));
    }

    @Test
    void thirty360UsImplementsSiaFebruaryEndOfMonthRulesDistinctFrom30E360() {
        DayCountCalculator calc = DayCountCalculatorFactory.getCalculator(DayCountConvention.THIRTY_360_US);

        // One day = 1 / 360
        assertThat(calc.yearFraction(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 2)))
                .isEqualTo(new BigDecimal("0.0027777777777778"));

        // Start on 31st -> d1 adjusted to 30: (30 + (15 - 30)) / 360 = 15 / 360
        assertThat(calc.yearFraction(LocalDate.of(2025, 1, 31), LocalDate.of(2025, 2, 15)))
                .isEqualTo(new BigDecimal("0.0416666666666667"));

        // Start on 30th, end on 31st -> d2 adjusted to 30: 60 / 360
        assertThat(calc.yearFraction(LocalDate.of(2025, 1, 30), LocalDate.of(2025, 3, 31)))
                .isEqualTo(new BigDecimal("0.1666666666666667"));

        // Start on 31st, end on 31st -> both adjusted to 30: 60 / 360
        assertThat(calc.yearFraction(LocalDate.of(2025, 1, 31), LocalDate.of(2025, 3, 31)))
                .isEqualTo(new BigDecimal("0.1666666666666667"));

        // End on 31st when start is 15th -> US 30/360 keeps d2=31 (76 / 360), unlike 30E/360 (75 / 360)
        assertThat(calc.yearFraction(LocalDate.of(2025, 1, 15), LocalDate.of(2025, 3, 31)))
                .isEqualTo(new BigDecimal("0.2111111111111111"));

        // Non-leap Feb EOM to Mar 31 (both month-end) -> d1=30, d2=30: 30 / 360
        assertThat(calc.yearFraction(LocalDate.of(2025, 2, 28), LocalDate.of(2025, 3, 31)))
                .isEqualTo(new BigDecimal("0.0833333333333333"));

        // Non-leap Feb EOM to Apr 15 -> d1=30, d2=15: 45 / 360 = 0.125
        assertThat(calc.yearFraction(LocalDate.of(2025, 2, 28), LocalDate.of(2025, 4, 15)))
                .isEqualByComparingTo("0.125");

        // Leap Feb 29 to non-leap Feb 28 (both Feb EOM) -> d1=30, d2=30: 360 / 360 = 1
        assertThat(calc.yearFraction(LocalDate.of(2024, 2, 29), LocalDate.of(2025, 2, 28)))
                .isEqualByComparingTo("1");

        // Leap Feb 29 to Mar 31 (both month-end) -> d1=30, d2=30: 30 / 360
        assertThat(calc.yearFraction(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 3, 31)))
                .isEqualTo(new BigDecimal("0.0833333333333333"));

        // Leap-year Feb 28 (NOT month-end in 2024) to Mar 31 -> d1=28, d2=31: 33 / 360
        assertThat(calc.yearFraction(LocalDate.of(2024, 2, 28), LocalDate.of(2024, 3, 31)))
                .isEqualTo(new BigDecimal("0.0916666666666667"));

        // Dec-to-Jan boundary: Dec 31 to Jan 31 -> d1=30, d2=30: 30 / 360
        assertThat(calc.yearFraction(LocalDate.of(2024, 12, 31), LocalDate.of(2025, 1, 31)))
                .isEqualTo(new BigDecimal("0.0833333333333333"));

        // Multi-year span (3 full years) = 1080 / 360 = 3
        assertThat(calc.yearFraction(LocalDate.of(2023, 5, 15), LocalDate.of(2026, 5, 15)))
                .isEqualByComparingTo("3");

        // Start on 31st, end on non-leap Feb 28 (d1=30, d2=28 since start is not Feb EOM) -> 28 / 360
        assertThat(calc.yearFraction(LocalDate.of(2025, 1, 31), LocalDate.of(2025, 2, 28)))
                .isEqualTo(new BigDecimal("0.0777777777777778"));

        // Start on 31st, end on leap Feb 29 (d1=30, d2=29 since start is not Feb EOM) -> 29 / 360
        assertThat(calc.yearFraction(LocalDate.of(2024, 1, 31), LocalDate.of(2024, 2, 29)))
                .isEqualTo(new BigDecimal("0.0805555555555556"));

        // Non-leap Feb EOM to non-leap Feb EOM -> d1=30, d2=30: 360 / 360 = 1
        assertThat(calc.yearFraction(LocalDate.of(2025, 2, 28), LocalDate.of(2026, 2, 28)))
                .isEqualByComparingTo("1");

        // 4-year leap Feb EOM to leap Feb EOM -> 1440 / 360 = 4
        assertThat(calc.yearFraction(LocalDate.of(2024, 2, 29), LocalDate.of(2028, 2, 29)))
                .isEqualByComparingTo("4");

        // Same-day on 31st -> 0
        assertThat(calc.yearFraction(LocalDate.of(2025, 1, 31), LocalDate.of(2025, 1, 31)))
                .isEqualByComparingTo("0");
    }
}
