package com.bondx.engine.batch;

import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.ValuationRequest;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Comprehensive verification suite for Phase 10 {@link BatchBondPricingEngine} covering
 * sequential/parallel equivalence, deterministic ordering, failure isolation, validation limits,
 * bounded concurrency, executor lifecycle, and concurrent batch thread safety.
 */
class BatchBondPricingEngineTest {

    private static final Currency USD = Currency.getInstance("USD");
    private final BondPricingEngine pricingEngine = new BondPricingEngine();

    @Test
    void sequentialAndParallelProduceIdenticalFinancialResultsOrderAndCorrelationIds() {
        BatchValuationRequest request = mixedValidBatch(40);

        try (BatchBondPricingEngine engine = new BatchBondPricingEngine(
                pricingEngine, new BatchProcessingConfig(500, 4))) {
            BatchValuationResponse seq = engine.executeSequential(request);
            BatchValuationResponse par = engine.executeParallel(request);

            assertThat(seq.totalCount()).isEqualTo(40);
            assertThat(seq.successCount()).isEqualTo(40);
            assertThat(seq.failureCount()).isZero();
            assertThat(seq.metadata().executionMode()).isEqualTo(BatchExecutionMode.SEQUENTIAL);
            assertThat(seq.metadata().configuredConcurrency()).isEqualTo(1);
            assertThat(seq.processingDuration().isNegative()).isFalse();

            assertThat(par.totalCount()).isEqualTo(40);
            assertThat(par.successCount()).isEqualTo(40);
            assertThat(par.failureCount()).isZero();
            assertThat(par.metadata().executionMode()).isEqualTo(BatchExecutionMode.PARALLEL);
            assertThat(par.metadata().configuredConcurrency()).isEqualTo(4);
            assertThat(par.processingDuration().isNegative()).isFalse();

            for (int i = 0; i < 40; i++) {
                BatchValuationItemResult seqItem = seq.results().get(i);
                BatchValuationItemResult parItem = par.results().get(i);
                assertThat(seqItem.correlationId()).isEqualTo("ITEM-" + i);
                assertThat(parItem.correlationId()).isEqualTo("ITEM-" + i);
                assertThat(parItem.valuationResult()).isEqualTo(seqItem.valuationResult());
            }
        }
    }

    @Test
    void independent5yBenchmarkAndMarketDataItemVerifyBatchFinancialAccuracy() {
        // Phase 7/6 independent benchmark: 5y 8% annual $10,000 at 10% = 9241.84 + MarketData par bond = 1000.00
        Bond benchmarkBond = bond("BENCH-5Y", "10000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2030, 1, 1));
        BondTerms annualTerms = terms("0.08", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL);
        ValuationRequest benchReq = new ValuationRequest(
                "BENCH-5Y", LocalDate.of(2025, 1, 1), new BigDecimal("0.10"), null,
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL
        );

        Bond parBond = bond("PAR-MD", "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1));
        BondTerms semiTerms = terms("0.06", CouponFrequency.SEMIANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL);
        ValuationRequest mdReq = new ValuationRequest(
                "PAR-MD", LocalDate.of(2025, 1, 1), null, "OBS-PAR",
                DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL
        );
        MarketData md = new MarketData("OBS-PAR", LocalDate.of(2025, 1, 1), new BigDecimal("0.06"), USD, "PAR-MD");

        BatchValuationRequest req = new BatchValuationRequest(List.of(
                new BatchValuationItem("C-BENCH", benchmarkBond, annualTerms, benchReq),
                new BatchValuationItem("C-PAR-MD", parBond, semiTerms, mdReq, md)
        ));

        try (BatchBondPricingEngine engine = new BatchBondPricingEngine()) {
            BatchValuationResponse res = engine.executeParallel(req);
            assertThat(res.successCount()).isEqualTo(2);
            assertThat(res.results().get(0).correlationId()).isEqualTo("C-BENCH");
            assertThat(res.results().get(0).valuationResult().dirtyPrice()).isEqualByComparingTo("9241.84");
            assertThat(res.results().get(1).correlationId()).isEqualTo("C-PAR-MD");
            assertThat(res.results().get(1).valuationResult().dirtyPrice()).isEqualByComparingTo("1000.00");
        }
    }

    @Test
    void isolatesSingleFailedItemAmongNinetyNineValidItemsPreservingExactPosition() {
        List<BatchValuationItem> items = new ArrayList<>(100);
        for (int i = 0; i < 100; i++) {
            if (i == 57) {
                // Invalid valuationDate before issueDate -> triggers DomainValidationException inside BondPricingEngine
                items.add(new BatchValuationItem(
                        "ITEM-57",
                        bond("BOND-57", "1000.00", LocalDate.of(2025, 6, 1), LocalDate.of(2028, 6, 1)),
                        terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL),
                        new ValuationRequest("BOND-57", LocalDate.of(2025, 1, 1), new BigDecimal("0.05"),
                                null, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
                ));
            } else {
                items.add(validItem(i));
            }
        }

        try (BatchBondPricingEngine engine = new BatchBondPricingEngine(
                pricingEngine, new BatchProcessingConfig(200, 4))) {
            BatchValuationResponse par = engine.executeParallel(new BatchValuationRequest(items));

            assertThat(par.totalCount()).isEqualTo(100);
            assertThat(par.successCount()).isEqualTo(99);
            assertThat(par.failureCount()).isEqualTo(1);

            for (int i = 0; i < 100; i++) {
                BatchValuationItemResult r = par.results().get(i);
                assertThat(r.correlationId()).isEqualTo("ITEM-" + i);
                if (i == 57) {
                    assertThat(r.status()).isEqualTo(BatchItemStatus.FAILURE);
                    assertThat(r.failureType()).isEqualTo(BatchFailureType.VALIDATION_ERROR);
                    assertThat(r.valuationResult()).isNull();
                    assertThat(r.errorMessage()).contains("valuationDate").doesNotContain("at com.bondx");
                } else {
                    assertThat(r.status()).isEqualTo(BatchItemStatus.SUCCESS);
                    assertThat(r.failureType()).isEqualTo(BatchFailureType.NONE);
                    assertThat(r.valuationResult()).isNotNull();
                    assertThat(r.errorMessage()).isNull();
                }
            }
        }
    }

    @Test
    void handlesMultipleFailuresAllFailingAndDistinguishesValidationFromProcessingError() {
        // Fault-injecting engine subclass to test unexpected RuntimeException isolation alongside validation errors
        BondPricingEngine faultEngine = new BondPricingEngine() {
            @Override
            public BondValuationResult price(Bond bond, BondTerms terms, ValuationRequest request) {
                if ("BOOM".equals(bond.bondId())) {
                    throw new IllegalStateException("internal stack detail secret");
                }
                return super.price(bond, terms, request);
            }
        };

        BatchValuationItem valid = validItem(0);
        BatchValuationItem validationFail = invalidYieldMissingItem("VAL-FAIL");
        BatchValuationItem processingFail = new BatchValuationItem(
                "PROC-FAIL",
                bond("BOOM", "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1)),
                terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL),
                new ValuationRequest("BOOM", LocalDate.of(2025, 1, 1), new BigDecimal("0.05"),
                        null, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );

        try (BatchBondPricingEngine engine = new BatchBondPricingEngine(
                faultEngine, new BatchProcessingConfig(50, 2))) {
            BatchValuationResponse mixed = engine.executeParallel(
                    new BatchValuationRequest(List.of(validationFail, valid, processingFail))
            );
            assertThat(mixed.totalCount()).isEqualTo(3);
            assertThat(mixed.successCount()).isEqualTo(1);
            assertThat(mixed.failureCount()).isEqualTo(2);

            assertThat(mixed.results().get(0).failureType()).isEqualTo(BatchFailureType.VALIDATION_ERROR);
            assertThat(mixed.results().get(1).isSuccess()).isTrue();
            assertThat(mixed.results().get(2).failureType()).isEqualTo(BatchFailureType.PROCESSING_ERROR);
            assertThat(mixed.results().get(2).errorMessage())
                    .contains("IllegalStateException")
                    .doesNotContain("internal stack detail secret");

            // All items failing
            BatchValuationResponse allFail = engine.executeSequential(
                    new BatchValuationRequest(List.of(invalidYieldMissingItem("F-1"), invalidYieldMissingItem("F-2")))
            );
            assertThat(allFail.totalCount()).isEqualTo(2);
            assertThat(allFail.successCount()).isZero();
            assertThat(allFail.failureCount()).isEqualTo(2);
        }
    }

    @Test
    void enforcesBatchSizeDuplicatesEmptyNullAndConfigBoundsValidation() {
        assertThatThrownBy(() -> new BatchValuationRequest(null))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new BatchValuationRequest(List.of()))
                .isInstanceOf(DomainValidationException.class);

        BatchValuationItem item0 = validItem(0);
        List<BatchValuationItem> withNull = new ArrayList<>();
        withNull.add(item0);
        withNull.add(null);
        assertThatThrownBy(() -> new BatchValuationRequest(withNull))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("index 1");

        // Duplicate correlationId
        assertThatThrownBy(() -> new BatchValuationRequest(List.of(item0, validItemWithId("ITEM-0"))))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("Duplicate correlationId");

        // Invalid config bounds (batch size, concurrency, and bounded queue capacity)
        assertThatThrownBy(() -> new BatchProcessingConfig(0, 2)).isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new BatchProcessingConfig(10, 0)).isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new BatchProcessingConfig(10, BatchProcessingConfig.MAX_ALLOWED_CONCURRENCY + 1))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new BatchProcessingConfig(BatchProcessingConfig.MAX_ALLOWED_BATCH_SIZE + 1, 2))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new BatchProcessingConfig(10, 2, 0))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> new BatchProcessingConfig(10, 2, BatchProcessingConfig.MAX_ALLOWED_QUEUE_CAPACITY + 1))
                .isInstanceOf(DomainValidationException.class);

        // Null execute args & exceeding maxBatchSize
        try (BatchBondPricingEngine limitedEngine = new BatchBondPricingEngine(
                pricingEngine, new BatchProcessingConfig(2, 2))) {
            assertThatThrownBy(() -> limitedEngine.execute(null, BatchExecutionMode.SEQUENTIAL))
                    .isInstanceOf(DomainValidationException.class);
            assertThatThrownBy(() -> limitedEngine.execute(mixedValidBatch(2), null))
                    .isInstanceOf(DomainValidationException.class);
            assertThatThrownBy(() -> limitedEngine.executeParallel(mixedValidBatch(3)))
                    .isInstanceOf(DomainValidationException.class)
                    .hasMessageContaining("exceeds configured maximum");
        }
    }

    @Test
    void enforcesBoundedConcurrencyWithBarrierAndAvoidsForkJoinCommonPool() {
        int configuredConcurrency = 3;
        AtomicInteger currentlyRunning = new AtomicInteger(0);
        AtomicInteger maxObserved = new AtomicInteger(0);
        CountDownLatch waveFull = new CountDownLatch(configuredConcurrency);
        Set<String> workerNames = ConcurrentHashMap.newKeySet();

        BondPricingEngine instrumentedEngine = new BondPricingEngine() {
            @Override
            public BondValuationResult price(Bond bond, BondTerms terms, ValuationRequest request) {
                int active = currentlyRunning.incrementAndGet();
                maxObserved.accumulateAndGet(active, Math::max);
                workerNames.add(Thread.currentThread().getName());
                waveFull.countDown();
                try {
                    // Wait until all 3 workers overlap, proving concurrency reaches 3 without exceeding 3
                    waveFull.await(2, TimeUnit.SECONDS);
                    return super.price(bond, terms, request);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(ex);
                } finally {
                    currentlyRunning.decrementAndGet();
                }
            }
        };

        AtomicInteger threadSeq = new AtomicInteger(0);
        ThreadFactory namedFactory = r -> {
            Thread t = new Thread(r, "custom-bounded-worker-" + threadSeq.incrementAndGet());
            t.setDaemon(true);
            return t;
        };

        try (BatchBondPricingEngine engine = new BatchBondPricingEngine(
                instrumentedEngine, new BatchProcessingConfig(100, configuredConcurrency), namedFactory)) {
            BatchValuationResponse response = engine.executeParallel(mixedValidBatch(30));

            assertThat(response.successCount()).isEqualTo(30);
            assertThat(maxObserved.get()).isEqualTo(configuredConcurrency);
            assertThat(engine.largestPoolSize()).isLessThanOrEqualTo(configuredConcurrency);
            assertThat(workerNames).isNotEmpty().allSatisfy(name -> {
                assertThat(name).startsWith("custom-bounded-worker-");
                assertThat(name).doesNotContain("ForkJoinPool.commonPool");
            });
        }
    }

    @Test
    void boundedQueueRejectsExcessTasksPerItemWithoutDroppingOrCorruptingBatch() throws Exception {
        // Pool concurrency = 1, queueCapacity = 1 => at most 2 concurrent tasks accepted (1 running + 1 queued)
        CountDownLatch holderEntered = new CountDownLatch(1);
        CountDownLatch releaseHolder = new CountDownLatch(1);

        BondPricingEngine gatedEngine = new BondPricingEngine() {
            @Override
            public BondValuationResult price(Bond bond, BondTerms terms, ValuationRequest request) {
                if ("BOND-HOLDER-0".equals(bond.bondId())) {
                    holderEntered.countDown();
                    try {
                        releaseHolder.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }
                return super.price(bond, terms, request);
            }
        };

        BatchValuationRequest saturatingBatch = new BatchValuationRequest(
                List.of(validItemWithId("HOLDER-0", 0), validItemWithId("QUEUED-1", 1))
        );
        BatchValuationRequest overflowBatch = new BatchValuationRequest(
                List.of(validItemWithId("OVERFLOW-0", 2), validItemWithId("OVERFLOW-1", 3))
        );
        AtomicReference<BatchValuationResponse> holderRespRef = new AtomicReference<>();

        try (BatchBondPricingEngine boundedEngine = new BatchBondPricingEngine(
                gatedEngine, new BatchProcessingConfig(10, 1, 1))) {
            Thread caller1 = new Thread(() -> holderRespRef.set(boundedEngine.executeParallel(saturatingBatch)));
            caller1.start();

            assertThat(holderEntered.await(5, TimeUnit.SECONDS)).isTrue();
            while (boundedEngine.currentQueueSize() < 1 && caller1.isAlive()) {
                Thread.onSpinWait();
            }

            // Pool (1/1) and queue (1/1) are both full: overflowBatch deterministically hits AbortPolicy
            BatchValuationResponse overflowResponse = boundedEngine.executeParallel(overflowBatch);
            assertThat(overflowResponse.totalCount()).isEqualTo(2);
            assertThat(overflowResponse.successCount()).isZero();
            assertThat(overflowResponse.failureCount()).isEqualTo(2);
            assertThat(overflowResponse.metadata().configuredQueueCapacity()).isEqualTo(1);
            assertThat(overflowResponse.results().get(0).correlationId()).isEqualTo("OVERFLOW-0");
            assertThat(overflowResponse.results().get(0).failureType()).isEqualTo(BatchFailureType.TASK_REJECTED);
            assertThat(overflowResponse.results().get(1).correlationId()).isEqualTo("OVERFLOW-1");
            assertThat(overflowResponse.results().get(1).failureType()).isEqualTo(BatchFailureType.TASK_REJECTED);

            // Releasing holder allows both queued saturating items to finish normally
            releaseHolder.countDown();
            caller1.join(5_000L);

            BatchValuationResponse holderResponse = holderRespRef.get();
            assertThat(holderResponse).isNotNull();
            assertThat(holderResponse.totalCount()).isEqualTo(2);
            assertThat(holderResponse.successCount()).isEqualTo(2);
            assertThat(holderResponse.results().get(0).correlationId()).isEqualTo("HOLDER-0");
            assertThat(holderResponse.results().get(1).correlationId()).isEqualTo("QUEUED-1");
        } finally {
            releaseHolder.countDown();
        }
    }

    @Test
    void closeDuringActiveBatchWaitsForAcceptedBatchAndRejectsSubsequentParallelCalls() throws Exception {
        CountDownLatch activeBatchEntered = new CountDownLatch(1);
        CountDownLatch releaseActiveBatch = new CountDownLatch(1);
        CountDownLatch closeCompleted = new CountDownLatch(1);

        BondPricingEngine gatedEngine = new BondPricingEngine() {
            @Override
            public BondValuationResult price(Bond bond, BondTerms terms, ValuationRequest request) {
                if ("BOND-ITEM-0".equals(bond.bondId())) {
                    activeBatchEntered.countDown();
                    try {
                        releaseActiveBatch.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                    }
                }
                return super.price(bond, terms, request);
            }
        };

        BatchBondPricingEngine engine = new BatchBondPricingEngine(
                gatedEngine, new BatchProcessingConfig(50, 2, 50));
        BatchValuationRequest request = mixedValidBatch(4);
        AtomicReference<BatchValuationResponse> activeRespRef = new AtomicReference<>();

        Thread activeCaller = new Thread(() -> activeRespRef.set(engine.executeParallel(request)));
        Thread closer = new Thread(() -> {
            engine.close();
            closeCompleted.countDown();
        });

        try {
            activeCaller.start();
            assertThat(activeBatchEntered.await(5, TimeUnit.SECONDS)).isTrue();

            closer.start();
            while (!engine.isShutdown()) {
                Thread.onSpinWait();
            }

            // New parallel requests arriving after shutdown begins are rejected immediately
            assertThatThrownBy(() -> engine.executeParallel(request))
                    .isInstanceOf(DomainValidationException.class)
                    .hasMessageContaining("shut down");

            // While active batch is blocked, closer waits cleanly rather than terminating prematurely
            assertThat(closeCompleted.getCount()).isEqualTo(1);

            releaseActiveBatch.countDown();
            activeCaller.join(5_000L);
            assertThat(closeCompleted.await(5, TimeUnit.SECONDS)).isTrue();

            BatchValuationResponse activeResponse = activeRespRef.get();
            assertThat(activeResponse).isNotNull();
            assertThat(activeResponse.successCount()).isEqualTo(4);
            assertThat(engine.isTerminated()).isTrue();

            // Sequential execution remains valid after pool shutdown
            BatchValuationResponse seqAfterClose = engine.executeSequential(mixedValidBatch(2));
            assertThat(seqAfterClose.successCount()).isEqualTo(2);
        } finally {
            releaseActiveBatch.countDown();
            engine.close();
        }
    }

    @Test
    void interruptedCallerReceivesCompleteResponseAndPreservesInterruptFlag() throws Exception {
        CountDownLatch taskStarted = new CountDownLatch(1);
        CountDownLatch releaseTask = new CountDownLatch(1);

        BondPricingEngine gatedEngine = new BondPricingEngine() {
            @Override
            public BondValuationResult price(Bond bond, BondTerms terms, ValuationRequest request) {
                taskStarted.countDown();
                try {
                    releaseTask.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    // Allow worker to unblock when releaseTask counts down
                }
                return super.price(bond, terms, request);
            }
        };

        try (BatchBondPricingEngine engine = new BatchBondPricingEngine(
                gatedEngine, new BatchProcessingConfig(20, 1, 20))) {
            AtomicReference<BatchValuationResponse> responseRef = new AtomicReference<>();
            AtomicBoolean interruptedFlagAfterCall = new AtomicBoolean(false);

            Thread caller = new Thread(() -> {
                responseRef.set(engine.executeParallel(mixedValidBatch(2)));
                interruptedFlagAfterCall.set(Thread.currentThread().isInterrupted());
            });
            caller.start();

            assertThat(taskStarted.await(5, TimeUnit.SECONDS)).isTrue();
            caller.interrupt();
            caller.join(5_000L);
            releaseTask.countDown();

            BatchValuationResponse response = responseRef.get();
            assertThat(interruptedFlagAfterCall.get()).isTrue();
            assertThat(response).isNotNull();
            assertThat(response.totalCount()).isEqualTo(2);
            assertThat(response.failureCount()).isEqualTo(2);
            assertThat(response.results()).hasSize(2);
            assertThat(response.results().get(0).correlationId()).isEqualTo("ITEM-0");
            assertThat(response.results().get(0).failureType()).isEqualTo(BatchFailureType.INTERRUPTED);
            assertThat(response.results().get(1).correlationId()).isEqualTo("ITEM-1");
            assertThat(response.results().get(1).failureType()).isEqualTo(BatchFailureType.INTERRUPTED);
        } finally {
            releaseTask.countDown();
        }
    }

    @Test
    void forcedCloseTimeoutCancelsQueuedTasksWithoutDeadlockingCallerAndInterruptedClosePreservesFlag()
            throws Exception {
        // 1. Forced close timeout (tryLock returns false): verify queued unstarted FutureTasks do not hang caller
        CountDownLatch workerBlocked = new CountDownLatch(1);
        CountDownLatch allowWorkerFinish = new CountDownLatch(1);
        AtomicInteger workerSeq = new AtomicInteger(0);
        ThreadFactory tf = r -> {
            Thread t = new Thread(r, "forced-close-worker-" + workerSeq.incrementAndGet());
            t.setDaemon(true);
            return t;
        };

        BondPricingEngine slowEngine = new BondPricingEngine() {
            @Override
            public BondValuationResult price(Bond bond, BondTerms terms, ValuationRequest request) {
                if ("BOND-ITEM-0".equals(bond.bondId())) {
                    workerBlocked.countDown();
                    try {
                        allowWorkerFinish.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(ex);
                    }
                }
                return super.price(bond, terms, request);
            }
        };

        BatchBondPricingEngine shortTimeoutEngine = new BatchBondPricingEngine(
                slowEngine, new BatchProcessingConfig(20, 1, 20), tf, 20L);
        AtomicReference<BatchValuationResponse> forcedRespRef = new AtomicReference<>();
        Thread batchThread = new Thread(() -> forcedRespRef.set(shortTimeoutEngine.executeParallel(mixedValidBatch(4))));

        try {
            batchThread.start();
            assertThat(workerBlocked.await(5, TimeUnit.SECONDS)).isTrue();
            while (shortTimeoutEngine.currentQueueSize() < 3 && batchThread.isAlive()) {
                Thread.onSpinWait();
            }

            // Trigger close() while worker holds pool and 3 tasks sit in queue -> 20ms tryLock times out,
            // forceShutdownAndCancelQueued() interrupts worker 0 and cancels queued FutureTasks [1..3].
            shortTimeoutEngine.close();
            batchThread.join(5_000L);

            assertThat(batchThread.isAlive()).isFalse();
            BatchValuationResponse resp = forcedRespRef.get();
            assertThat(resp).isNotNull();
            assertThat(resp.totalCount()).isEqualTo(4);
            assertThat(resp.results()).hasSize(4);
            assertThat(resp.failureCount()).isEqualTo(4);
            assertThat(resp.results().get(1).failureType()).isEqualTo(BatchFailureType.TASK_REJECTED);
            assertThat(resp.results().get(2).failureType()).isEqualTo(BatchFailureType.TASK_REJECTED);
            assertThat(resp.results().get(3).failureType()).isEqualTo(BatchFailureType.TASK_REJECTED);
        } finally {
            allowWorkerFinish.countDown();
            shortTimeoutEngine.close();
        }

        // 2. Interrupted close(): verify close() escalates cleanly without hanging and preserves interrupt flag
        CountDownLatch holderEntered = new CountDownLatch(1);
        CountDownLatch releaseHolder = new CountDownLatch(1);
        BondPricingEngine gatedForCloseInterrupt = new BondPricingEngine() {
            @Override
            public BondValuationResult price(Bond bond, BondTerms terms, ValuationRequest request) {
                if ("BOND-ITEM-0".equals(bond.bondId())) {
                    holderEntered.countDown();
                    try {
                        releaseHolder.await(5, TimeUnit.SECONDS);
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(ex);
                    }
                }
                return super.price(bond, terms, request);
            }
        };

        BatchBondPricingEngine engineForInterruptedClose = new BatchBondPricingEngine(
                gatedForCloseInterrupt, new BatchProcessingConfig(20, 1, 20), tf, 5_000L);
        Thread activeCaller = new Thread(() -> engineForInterruptedClose.executeParallel(mixedValidBatch(3)));
        AtomicBoolean closerInterruptedFlag = new AtomicBoolean(false);
        Thread closerThread = new Thread(() -> {
            engineForInterruptedClose.close();
            closerInterruptedFlag.set(Thread.currentThread().isInterrupted());
        });

        try {
            activeCaller.start();
            assertThat(holderEntered.await(5, TimeUnit.SECONDS)).isTrue();
            closerThread.start();
            while (!engineForInterruptedClose.isShutdown()) {
                Thread.onSpinWait();
            }

            // Interrupt closerThread while awaiting writeLock(5s); must force shutdown & preserve interrupt flag
            closerThread.interrupt();
            closerThread.join(5_000L);
            activeCaller.join(5_000L);

            assertThat(closerInterruptedFlag.get()).isTrue();
            assertThat(activeCaller.isAlive()).isFalse();
            assertThat(engineForInterruptedClose.isShutdown()).isTrue();
        } finally {
            releaseHolder.countDown();
            engineForInterruptedClose.close();
        }
    }

    @Test
    void repeatedExecutionsAndLargeBatchProduceDeterministicEquivalentResults() {
        BatchValuationRequest largeBatch = mixedValidBatch(500);

        try (BatchBondPricingEngine engine = new BatchBondPricingEngine(
                pricingEngine, new BatchProcessingConfig(1000, 4))) {
            BatchValuationResponse run1 = engine.executeSequential(largeBatch);
            BatchValuationResponse run2 = engine.executeParallel(largeBatch);
            BatchValuationResponse run3 = engine.executeParallel(largeBatch);

            assertThat(run1.batchId()).isNotEqualTo(run2.batchId());
            assertThat(run2.batchId()).isNotEqualTo(run3.batchId());
            assertThat(run1.successCount()).isEqualTo(500);
            assertThat(run2.successCount()).isEqualTo(500);
            assertThat(run3.successCount()).isEqualTo(500);

            for (int i = 0; i < 500; i++) {
                BondValuationResult r1 = run1.results().get(i).valuationResult();
                BondValuationResult r2 = run2.results().get(i).valuationResult();
                BondValuationResult r3 = run3.results().get(i).valuationResult();
                assertThat(r2).isEqualTo(r1);
                assertThat(r3).isEqualTo(r1);
            }
        }
    }

    @Test
    void handlesExecutorShutdownLifecycleCleanlyAndMaintainsThreadSafetyUnderConcurrentBatchCalls() throws Exception {
        // 1. Concurrent batch callers sharing one BatchBondPricingEngine
        BatchValuationRequest sharedRequest = mixedValidBatch(60);
        BatchValuationResponse reference = new BatchBondPricingEngine(pricingEngine, BatchProcessingConfig.defaults())
                .executeSequential(sharedRequest);

        try (BatchBondPricingEngine sharedEngine = new BatchBondPricingEngine(
                pricingEngine, new BatchProcessingConfig(200, 4))) {
            int callerThreads = 8;
            ExecutorService callers = Executors.newFixedThreadPool(callerThreads);
            try {
                List<Callable<BatchValuationResponse>> tasks = new ArrayList<>();
                for (int c = 0; c < callerThreads; c++) {
                    tasks.add(() -> sharedEngine.executeParallel(sharedRequest));
                }
                List<Future<BatchValuationResponse>> futures = callers.invokeAll(tasks);
                for (Future<BatchValuationResponse> future : futures) {
                    BatchValuationResponse resp = future.get();
                    assertThat(resp.successCount()).isEqualTo(60);
                    assertThat(resp.failureCount()).isZero();
                    for (int i = 0; i < 60; i++) {
                        assertThat(resp.results().get(i).valuationResult())
                                .isEqualTo(reference.results().get(i).valuationResult());
                    }
                }
            } finally {
                callers.shutdownNow();
            }

            // 2. Shutdown lifecycle check
            assertThat(sharedEngine.isShutdown()).isFalse();
            sharedEngine.shutdown();
            sharedEngine.shutdown(); // idempotent
            assertThat(sharedEngine.isShutdown()).isTrue();
            assertThat(sharedEngine.isTerminated()).isTrue();

            assertThatThrownBy(() -> sharedEngine.executeParallel(sharedRequest))
                    .isInstanceOf(DomainValidationException.class)
                    .hasMessageContaining("shut down");
        }
    }

    private BatchValuationRequest mixedValidBatch(int count) {
        List<BatchValuationItem> items = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            items.add(validItem(i));
        }
        return new BatchValuationRequest(items);
    }

    private BatchValuationItem validItem(int index) {
        return validItemWithId("ITEM-" + index, index);
    }

    private BatchValuationItem validItemWithId(String correlationId) {
        return validItemWithId(correlationId, 0);
    }

    private BatchValuationItem validItemWithId(String correlationId, int index) {
        CouponFrequency[] frequencies = CouponFrequency.values();
        DayCountConvention[] dayCounts = DayCountConvention.values();
        CompoundingConvention[] compoundings = CompoundingConvention.values();

        CouponFrequency freq = frequencies[index % frequencies.length];
        DayCountConvention dcc = dayCounts[index % dayCounts.length];
        CompoundingConvention comp = compoundings[index % compoundings.length];
        int years = 1 + (index % 8);

        LocalDate issue = LocalDate.of(2025, 1, 15);
        LocalDate maturity = issue.plusYears(years);
        LocalDate valuation = issue.plusDays(10 + (index % 150));

        String bondId = "BOND-" + correlationId;
        BigDecimal face = new BigDecimal(1000 + (index % 5) * 500);
        BigDecimal coupon = new BigDecimal("0.04").add(new BigDecimal("0.002").multiply(BigDecimal.valueOf(index % 10)));
        BigDecimal yield = new BigDecimal("0.035").add(new BigDecimal("0.002").multiply(BigDecimal.valueOf(index % 12)));

        return new BatchValuationItem(
                correlationId,
                bond(bondId, face.toPlainString(), issue, maturity),
                terms(coupon.toPlainString(), freq, dcc, comp),
                new ValuationRequest(bondId, valuation, yield, null, dcc, comp)
        );
    }

    private BatchValuationItem invalidYieldMissingItem(String correlationId) {
        return new BatchValuationItem(
                correlationId,
                bond("INV-" + correlationId, "1000.00", LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1)),
                terms("0.05", CouponFrequency.ANNUAL, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL),
                new ValuationRequest("INV-" + correlationId, LocalDate.of(2025, 1, 1), null, "OBS-MISSING",
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );
    }

    private static Bond bond(String id, String faceValue, LocalDate issue, LocalDate maturity) {
        return new Bond(id, "Batch Bond " + id, "BondX QA", USD, new BigDecimal(faceValue), issue, maturity);
    }

    private static BondTerms terms(
            String couponRate,
            CouponFrequency freq,
            DayCountConvention dcc,
            CompoundingConvention comp) {
        return new BondTerms(
                new CouponConfiguration(new BigDecimal(couponRate), freq, CouponPaymentRule.REGULAR),
                dcc, comp, freq
        );
    }
}
