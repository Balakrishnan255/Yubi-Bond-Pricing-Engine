package com.bondx.engine.batch;

import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

/**
 * Immutable outcome for a single item inside {@link BatchValuationResponse}.
 */
public record BatchValuationItemResult(
        String correlationId,
        BatchItemStatus status,
        BatchFailureType failureType,
        BondValuationResult valuationResult,
        String errorMessage
) {
    public BatchValuationItemResult {
        correlationId = DomainInvariants.requireNonBlank(correlationId, "correlationId");
        status = DomainInvariants.requireNonNull(status, "status");
        failureType = DomainInvariants.requireNonNull(failureType, "failureType");

        if (status == BatchItemStatus.SUCCESS) {
            if (valuationResult == null || failureType != BatchFailureType.NONE || errorMessage != null) {
                throw new DomainValidationException(
                        "SUCCESS item result requires valuationResult, failureType=NONE, and null errorMessage"
                );
            }
        } else {
            if (valuationResult != null || failureType == BatchFailureType.NONE) {
                throw new DomainValidationException(
                        "FAILURE item result requires null valuationResult and non-NONE failureType"
                );
            }
            errorMessage = DomainInvariants.requireNonBlank(errorMessage, "errorMessage");
        }
    }

    public static BatchValuationItemResult success(String correlationId, BondValuationResult result) {
        return new BatchValuationItemResult(
                correlationId, BatchItemStatus.SUCCESS, BatchFailureType.NONE, result, null
        );
    }

    public static BatchValuationItemResult failure(
            String correlationId,
            BatchFailureType failureType,
            String errorMessage) {
        return new BatchValuationItemResult(
                correlationId, BatchItemStatus.FAILURE, failureType, null, errorMessage
        );
    }

    public boolean isSuccess() {
        return status == BatchItemStatus.SUCCESS;
    }
}
