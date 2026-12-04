package com.bondx.engine.pricing;

import com.bondx.engine.pricing.PresentValueCalculator.PresentValueResult;
import com.bondx.model.bond.CashFlow;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

class PresentValueCalculatorTest {

    private static final BigDecimal TOLERANCE = new BigDecimal("1E-15");
    private final PresentValueCalculator calculator = new PresentValueCalculator();

    @Test
    void discountsSingleCouponPlusPrincipalCashFlow() {
        LocalDate valuationDate = LocalDate.of(2025, 1, 15);
        CashFlow finalFlow = new CashFlow(
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 1, 15),
                new BigDecimal("50.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("1050.00")
        );

        // 1050 / 1.05 = 1000
        PresentValueResult result = calculator.calculate(
                List.of(finalFlow),
                valuationDate,
                new BigDecimal("0.05"),
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL
        );

        assertThat(result.entries()).hasSize(1);
        assertThat(result.unroundedTotalPresentValue()).isCloseTo(new BigDecimal("1000"), offset(TOLERANCE));
        assertThat(result.entries().get(0).presentValue()).isCloseTo(new BigDecimal("1000"), offset(TOLERANCE));
    }

    @Test
    void discountsMultipleFlowsSeparatingCouponOnlyAndPrincipalPayments() {
        LocalDate valuationDate = LocalDate.of(2025, 1, 15);
        CashFlow couponOnly = new CashFlow(
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 1, 15),
                new BigDecimal("60.00"),
                BigDecimal.ZERO,
                new BigDecimal("60.00")
        );
        CashFlow couponPlusPrincipal = new CashFlow(
                LocalDate.of(2027, 1, 15),
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2027, 1, 15),
                new BigDecimal("60.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("1060.00")
        );

        // Par 6% bond valued at 6% annual -> 60/1.06 + 1060/1.06^2 = 1000
        PresentValueResult parResult = calculator.calculate(
                List.of(couponOnly, couponPlusPrincipal),
                valuationDate,
                new BigDecimal("0.06"),
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL
        );

        assertThat(parResult.entries()).hasSize(2);
        assertThat(parResult.entries().get(0).presentValue())
                .isCloseTo(new BigDecimal("56.603773584905660377"), offset(TOLERANCE));
        assertThat(parResult.entries().get(1).presentValue())
                .isCloseTo(new BigDecimal("943.396226415094339623"), offset(TOLERANCE));
        assertThat(parResult.unroundedTotalPresentValue())
                .isCloseTo(new BigDecimal("1000"), offset(TOLERANCE));

        // Zero yield: PV equals undiscounted total cash flows = 1120
        PresentValueResult zeroYield = calculator.calculate(
                List.of(couponOnly, couponPlusPrincipal),
                valuationDate,
                BigDecimal.ZERO,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL
        );
        assertThat(zeroYield.unroundedTotalPresentValue()).isEqualByComparingTo("1120");
    }

    @Test
    void discountsUnderNegativeYieldProducingPresentValueAboveFaceValue() {
        LocalDate valuationDate = LocalDate.of(2025, 1, 15);
        CashFlow finalFlow = new CashFlow(
                LocalDate.of(2026, 1, 15),
                LocalDate.of(2025, 1, 15),
                LocalDate.of(2026, 1, 15),
                new BigDecimal("50.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("1050.00")
        );

        // 1050 / 0.98 = 1071.428571428571428571...
        PresentValueResult result = calculator.calculate(
                List.of(finalFlow),
                valuationDate,
                new BigDecimal("-0.02"),
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL
        );

        assertThat(result.unroundedTotalPresentValue())
                .isCloseTo(new BigDecimal("1071.428571428571428571"), offset(TOLERANCE));
    }
}
