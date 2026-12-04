package com.bondx.api.dto.batch;

import com.bondx.api.dto.pricing.BondValuationResponse;
import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchItemStatus;

/**
 * Response DTO for an individual item inside {@link BatchValuationResponse}.
 */
public record BatchValuationItemResponse(
        String correlationId,
        String bondId,
        BatchItemStatus status,
        BatchFailureType failureType,
        BondValuationResponse valuation,
        String errorMessage
) {
}
