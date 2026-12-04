package com.bondx.model.bond;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Currency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BondDomainValidationTest {

    private static final Currency USD = Currency.getInstance("USD");
    private static final LocalDate ISSUE_DATE = LocalDate.of(2025, 1, 15);
    private static final LocalDate MATURITY_DATE = LocalDate.of(2030, 1, 15);

    @Test
    void createsValidBondAndPreservesPrecision() {
        Bond bond = new Bond(
                " US912828ZT04 ",
                "US Treasury 2030",
                "US Treasury",
                USD,
                new BigDecimal("1000.0000"),
                ISSUE_DATE,
                MATURITY_DATE
        );

        assertThat(bond.bondId()).isEqualTo("US912828ZT04");
        assertThat(bond.currency()).isEqualTo(USD);
        assertThat(bond.faceValue()).isEqualByComparingTo("1000");
        assertThat(bond.maturityDate()).isAfter(bond.issueDate());
    }

    @Test
    void rejectsZeroNegativeAndNullFaceValue() {
        assertThatThrownBy(() -> new Bond("BOND-1", "Corp A", "Issuer A", USD, BigDecimal.ZERO, ISSUE_DATE, MATURITY_DATE))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("faceValue");

        assertThatThrownBy(() -> new Bond("BOND-1", "Corp A", "Issuer A", USD, new BigDecimal("-100.00"), ISSUE_DATE, MATURITY_DATE))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("faceValue");

        assertThatThrownBy(() -> new Bond("BOND-1", "Corp A", "Issuer A", USD, null, ISSUE_DATE, MATURITY_DATE))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("faceValue");
    }

    @Test
    void rejectsMaturityDateOnOrBeforeIssueDate() {
        assertThatThrownBy(() -> new Bond("BOND-1", "Corp A", "Issuer A", USD, new BigDecimal("1000"), ISSUE_DATE, ISSUE_DATE))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("maturityDate");

        assertThatThrownBy(() -> new Bond("BOND-1", "Corp A", "Issuer A", USD, new BigDecimal("1000"), ISSUE_DATE, ISSUE_DATE.minusDays(1)))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("maturityDate");
    }

    @Test
    void rejectsMissingMandatoryBondFields() {
        assertThatThrownBy(() -> new Bond("  ", "Corp A", "Issuer A", USD, new BigDecimal("1000"), ISSUE_DATE, MATURITY_DATE))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("bondId");

        assertThatThrownBy(() -> new Bond("BOND-1", "", "Issuer A", USD, new BigDecimal("1000"), ISSUE_DATE, MATURITY_DATE))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("name");

        assertThatThrownBy(() -> new Bond("BOND-1", "Corp A", null, USD, new BigDecimal("1000"), ISSUE_DATE, MATURITY_DATE))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("issuer");

        assertThatThrownBy(() -> new Bond("BOND-1", "Corp A", "Issuer A", null, new BigDecimal("1000"), ISSUE_DATE, MATURITY_DATE))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("currency");
    }

    @Test
    void rejectsNegativeOrNullCouponRateAndAllowsZeroCoupon() {
        CouponConfiguration zeroCoupon = new CouponConfiguration(
                BigDecimal.ZERO,
                CouponFrequency.ANNUAL,
                CouponPaymentRule.REGULAR
        );
        assertThat(zeroCoupon.couponRate()).isEqualByComparingTo("0");

        assertThatThrownBy(() -> new CouponConfiguration(
                new BigDecimal("-0.01"),
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.REGULAR
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("couponRate");

        assertThatThrownBy(() -> new CouponConfiguration(
                null,
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.REGULAR
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("couponRate");
    }

    @ParameterizedTest
    @EnumSource(DayCountConvention.class)
    void bondTermsSupportsEveryDayCountConventionWithoutDuplicatingCouponFields(DayCountConvention convention) {
        CouponConfiguration couponConfig = new CouponConfiguration(
                new BigDecimal("0.0525"),
                CouponFrequency.SEMIANNUAL,
                CouponPaymentRule.END_OF_MONTH
        );

        BondTerms terms = new BondTerms(
                couponConfig,
                convention,
                CompoundingConvention.SEMIANNUAL,
                CouponFrequency.SEMIANNUAL
        );

        assertThat(terms.dayCountConvention()).isEqualTo(convention);
        assertThat(terms.couponRate()).isEqualByComparingTo("0.0525");
        assertThat(terms.couponFrequency()).isEqualTo(CouponFrequency.SEMIANNUAL);
        assertThat(terms.paymentRule()).isEqualTo(CouponPaymentRule.END_OF_MONTH);
    }

    @Test
    void rejectsMissingConventionsInBondTerms() {
        CouponConfiguration couponConfig = new CouponConfiguration(
                new BigDecimal("0.05"),
                CouponFrequency.ANNUAL,
                CouponPaymentRule.REGULAR
        );

        assertThatThrownBy(() -> new BondTerms(couponConfig, null, CompoundingConvention.ANNUAL, CouponFrequency.ANNUAL))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("dayCountConvention");

        assertThatThrownBy(() -> new BondTerms(couponConfig, DayCountConvention.ACT_365_FIXED, null, CouponFrequency.ANNUAL))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("compoundingConvention");

        assertThatThrownBy(() -> new BondTerms(couponConfig, DayCountConvention.ACT_365_FIXED, CompoundingConvention.ANNUAL, null))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("paymentFrequency");
    }

    @Test
    void validatesCashFlowAmountsAndScaleInsensitiveSumInvariant() {
        LocalDate start = LocalDate.of(2025, 1, 15);
        LocalDate end = LocalDate.of(2025, 7, 15);

        CashFlow valid = new CashFlow(
                end,
                start,
                end,
                new BigDecimal("25.0"),
                new BigDecimal("1000.00"),
                new BigDecimal("1025.000")
        );
        assertThat(valid.totalPaymentAmount()).isEqualByComparingTo("1025");

        assertThatThrownBy(() -> new CashFlow(end, start, end, new BigDecimal("-1.00"), BigDecimal.ZERO, new BigDecimal("-1.00")))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("couponAmount");

        assertThatThrownBy(() -> new CashFlow(end, start, end, BigDecimal.TEN, new BigDecimal("-100"), new BigDecimal("-90")))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("principalAmount");

        assertThatThrownBy(() -> new CashFlow(end, start, end, new BigDecimal("25.00"), new BigDecimal("1000.00"), new BigDecimal("1030.00")))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("totalPaymentAmount");

        assertThatThrownBy(() -> new CashFlow(end.minusDays(1), start, end, new BigDecimal("25.00"), BigDecimal.ZERO, new BigDecimal("25.00")))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("paymentDate");
    }

    @Test
    void validatesPricingResultNonNegativityAndDirtyVersusCleanInvariant() {
        PricingResult valid = new PricingResult(
                "BOND-1",
                LocalDate.of(2026, 3, 1),
                new BigDecimal("98.4500"),
                new BigDecimal("99.1200"),
                new BigDecimal("0.6700"),
                USD
        );
        assertThat(valid.dirtyPrice()).isGreaterThanOrEqualTo(valid.cleanPrice());

        assertThatThrownBy(() -> new PricingResult(
                "BOND-1",
                LocalDate.of(2026, 3, 1),
                new BigDecimal("100.00"),
                new BigDecimal("99.00"),
                BigDecimal.ZERO,
                USD
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("dirtyPrice");

        assertThatThrownBy(() -> new PricingResult(
                "BOND-1",
                LocalDate.of(2026, 3, 1),
                new BigDecimal("-1.00"),
                new BigDecimal("1.00"),
                BigDecimal.ZERO,
                USD
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("cleanPrice");
    }
}
