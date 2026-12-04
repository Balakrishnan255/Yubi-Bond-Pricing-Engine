package com.bondx.api.dto.batch;

import com.bondx.engine.batch.BatchExecutionMode;

import java.time.Instant;
import java.util.List;

/**
 * Response DTO containing aggregated batch outcomes, execution metadata, and ordered item results.
 */
public record BatchValuationResponse(
        String batchId,
        boolean persisted,
        BatchExecutionMode executionMode,
        int configuredConcurrency,
        int configuredQueueCapacity,
        int totalCount,
        int successCount,
        int failureCount,
        long processingDurationMillis,
        Instant startedAt,
        Instant completedAt,
        List<BatchValuationItemResponse> results
) {
}
