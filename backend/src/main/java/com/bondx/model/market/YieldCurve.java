package com.bondx.model.market;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.InterpolationMethod;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.Currency;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable term structure of market yield observations across maturities.
 * Designed with an explicit {@link InterpolationMethod} hook for future curve interpolation phases.
 */
public record YieldCurve(
        String curveId,
        LocalDate curveDate,
        Currency currency,
        CompoundingConvention compoundingConvention,
        InterpolationMethod interpolationMethod,
        List<YieldCurvePoint> points
) {
    public YieldCurve {
        curveId = DomainInvariants.requireNonBlank(curveId, "curveId");
        curveDate = DomainInvariants.requireNonNull(curveDate, "curveDate");
        currency = DomainInvariants.requireNonNull(currency, "currency");
        compoundingConvention = DomainInvariants.requireNonNull(
                compoundingConvention, "compoundingConvention"
        );
        interpolationMethod = DomainInvariants.requireNonNull(
                interpolationMethod, "interpolationMethod"
        );
        DomainInvariants.requireNonEmpty(points, "points");

        Set<LocalDate> seenMaturities = new HashSet<>();
        for (YieldCurvePoint point : points) {
            DomainInvariants.requireNonNull(point, "points element");
            DomainInvariants.requireAfter(
                    point.maturityDate(), curveDate, "point.maturityDate", "curveDate"
            );
            if (!seenMaturities.add(point.maturityDate())) {
                throw new DomainValidationException(
                        "Duplicate maturityDate in yield curve: " + point.maturityDate()
                );
            }
        }

        points = points.stream()
                .sorted(Comparator.comparing(YieldCurvePoint::maturityDate))
                .toList();
    }
}
