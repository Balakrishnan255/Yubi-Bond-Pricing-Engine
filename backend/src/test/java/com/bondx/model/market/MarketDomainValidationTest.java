package com.bondx.model.market;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;
import com.bondx.model.common.InterpolationMethod;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MarketDomainValidationTest {

    private static final Currency EUR = Currency.getInstance("EUR");
    private static final LocalDate OBS_DATE = LocalDate.of(2025, 6, 2);

    @Test
    void acceptsNegativeMarketYieldInMarketData() {
        MarketData data = new MarketData(
                "OBS-EUR-2Y",
                OBS_DATE,
                new BigDecimal("-0.0045"),
                EUR,
                "DE0001102507"
        );

        assertThat(data.yield()).isEqualByComparingTo("-0.0045");
        assertThat(data.currency()).isEqualTo(EUR);
    }

    @Test
    void rejectsBlankObservationIdOrBlankOptionalReference() {
        assertThatThrownBy(() -> new MarketData(" ", OBS_DATE, new BigDecimal("0.02"), EUR, null))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("observationId");

        assertThatThrownBy(() -> new MarketData("OBS-1", OBS_DATE, new BigDecimal("0.02"), EUR, "   "))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("instrumentReference");
    }

    @Test
    void buildsImmutableChronologicallySortedYieldCurveWithNegativeYields() {
        List<YieldCurvePoint> mutablePoints = new ArrayList<>();
        mutablePoints.add(new YieldCurvePoint(OBS_DATE.plusYears(5), new BigDecimal("0.0125")));
        mutablePoints.add(new YieldCurvePoint(OBS_DATE.plusYears(1), new BigDecimal("-0.0030")));

        YieldCurve curve = new YieldCurve(
                "EUR-GOV-CURVE",
                OBS_DATE,
                EUR,
                CompoundingConvention.ANNUAL,
                InterpolationMethod.NONE,
                mutablePoints
        );

        mutablePoints.clear();

        assertThat(curve.points()).hasSize(2);
        assertThat(curve.points().get(0).maturityDate()).isEqualTo(OBS_DATE.plusYears(1));
        assertThat(curve.points().get(0).yield()).isEqualByComparingTo("-0.0030");
        assertThat(curve.points().get(1).maturityDate()).isEqualTo(OBS_DATE.plusYears(5));
        assertThatThrownBy(() -> curve.points().add(new YieldCurvePoint(OBS_DATE.plusYears(10), BigDecimal.ZERO)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void rejectsInvalidYieldCurvePoints() {
        assertThatThrownBy(() -> new YieldCurve(
                "CURVE-1",
                OBS_DATE,
                EUR,
                CompoundingConvention.ANNUAL,
                InterpolationMethod.LINEAR,
                List.of()
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("points");

        assertThatThrownBy(() -> new YieldCurve(
                "CURVE-1",
                OBS_DATE,
                EUR,
                CompoundingConvention.ANNUAL,
                InterpolationMethod.LINEAR,
                List.of(new YieldCurvePoint(OBS_DATE, new BigDecimal("0.02")))
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("point.maturityDate");

        assertThatThrownBy(() -> new YieldCurve(
                "CURVE-1",
                OBS_DATE,
                EUR,
                CompoundingConvention.ANNUAL,
                InterpolationMethod.LINEAR,
                List.of(
                        new YieldCurvePoint(OBS_DATE.plusYears(2), new BigDecimal("0.02")),
                        new YieldCurvePoint(OBS_DATE.plusYears(2), new BigDecimal("0.025"))
                )
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("Duplicate maturityDate");
    }

    @Test
    void validatesValuationRequestWithExplicitYieldOrMarketDataReference() {
        ValuationRequest byNegativeYield = new ValuationRequest(
                "BOND-EUR-1",
                OBS_DATE,
                new BigDecimal("-0.0025"),
                null,
                DayCountConvention.ACT_ACT_ISDA,
                CompoundingConvention.ANNUAL
        );
        assertThat(byNegativeYield.marketYield()).isEqualByComparingTo("-0.0025");

        ValuationRequest byCurveRef = new ValuationRequest(
                "BOND-EUR-1",
                OBS_DATE,
                null,
                "EUR-GOV-CURVE",
                DayCountConvention.ACT_365_FIXED,
                CompoundingConvention.CONTINUOUS
        );
        assertThat(byCurveRef.marketDataReference()).isEqualTo("EUR-GOV-CURVE");

        assertThatThrownBy(() -> new ValuationRequest(
                "BOND-EUR-1",
                OBS_DATE,
                null,
                null,
                DayCountConvention.ACT_365_FIXED,
                CompoundingConvention.ANNUAL
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("marketYield");

        assertThatThrownBy(() -> new ValuationRequest(
                "BOND-EUR-1",
                OBS_DATE,
                new BigDecimal("0.04"),
                null,
                null,
                CompoundingConvention.ANNUAL
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("dayCountConvention");
    }
}
