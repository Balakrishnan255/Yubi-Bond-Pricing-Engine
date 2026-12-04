package com.bondx.engine.pricing;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DiscountFactorCalculatorTest {

    private static final BigDecimal TOLERANCE = new BigDecimal("1E-18");
    private final DiscountFactorCalculator calculator = new DiscountFactorCalculator();

    @Test
    void calculatesAnnualCompoundingDiscountFactorWithKnownValues() {
        // 1 / (1.05)^2 = 1 / 1.1025 = 0.90702947845804988662...
        BigDecimal dfTwoYears = calculator.calculate(
                new BigDecimal("0.05"),
                new BigDecimal("2"),
                CompoundingConvention.ANNUAL
        );
        assertThat(dfTwoYears)
                .isCloseTo(new BigDecimal("0.90702947845804988662"), org.assertj.core.data.Offset.offset(TOLERANCE));

        // Fractional year t = 0.5 at 8%: (1 + 0.08)^(-0.5), verify DF^2 * 1.08 == 1
        BigDecimal dfHalfYear = calculator.calculate(
                new BigDecimal("0.08"),
                new BigDecimal("0.5"),
                CompoundingConvention.ANNUAL
        );
        assertThat(dfHalfYear)
                .isCloseTo(new BigDecimal("0.96225044864937627446"), org.assertj.core.data.Offset.offset(TOLERANCE));
        BigDecimal identity = dfHalfYear.multiply(dfHalfYear).multiply(new BigDecimal("1.08"));
        assertThat(identity).isCloseTo(BigDecimal.ONE, org.assertj.core.data.Offset.offset(TOLERANCE));
    }

    @Test
    void calculatesPeriodicCompoundingDiscountFactors() {
        // Semiannual: 1 / (1 + 0.06/2)^(2*1) = 1 / 1.0609
        BigDecimal dfSemi = calculator.calculate(
                new BigDecimal("0.06"),
                new BigDecimal("1"),
                CompoundingConvention.SEMIANNUAL
        );
        assertThat(dfSemi)
                .isCloseTo(new BigDecimal("0.94259590913375435951"), org.assertj.core.data.Offset.offset(TOLERANCE));

        // Quarterly: 1 / (1 + 0.08/4)^(4*0.5) = 1 / 1.0404
        BigDecimal dfQtr = calculator.calculate(
                new BigDecimal("0.08"),
                new BigDecimal("0.5"),
                CompoundingConvention.QUARTERLY
        );
        assertThat(dfQtr)
                .isCloseTo(new BigDecimal("0.96116878123798539023"), org.assertj.core.data.Offset.offset(TOLERANCE));

        // Monthly: 1 / (1 + 0.12/12)^(12*0.25) = 1 / 1.030301 = 0.97059014792764444565...
        BigDecimal dfMonthly = calculator.calculate(
                new BigDecimal("0.12"),
                new BigDecimal("0.25"),
                CompoundingConvention.MONTHLY
        );
        assertThat(dfMonthly)
                .isCloseTo(new BigDecimal("0.97059014792764444565"), org.assertj.core.data.Offset.offset(TOLERANCE));
        assertThat(dfMonthly.multiply(new BigDecimal("1.030301")))
                .isCloseTo(BigDecimal.ONE, org.assertj.core.data.Offset.offset(TOLERANCE));
    }

    @Test
    void calculatesContinuousCompoundingDiscountFactorsForPositiveAndNegativeYields() {
        // exp(-0.05 * 2) = exp(-0.1) = 0.90483741803595957316...
        BigDecimal dfPos = calculator.calculate(
                new BigDecimal("0.05"),
                new BigDecimal("2"),
                CompoundingConvention.CONTINUOUS
        );
        assertThat(dfPos)
                .isCloseTo(new BigDecimal("0.90483741803595957316"), org.assertj.core.data.Offset.offset(TOLERANCE));

        // exp(-(-0.01) * 3) = exp(0.03) = 1.03045453395351685561...
        BigDecimal dfNeg = calculator.calculate(
                new BigDecimal("-0.01"),
                new BigDecimal("3"),
                CompoundingConvention.CONTINUOUS
        );
        assertThat(dfNeg)
                .isCloseTo(new BigDecimal("1.03045453395351685561"), org.assertj.core.data.Offset.offset(TOLERANCE));
    }

    @ParameterizedTest
    @EnumSource(CompoundingConvention.class)
    void returnsOneWhenYieldIsZeroOrYearFractionIsZero(CompoundingConvention convention) {
        assertThat(calculator.calculate(BigDecimal.ZERO, new BigDecimal("5.5"), convention))
                .isEqualByComparingTo("1");
        assertThat(calculator.calculate(new BigDecimal("0.07"), BigDecimal.ZERO, convention))
                .isEqualByComparingTo("1");
    }

    @Test
    void supportsValidNegativeYieldsIncludingNearBoundaryAndRejectsInvalidBase() {
        // y = -0.02 annual, t = 1 -> 1 / 0.98 = 50 / 49
        BigDecimal dfNeg = calculator.calculate(
                new BigDecimal("-0.02"),
                BigDecimal.ONE,
                CompoundingConvention.ANNUAL
        );
        assertThat(dfNeg)
                .isCloseTo(new BigDecimal("1.02040816326530612245"), org.assertj.core.data.Offset.offset(TOLERANCE));

        // Near invalid boundary: annual y = -0.99 -> base = 0.01 > 0 -> DF = 100
        assertThat(calculator.calculate(new BigDecimal("-0.99"), BigDecimal.ONE, CompoundingConvention.ANNUAL))
                .isEqualByComparingTo("100");

        // Semiannual y = -1.5 -> base = 1 - 0.75 = 0.25 > 0 -> DF = 1 / 0.25^2 = 16
        assertThat(calculator.calculate(new BigDecimal("-1.5"), BigDecimal.ONE, CompoundingConvention.SEMIANNUAL))
                .isEqualByComparingTo("16");

        // Invalid bases (1 + y/m <= 0)
        assertThatThrownBy(() -> calculator.calculate(new BigDecimal("-1.0"), BigDecimal.ONE, CompoundingConvention.ANNUAL))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("base");
        assertThatThrownBy(() -> calculator.calculate(new BigDecimal("-1.2"), BigDecimal.ONE, CompoundingConvention.ANNUAL))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("base");
        assertThatThrownBy(() -> calculator.calculate(new BigDecimal("-2.0"), BigDecimal.ONE, CompoundingConvention.SEMIANNUAL))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("base");
        assertThatThrownBy(() -> calculator.calculate(new BigDecimal("-4.5"), BigDecimal.ONE, CompoundingConvention.QUARTERLY))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("base");
        assertThatThrownBy(() -> calculator.calculate(new BigDecimal("-12.0"), BigDecimal.ONE, CompoundingConvention.MONTHLY))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("base");
    }

    @Test
    void handlesVerySmallAndLargeYearFractions() {
        // t = 0.0001 at 5% annual: 1 / (1.05^0.0001) = exp(-0.0001 * ln(1.05)) = 0.99999512099548543804...
        BigDecimal dfTiny = calculator.calculate(
                new BigDecimal("0.05"),
                new BigDecimal("0.0001"),
                CompoundingConvention.ANNUAL
        );
        assertThat(dfTiny)
                .isCloseTo(new BigDecimal("0.99999512099548543804"), org.assertj.core.data.Offset.offset(TOLERANCE));
        assertThat(dfTiny.pow(10000).multiply(new BigDecimal("1.05")))
                .isCloseTo(BigDecimal.ONE, org.assertj.core.data.Offset.offset(new BigDecimal("1E-15")));

        // t = 50 at 5% annual: 1 / (1.05^50) = 0.08720372697238065646...
        BigDecimal dfLong = calculator.calculate(
                new BigDecimal("0.05"),
                new BigDecimal("50"),
                CompoundingConvention.ANNUAL
        );
        assertThat(dfLong)
                .isCloseTo(new BigDecimal("0.08720372697238065646"), org.assertj.core.data.Offset.offset(TOLERANCE));
        assertThat(dfLong.multiply(new BigDecimal("1.05").pow(50)))
                .isCloseTo(BigDecimal.ONE, org.assertj.core.data.Offset.offset(TOLERANCE));
    }

    @Test
    void rejectsNegativeYearFractionAndNullArguments() {
        assertThatThrownBy(() -> calculator.calculate(new BigDecimal("0.05"), new BigDecimal("-0.1"), CompoundingConvention.ANNUAL))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("yearFraction");

        assertThatThrownBy(() -> calculator.calculate(null, BigDecimal.ONE, CompoundingConvention.ANNUAL))
                .isInstanceOf(DomainValidationException.class);

        assertThatThrownBy(() -> calculator.calculate(new BigDecimal("0.05"), BigDecimal.ONE, null))
                .isInstanceOf(DomainValidationException.class);
    }
}
