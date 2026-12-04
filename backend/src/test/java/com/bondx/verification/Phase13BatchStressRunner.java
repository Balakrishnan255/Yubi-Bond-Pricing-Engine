package com.bondx.verification;

import com.bondx.engine.batch.BatchBondPricingEngine;
import com.bondx.engine.batch.BatchExecutionMode;
import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchProcessingConfig;
import com.bondx.engine.batch.BatchValuationItem;
import com.bondx.engine.batch.BatchValuationItemResult;
import com.bondx.engine.batch.BatchValuationRequest;
import com.bondx.engine.batch.BatchValuationResponse;
import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.model.market.ValuationRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;

/**
 * Reproducible stress harness for Phase 13.3 measuring sequential vs bounded-parallel batch workloads
 * across 10, 250, 2,000, 10,000, and 25,000 bond valuations alongside memory delta and strict ordering.
 * <p>
 * Not named {@code *Test.java} so normal unit test builds stay fast; execute explicitly after {@code test-compile}.
 */
public final class Phase13BatchStressRunner {

    private static final Currency USD = Currency.getInstance("USD");

    private Phase13BatchStressRunner() {
    }

    public static void main(String[] args) {
        int[] workloadSizes = {10, 250, 2_000, 10_000, 25_000};

        System.out.printf(
                Locale.ROOT,
                "JVM=%s, OS=%s %s (%s), CPUs=%d, DefaultConcurrency=%d%n",
                System.getProperty("java.version"),
                System.getProperty("os.name"),
                System.getProperty("os.version"),
                System.getProperty("os.arch"),
                Runtime.getRuntime().availableProcessors(),
                BatchProcessingConfig.defaultConcurrency()
        );

        BatchBondPricingEngine engine = new BatchBondPricingEngine(
                new BondPricingEngine(),
                new BatchProcessingConfig(25_000, BatchProcessingConfig.defaultConcurrency(), 25_000)
        );

        try {
            // JIT warmup
            BatchValuationRequest warmupReq = buildRepresentativeBatch(250);
            for (int w = 0; w < 3; w++) {
                engine.executeSequential(warmupReq);
                engine.executeParallel(warmupReq);
            }

            System.out.println("\n=== BondX Phase 13.3 Batch Stress Measurements ===");
            System.out.printf("%-8s %-10s %10s %14s %15s %9s %9s %9s %11s%n",
                    "Size", "Mode", "ElapsedMs", "Throughput/s", "Amortized(us)",
                    "Success", "Failed", "Rejected", "HeapDeltaMB");

            for (int size : workloadSizes) {
                BatchValuationRequest request = buildRepresentativeBatch(size);

                double seqMs = measureRun(engine, request, BatchExecutionMode.SEQUENTIAL);
                double parMs = measureRun(engine, request, BatchExecutionMode.PARALLEL);

                double speedup = seqMs / parMs;
                System.out.printf(Locale.ROOT, "-> Speedup for %d valuations: %.2fx (Sequential=%.2f ms vs Parallel=%.2f ms)%n",
                        size, speedup, seqMs, parMs);
            }
        } finally {
            engine.close();
        }
    }

    private static double measureRun(
            BatchBondPricingEngine engine,
            BatchValuationRequest request,
            BatchExecutionMode mode) {
        System.gc();
        long heapBefore = usedHeapBytes();
        long startNanos = System.nanoTime();
        BatchValuationResponse response = engine.execute(request, mode);
        long elapsedNanos = System.nanoTime() - startNanos;
        long heapAfter = usedHeapBytes();

        int rejected = 0;
        List<BatchValuationItemResult> results = response.results();
        if (results.size() != request.items().size()) {
            throw new IllegalStateException("Result count mismatch: " + results.size());
        }
        for (int i = 0; i < results.size(); i++) {
            BatchValuationItemResult r = results.get(i);
            if (!r.correlationId().equals(request.items().get(i).correlationId())) {
                throw new IllegalStateException("Ordering mismatch at index " + i);
            }
            if (r.failureType() == BatchFailureType.TASK_REJECTED) {
                rejected++;
            }
        }

        double elapsedMs = elapsedNanos / 1_000_000.0;
        double throughput = (request.items().size() * 1000.0) / Math.max(elapsedMs, 0.001);
        double amortizedUs = (elapsedMs * 1000.0) / request.items().size();
        double heapDeltaMb = (heapAfter - heapBefore) / (1024.0 * 1024.0);

        System.out.printf(Locale.ROOT, "%-8d %-10s %10.2f %14.2f %15.2f %9d %9d %9d %11.2f%n",
                request.items().size(),
                mode.name(),
                elapsedMs,
                throughput,
                amortizedUs,
                response.successCount(),
                response.failureCount(),
                rejected,
                heapDeltaMb);

        return elapsedMs;
    }

    private static long usedHeapBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }

    private static BatchValuationRequest buildRepresentativeBatch(int count) {
        CouponFrequency[] frequencies = {
                CouponFrequency.ANNUAL,
                CouponFrequency.SEMIANNUAL,
                CouponFrequency.QUARTERLY,
                CouponFrequency.MONTHLY
        };
        DayCountConvention[] dayCounts = {
                DayCountConvention.THIRTY_360_US,
                DayCountConvention.ACT_365_FIXED,
                DayCountConvention.ACT_360,
                DayCountConvention.ACT_ACT_ISDA
        };
        CompoundingConvention[] compoundings = {
                CompoundingConvention.ANNUAL,
                CompoundingConvention.SEMIANNUAL,
                CompoundingConvention.QUARTERLY,
                CompoundingConvention.CONTINUOUS
        };

        List<BatchValuationItem> items = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            CouponFrequency freq = frequencies[i % frequencies.length];
            DayCountConvention dcc = dayCounts[i % dayCounts.length];
            CompoundingConvention comp = compoundings[i % compoundings.length];
            int years = 2 + (i % 9);

            LocalDate issueDate = LocalDate.of(2025, 1, 15);
            LocalDate maturityDate = issueDate.plusYears(years);
            LocalDate valuationDate = issueDate.plusDays(45 + (i % 120));

            String bondId = "STRESS-BOND-" + i;
            String correlationId = "ITEM-" + i;
            BigDecimal faceValue = new BigDecimal(1000 + (i % 5) * 1000);
            BigDecimal couponRate = new BigDecimal("0.03")
                    .add(new BigDecimal("0.0025").multiply(BigDecimal.valueOf(i % 12)));
            BigDecimal marketYield = new BigDecimal("0.035")
                    .add(new BigDecimal("0.002").multiply(BigDecimal.valueOf(i % 15)));

            Bond bond = new Bond(bondId, "Stress Bond " + i, "BondX", USD, faceValue, issueDate, maturityDate);
            BondTerms terms = new BondTerms(
                    new CouponConfiguration(couponRate, freq, CouponPaymentRule.REGULAR),
                    dcc,
                    comp,
                    freq
            );
            ValuationRequest valReq = new ValuationRequest(bondId, valuationDate, marketYield, null, dcc, comp);
            items.add(new BatchValuationItem(correlationId, bond, terms, valReq));
        }
        return new BatchValuationRequest(items);
    }
}
