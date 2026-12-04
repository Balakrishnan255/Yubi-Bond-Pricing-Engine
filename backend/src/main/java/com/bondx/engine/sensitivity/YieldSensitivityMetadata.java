package com.bondx.engine.sensitivity;

import com.bondx.validation.DomainInvariants;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Immutable precision and unrounded intermediate calculation metadata for {@link YieldSensitivityResult}.
 */
public record YieldSensitivityMetadata(
        int internalPrecision,
        int durationAndConvexityScale,
        int dv01Scale,
        RoundingMode roundingMode,
        int futureCashFlowCount,
        String dv01SignConvention,
        BigDecimal unroundedDirtyPrice,
        BigDecimal unroundedMacaulayDuration,
        BigDecimal unroundedModifiedDuration,
        BigDecimal unroundedDv01,
        BigDecimal unroundedConvexity
) {
    public YieldSensitivityMetadata {
        if (internalPrecision <= 0) {
            throw new com.bondx.validation.DomainValidationException("internalPrecision must be positive");
        }
        if (durationAndConvexityScale < 0) {
            throw new com.bondx.validation.DomainValidationException("durationAndConvexityScale must be non-negative");
        }
        if (dv01Scale < 0) {
            throw new com.bondx.validation.DomainValidationException("dv01Scale must be non-negative");
        }
        roundingMode = DomainInvariants.requireNonNull(roundingMode, "roundingMode");
        if (futureCashFlowCount <= 0) {
            throw new com.bondx.validation.DomainValidationException("futureCashFlowCount must be positive");
        }
        dv01SignConvention = DomainInvariants.requireNonBlank(dv01SignConvention, "dv01SignConvention");
        unroundedDirtyPrice = DomainInvariants.requirePositive(unroundedDirtyPrice, "unroundedDirtyPrice");
        unroundedMacaulayDuration = DomainInvariants.requireNonNull(
                unroundedMacaulayDuration, "unroundedMacaulayDuration"
        );
        unroundedModifiedDuration = DomainInvariants.requireNonNull(
                unroundedModifiedDuration, "unroundedModifiedDuration"
        );
        unroundedDv01 = DomainInvariants.requireNonNull(unroundedDv01, "unroundedDv01");
        unroundedConvexity = DomainInvariants.requireNonNull(unroundedConvexity, "unroundedConvexity");
    }
}
