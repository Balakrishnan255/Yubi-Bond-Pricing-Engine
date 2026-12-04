package com.bondx.model.common;

import org.junit.jupiter.api.Test;

import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

class FinancialConventionsTest {

    @Test
    void couponFrequenciesExposeExpectedPeriodsPerYear() {
        assertThat(CouponFrequency.ANNUAL.periodsPerYear()).isEqualTo(1);
        assertThat(CouponFrequency.SEMIANNUAL.periodsPerYear()).isEqualTo(2);
        assertThat(CouponFrequency.QUARTERLY.periodsPerYear()).isEqualTo(4);
        assertThat(CouponFrequency.MONTHLY.periodsPerYear()).isEqualTo(12);
    }

    @Test
    void dayCountConventionsIncludeAllRequiredStandards() {
        assertThat(DayCountConvention.values()).containsExactly(
                DayCountConvention.ACT_360,
                DayCountConvention.ACT_365_FIXED,
                DayCountConvention.ACT_ACT_ISDA,
                DayCountConvention.THIRTY_360_US
        );
    }

    @Test
    void compoundingConventionsDistinguishPeriodicAndContinuous() {
        assertThat(CompoundingConvention.ANNUAL.periodsPerYear()).isEqualTo(OptionalInt.of(1));
        assertThat(CompoundingConvention.SEMIANNUAL.periodsPerYear()).isEqualTo(OptionalInt.of(2));
        assertThat(CompoundingConvention.QUARTERLY.periodsPerYear()).isEqualTo(OptionalInt.of(4));
        assertThat(CompoundingConvention.MONTHLY.periodsPerYear()).isEqualTo(OptionalInt.of(12));
        assertThat(CompoundingConvention.CONTINUOUS.isContinuous()).isTrue();
        assertThat(CompoundingConvention.CONTINUOUS.periodsPerYear()).isEmpty();
    }
}
