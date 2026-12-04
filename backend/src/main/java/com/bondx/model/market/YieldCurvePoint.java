package com.bondx.model.market;

import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Single maturity/yield point on a {@link YieldCurve}.
 * Negative yields are permitted.
 */
public record YieldCurvePoint(
        LocalDate maturityDate,
        BigDecimal yield
) {
    public YieldCurvePoint {
        maturityDate = DomainInvariants.requireNonNull(maturityDate, "maturityDate");
        yield = DomainInvariants.requireNonNull(yield, "yield");
    }
}
