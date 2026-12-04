package com.bondx.engine.batch;

import com.bondx.validation.DomainValidationException;

/**
 * Immutable safety, bounded-queue, and bounded-concurrency configuration for {@link BatchBondPricingEngine}.
 */
public record BatchProcessingConfig(
        int maxBatchSize,
        int concurrency,
        int queueCapacity
) {
    public static final int DEFAULT_MAX_BATCH_SIZE = 10_000;
    public static final int MAX_ALLOWED_BATCH_SIZE = 100_000;
    public static final int MAX_ALLOWED_CONCURRENCY = 256;
    public static final int DEFAULT_QUEUE_CAPACITY = DEFAULT_MAX_BATCH_SIZE;
    public static final int MAX_ALLOWED_QUEUE_CAPACITY = 200_000;

    public BatchProcessingConfig {
        if (maxBatchSize <= 0 || maxBatchSize > MAX_ALLOWED_BATCH_SIZE) {
            throw new DomainValidationException(
                    "maxBatchSize must be between 1 and " + MAX_ALLOWED_BATCH_SIZE + "; got " + maxBatchSize
            );
        }
        if (concurrency <= 0 || concurrency > MAX_ALLOWED_CONCURRENCY) {
            throw new DomainValidationException(
                    "concurrency must be between 1 and " + MAX_ALLOWED_CONCURRENCY + "; got " + concurrency
            );
        }
        if (queueCapacity <= 0 || queueCapacity > MAX_ALLOWED_QUEUE_CAPACITY) {
            throw new DomainValidationException(
                    "queueCapacity must be between 1 and " + MAX_ALLOWED_QUEUE_CAPACITY + "; got " + queueCapacity
            );
        }
    }

    /**
     * Convenience constructor defaulting {@code queueCapacity} to {@value #DEFAULT_QUEUE_CAPACITY}.
     */
    public BatchProcessingConfig(int maxBatchSize, int concurrency) {
        this(maxBatchSize, concurrency, DEFAULT_QUEUE_CAPACITY);
    }

    /**
     * Returns default configuration: {@value #DEFAULT_MAX_BATCH_SIZE} max batch size,
     * concurrency equal to available JVM processors (capped at {@value #MAX_ALLOWED_CONCURRENCY}),
     * and bounded queue capacity {@value #DEFAULT_QUEUE_CAPACITY}.
     */
    public static BatchProcessingConfig defaults() {
        return new BatchProcessingConfig(
                DEFAULT_MAX_BATCH_SIZE, defaultConcurrency(), DEFAULT_QUEUE_CAPACITY
        );
    }

    public static int defaultConcurrency() {
        int cpus = Math.max(1, Runtime.getRuntime().availableProcessors());
        return Math.min(cpus, MAX_ALLOWED_CONCURRENCY);
    }
}
