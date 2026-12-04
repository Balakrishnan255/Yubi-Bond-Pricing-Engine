package com.bondx.engine.batch;

import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.time.Instant;

/**
 * Immutable execution metadata describing how a batch run was configured and executed.
 */
public record BatchProcessingMetadata(
        BatchExecutionMode executionMode,
        int configuredConcurrency,
        int configuredQueueCapacity,
        int maxBatchSize,
        Instant startedAt,
        Instant completedAt
) {
    public BatchProcessingMetadata {
        executionMode = DomainInvariants.requireNonNull(executionMode, "executionMode");
        if (configuredConcurrency <= 0) {
            throw new DomainValidationException("configuredConcurrency must be positive");
        }
        if (configuredQueueCapacity < 0) {
            throw new DomainValidationException("configuredQueueCapacity must not be negative");
        }
        if (maxBatchSize <= 0) {
            throw new DomainValidationException("maxBatchSize must be positive");
        }
        startedAt = DomainInvariants.requireNonNull(startedAt, "startedAt");
        completedAt = DomainInvariants.requireNonNull(completedAt, "completedAt");
        if (completedAt.isBefore(startedAt)) {
            throw new DomainValidationException("completedAt must not be before startedAt");
        }
    }
}
