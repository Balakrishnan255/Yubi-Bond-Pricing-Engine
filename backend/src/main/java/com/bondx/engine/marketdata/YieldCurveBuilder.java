package com.bondx.engine.marketdata;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.InterpolationMethod;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.MarketDataSnapshot;
import com.bondx.model.market.MarketObservation;
import com.bondx.model.market.YieldCurve;
import com.bondx.model.market.YieldCurvePoint;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Currency;
import java.util.List;

/**
 * Pure Java builder integrating validated {@link MarketObservation} records into
 * {@link YieldCurve} domain objects without performing interpolation, fabricating missing points,
 * or silently discarding incompatible observations.
 */
public class YieldCurveBuilder {

    /**
     * Constructs a {@link YieldCurve} from all observations in a snapshot, rejecting
     * incompatible observation dates, currencies, or missing maturities.
     */
    public YieldCurve buildFromSnapshot(
            String curveId,
            LocalDate curveDate,
            Currency currency,
            CompoundingConvention compoundingConvention,
            InterpolationMethod interpolationMethod,
            MarketDataSnapshot snapshot) {
        DomainInvariants.requireNonNull(snapshot, "snapshot");
        return buildFromObservations(
                curveId,
                curveDate,
                currency,
                compoundingConvention,
                interpolationMethod,
                snapshot.observations()
        );
    }

    /**
     * Constructs a {@link YieldCurve} from validated observations.
     * Every observation must match {@code curveDate}, match {@code currency}, and provide a maturity date.
     *
     * @throws DomainValidationException if any observation has a mismatched date or currency,
     *                                   lacks a maturity date, or produces duplicate maturities
     */
    public YieldCurve buildFromObservations(
            String curveId,
            LocalDate curveDate,
            Currency currency,
            CompoundingConvention compoundingConvention,
            InterpolationMethod interpolationMethod,
            Collection<MarketObservation> observations) {
        DomainInvariants.requireNonBlank(curveId, "curveId");
        DomainInvariants.requireNonNull(curveDate, "curveDate");
        DomainInvariants.requireNonNull(currency, "currency");
        DomainInvariants.requireNonNull(compoundingConvention, "compoundingConvention");
        DomainInvariants.requireNonNull(interpolationMethod, "interpolationMethod");
        DomainInvariants.requireNonEmpty(observations, "observations");

        List<YieldCurvePoint> points = new ArrayList<>(observations.size());
        for (MarketObservation observation : observations) {
            DomainInvariants.requireNonNull(observation, "observations element");
            MarketData marketData = observation.marketData();

            if (!marketData.observationDate().equals(curveDate)) {
                throw new DomainValidationException(
                        "Incompatible observationDate " + marketData.observationDate()
                                + " for curveDate " + curveDate
                                + " (observationId=" + marketData.observationId() + ")"
                );
            }

            if (!marketData.currency().equals(currency)) {
                throw new DomainValidationException(
                        "Incompatible currency " + marketData.currency().getCurrencyCode()
                                + " for curve currency " + currency.getCurrencyCode()
                                + " (observationId=" + marketData.observationId() + ")"
                );
            }

            if (observation.maturityDate() == null) {
                throw new DomainValidationException(
                        "Cannot include observation '" + marketData.observationId()
                                + "' in yield curve without maturityDate"
                );
            }

            points.add(observation.toYieldCurvePoint());
        }

        return new YieldCurve(
                curveId,
                curveDate,
                currency,
                compoundingConvention,
                interpolationMethod,
                points
        );
    }
}
