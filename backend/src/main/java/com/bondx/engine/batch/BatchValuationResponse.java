package com.bondx.engine.batch;

import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.time.Duration;
import java.util.List;

/**
 * Immutable aggregated batch valuation output preserving input order and correlation IDs.
 */
public record BatchValuationResponse(
        String batchId,
        int totalCount,
        int successCount,
        int failureCount,
        List<BatchValuationItemResult> results,
        BatchProcessingMetadata metadata,
        Duration processingDuration
) {
    public BatchValuationResponse {
        batchId = DomainInvariants.requireNonBlank(batchId, "batchId");
        DomainInvariants.requireNonNull(results, "results");
        results = List.copyOf(results);
        metadata = DomainInvariants.requireNonNull(metadata, "metadata");
        processingDuration = DomainInvariants.requireNonNull(processingDuration, "processingDuration");

        if (totalCount != results.size() || successCount < 0 || failureCount < 0
                || successCount + failureCount != totalCount) {
            throw new DomainValidationException(
                    "Batch counts inconsistent: total=" + totalCount
                            + ", success=" + successCount + ", failure=" + failureCount
                            + ", results.size=" + results.size()
            );
        }
        if (processingDuration.isNegative()) {
            throw new DomainValidationException("processingDuration must not be negative");
        }
    }
}
