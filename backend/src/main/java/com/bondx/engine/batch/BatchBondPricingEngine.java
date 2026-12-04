package com.bondx.engine.batch;

import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Deterministic sequential and bounded-parallel batch orchestrator delegating each valuation
 * strictly to {@link BondPricingEngine} with per-item failure isolation and exact input-order preservation.
 * <p>
 * <strong>Concurrency &amp; Overload Policy:</strong> Parallel execution uses a dedicated bounded
 * {@link ThreadPoolExecutor} backed by an {@link ArrayBlockingQueue} of fixed capacity
 * {@code config.queueCapacity()} and {@link ThreadPoolExecutor.AbortPolicy}. Under overload or queue
 * saturation, tasks rejected via {@link RejectedExecutionException} are isolated per item as
 * {@link BatchFailureType#TASK_REJECTED} so every accepted batch item still produces exactly one result.
 * <p>
 * <strong>Lifecycle Contract:</strong> {@link #shutdown()} / {@link #close()} stops accepting new
 * parallel batches immediately, waits up to 5 seconds for currently active parallel batches to finish,
 * performs an orderly executor shutdown (5-second await), and falls back to {@code shutdownNow()} if
 * tasks remain blocked. Sequential calls continue to operate on the calling thread without the pool.
 */
public class BatchBondPricingEngine implements AutoCloseable {

    private static final long DEFAULT_SHUTDOWN_TIMEOUT_MILLIS = 5_000L;

    private final BondPricingEngine pricingEngine;
    private final BatchProcessingConfig config;
    private final ThreadPoolExecutor executor;
    private final long shutdownTimeoutMillis;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final ReentrantReadWriteLock lifecycleLock = new ReentrantReadWriteLock();

    public BatchBondPricingEngine() {
        this(new BondPricingEngine(), BatchProcessingConfig.defaults());
    }

    public BatchBondPricingEngine(BatchProcessingConfig config) {
        this(new BondPricingEngine(), config);
    }

    public BatchBondPricingEngine(BondPricingEngine pricingEngine, BatchProcessingConfig config) {
        this(pricingEngine, config, defaultWorkerThreadFactory());
    }

    public BatchBondPricingEngine(
            BondPricingEngine pricingEngine,
            BatchProcessingConfig config,
            ThreadFactory threadFactory) {
        this(pricingEngine, config, threadFactory, DEFAULT_SHUTDOWN_TIMEOUT_MILLIS);
    }

    BatchBondPricingEngine(
            BondPricingEngine pricingEngine,
            BatchProcessingConfig config,
            ThreadFactory threadFactory,
            long shutdownTimeoutMillis) {
        this.pricingEngine = DomainInvariants.requireNonNull(pricingEngine, "pricingEngine");
        this.config = DomainInvariants.requireNonNull(config, "config");
        DomainInvariants.requireNonNull(threadFactory, "threadFactory");
        if (shutdownTimeoutMillis < 0) {
            throw new DomainValidationException("shutdownTimeoutMillis must not be negative");
        }
        this.shutdownTimeoutMillis = shutdownTimeoutMillis;

        int concurrency = config.concurrency();
        this.executor = new ThreadPoolExecutor(
                concurrency,
                concurrency,
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(config.queueCapacity()),
                threadFactory,
                new ThreadPoolExecutor.AbortPolicy()
        );
    }

    /**
     * Evaluates all batch items sequentially on the calling thread.
     */
    public BatchValuationResponse executeSequential(BatchValuationRequest request) {
        return execute(request, BatchExecutionMode.SEQUENTIAL);
    }

    /**
     * Evaluates all batch items concurrently using the engine's bounded worker pool,
     * assembling results deterministically in input request order.
     */
    public BatchValuationResponse executeParallel(BatchValuationRequest request) {
        return execute(request, BatchExecutionMode.PARALLEL);
    }

    /**
     * Evaluates {@code request} under {@code executionMode}.
     *
     * @throws DomainValidationException if {@code request} is null, exceeds {@code config.maxBatchSize()},
     *                                   or parallel execution is requested after shutdown
     */
    public BatchValuationResponse execute(
            BatchValuationRequest request,
            BatchExecutionMode executionMode) {
        DomainInvariants.requireNonNull(request, "request");
        DomainInvariants.requireNonNull(executionMode, "executionMode");

        List<BatchValuationItem> items = request.items();
        if (items.size() > config.maxBatchSize()) {
            throw new DomainValidationException(
                    "Batch size (" + items.size() + ") exceeds configured maximum (" + config.maxBatchSize() + ")"
            );
        }

        String batchId = UUID.randomUUID().toString();
        Instant startedAt = Instant.now();
        long startNanos = System.nanoTime();

        List<BatchValuationItemResult> results = executionMode == BatchExecutionMode.SEQUENTIAL
                ? runSequential(items)
                : runParallel(items);

        long elapsedNanos = Math.max(0L, System.nanoTime() - startNanos);
        Instant completedAt = Instant.now();
        if (completedAt.isBefore(startedAt)) {
            completedAt = startedAt;
        }

        int successCount = 0;
        for (BatchValuationItemResult itemResult : results) {
            if (itemResult.isSuccess()) {
                successCount++;
            }
        }
        int failureCount = results.size() - successCount;
        int effectiveConcurrency = executionMode == BatchExecutionMode.SEQUENTIAL ? 1 : config.concurrency();
        int effectiveQueueCapacity = executionMode == BatchExecutionMode.SEQUENTIAL ? 0 : config.queueCapacity();

        BatchProcessingMetadata metadata = new BatchProcessingMetadata(
                executionMode,
                effectiveConcurrency,
                effectiveQueueCapacity,
                config.maxBatchSize(),
                startedAt,
                completedAt
        );

        return new BatchValuationResponse(
                batchId,
                results.size(),
                successCount,
                failureCount,
                results,
                metadata,
                Duration.ofNanos(elapsedNanos)
        );
    }

    public BatchProcessingConfig config() {
        return config;
    }

    public int currentPoolSize() {
        return executor.getPoolSize();
    }

    public int largestPoolSize() {
        return executor.getLargestPoolSize();
    }

    public int currentQueueSize() {
        return executor.getQueue().size();
    }

    public boolean isShutdown() {
        return closed.get() || executor.isShutdown();
    }

    public boolean isTerminated() {
        return executor.isTerminated();
    }

    /**
     * Initiates orderly shutdown: rejects new parallel submissions immediately, waits up to
     * {@code shutdownTimeoutMillis} (default 5000 ms) for active in-flight parallel batches, then
     * shuts down the bounded worker pool, cancelling any unstarted drained tasks if forced to
     * {@code shutdownNow()} so callers awaiting futures never deadlock.
     */
    public void shutdown() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }

        boolean interrupted = false;
        boolean writeLockAcquired = false;
        try {
            writeLockAcquired = lifecycleLock.writeLock().tryLock(shutdownTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            interrupted = true;
        }

        try {
            if (interrupted) {
                forceShutdownAndCancelQueued();
            } else {
                executor.shutdown();
                try {
                    if (!executor.awaitTermination(shutdownTimeoutMillis, TimeUnit.MILLISECONDS)) {
                        forceShutdownAndCancelQueued();
                    }
                } catch (InterruptedException ex) {
                    interrupted = true;
                    forceShutdownAndCancelQueued();
                }
            }
        } finally {
            if (writeLockAcquired) {
                lifecycleLock.writeLock().unlock();
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void forceShutdownAndCancelQueued() {
        List<Runnable> unstartedTasks = executor.shutdownNow();
        for (Runnable task : unstartedTasks) {
            if (task instanceof Future<?> future) {
                future.cancel(false);
            }
        }
    }

    @Override
    public void close() {
        shutdown();
    }

    private List<BatchValuationItemResult> runSequential(List<BatchValuationItem> items) {
        List<BatchValuationItemResult> results = new ArrayList<>(items.size());
        for (BatchValuationItem item : items) {
            results.add(priceSingleItem(item));
        }
        return results;
    }

    private List<BatchValuationItemResult> runParallel(List<BatchValuationItem> items) {
        if (isShutdown()) {
            throw new DomainValidationException(
                    "BatchBondPricingEngine has been shut down and cannot execute parallel batches"
            );
        }

        lifecycleLock.readLock().lock();
        try {
            if (isShutdown()) {
                throw new DomainValidationException(
                        "BatchBondPricingEngine has been shut down and cannot execute parallel batches"
                );
            }

            List<Future<BatchValuationItemResult>> futures = new ArrayList<>(items.size());
            for (BatchValuationItem item : items) {
                try {
                    futures.add(executor.submit(() -> priceSingleItem(item)));
                } catch (RejectedExecutionException ex) {
                    // Per-item overload/shutdown rejection isolation: preserve exact item slot & count
                    futures.add(CompletableFuture.completedFuture(BatchValuationItemResult.failure(
                            item.correlationId(),
                            BatchFailureType.TASK_REJECTED,
                            "Task rejected by bounded batch executor (concurrency="
                                    + config.concurrency() + ", queueCapacity=" + config.queueCapacity() + ")"
                    )));
                }
            }

            List<BatchValuationItemResult> results = new ArrayList<>(items.size());
            boolean interrupted = false;

            for (int i = 0; i < futures.size(); i++) {
                BatchValuationItem item = items.get(i);
                Future<BatchValuationItemResult> future = futures.get(i);

                if (interrupted) {
                    future.cancel(true);
                    results.add(BatchValuationItemResult.failure(
                            item.correlationId(),
                            BatchFailureType.INTERRUPTED,
                            "Parallel batch execution interrupted before item completion"
                    ));
                    continue;
                }

                try {
                    results.add(future.get());
                } catch (InterruptedException ex) {
                    interrupted = true;
                    future.cancel(true);
                    results.add(BatchValuationItemResult.failure(
                            item.correlationId(),
                            BatchFailureType.INTERRUPTED,
                            "Parallel batch execution interrupted while awaiting result"
                    ));
                } catch (CancellationException ex) {
                    results.add(BatchValuationItemResult.failure(
                            item.correlationId(),
                            BatchFailureType.TASK_REJECTED,
                            "Parallel batch item was cancelled during shutdown"
                    ));
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause();
                    String detail = cause == null ? "ExecutionError" : cause.getClass().getSimpleName();
                    results.add(BatchValuationItemResult.failure(
                            item.correlationId(),
                            BatchFailureType.PROCESSING_ERROR,
                            "Unexpected parallel task execution failure (" + detail + ")"
                    ));
                }
            }

            if (interrupted) {
                Thread.currentThread().interrupt();
            }

            return results;
        } finally {
            lifecycleLock.readLock().unlock();
        }
    }

    private BatchValuationItemResult priceSingleItem(BatchValuationItem item) {
        try {
            BondValuationResult valuationResult = item.marketData() != null
                    ? pricingEngine.price(item.bond(), item.bondTerms(), item.valuationRequest(), item.marketData())
                    : pricingEngine.price(item.bond(), item.bondTerms(), item.valuationRequest());
            return BatchValuationItemResult.success(item.correlationId(), valuationResult);
        } catch (DomainValidationException ex) {
            String message = (ex.getMessage() == null || ex.getMessage().isBlank())
                    ? "Domain validation failed"
                    : ex.getMessage();
            return BatchValuationItemResult.failure(
                    item.correlationId(), BatchFailureType.VALIDATION_ERROR, message
            );
        } catch (RuntimeException ex) {
            // Do not expose internal stack traces in batch responses
            return BatchValuationItemResult.failure(
                    item.correlationId(),
                    BatchFailureType.PROCESSING_ERROR,
                    "Unexpected pricing processing failure (" + ex.getClass().getSimpleName() + ")"
            );
        }
    }

    private static ThreadFactory defaultWorkerThreadFactory() {
        AtomicInteger counter = new AtomicInteger(0);
        return runnable -> {
            Thread thread = new Thread(runnable, "bondx-batch-worker-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
