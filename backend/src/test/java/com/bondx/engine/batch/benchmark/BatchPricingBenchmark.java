package com.bondx.engine.batch.benchmark;

import com.bondx.engine.batch.BatchBondPricingEngine;
import com.bondx.engine.batch.BatchExecutionMode;
import com.bondx.engine.batch.BatchProcessingConfig;
import com.bondx.engine.batch.BatchValuationItem;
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
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Reproducible JMH benchmark evaluating sequential vs bounded-parallel batch valuation performance
 * across small ({@code 10}), medium ({@code 250}), and large ({@code 2000}) representative bond batches.
 * <p>
 * Located strictly in {@code src/test/java} and intentionally excluded from Maven Surefire unit tests
 * (not named {@code *Test.java}).
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@Warmup(iterations = 4, time = 2, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 2, timeUnit = TimeUnit.SECONDS)
@Fork(2)
public class BatchPricingBenchmark {

    private static final Currency USD = Currency.getInstance("USD");

    @Param({"10", "250", "2000"})
    public int batchSize;

    @Param({"SEQUENTIAL", "PARALLEL"})
    public BatchExecutionMode mode;

    private BatchBondPricingEngine batchEngine;
    private BatchValuationRequest request;

    @Setup(Level.Trial)
    public void setUp() {
        BatchProcessingConfig config = BatchProcessingConfig.defaults();
        batchEngine = new BatchBondPricingEngine(new BondPricingEngine(), config);
        request = buildRepresentativeBatch(batchSize);
    }

    @TearDown(Level.Trial)
    public void tearDown() {
        if (batchEngine != null) {
            batchEngine.close();
        }
    }

    @Benchmark
    public BatchValuationResponse priceBatch() {
        return batchEngine.execute(request, mode);
    }

    public static void main(String[] args) throws RunnerException {
        System.out.printf(
                Locale.ROOT,
                "JVM=%s (%s), OS=%s %s (%s), CPUs=%d, DefaultConcurrency=%d, DefaultQueueCapacity=%d%n",
                System.getProperty("java.version"),
                System.getProperty("java.vm.name"),
                System.getProperty("os.name"),
                System.getProperty("os.version"),
                System.getProperty("os.arch"),
                Runtime.getRuntime().availableProcessors(),
                BatchProcessingConfig.defaultConcurrency(),
                BatchProcessingConfig.DEFAULT_QUEUE_CAPACITY
        );

        Options opt = new OptionsBuilder()
                .include(BatchPricingBenchmark.class.getName())
                .build();

        Collection<RunResult> results = new Runner(opt).run();

        System.out.println("\n=== BondX Batch Benchmark Summary ===");
        System.out.printf("%-10s %-12s %12s %18s %20s%n",
                "BatchSize", "Mode", "BatchMs", "Throughput(val/s)", "AmortizedTime(us/val)");
        for (RunResult r : results) {
            int size = Integer.parseInt(r.getParams().getParam("batchSize"));
            String execMode = r.getParams().getParam("mode");
            double avgBatchMs = r.getPrimaryResult().getScore();
            double throughputPerSec = (size * 1000.0) / avgBatchMs;
            double amortizedUsPerVal = (avgBatchMs * 1000.0) / size;
            System.out.printf(Locale.ROOT, "%-10d %-12s %12.4f %18.2f %20.2f%n",
                    size, execMode, avgBatchMs, throughputPerSec, amortizedUsPerVal);
        }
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
            int years = 2 + (i % 9); // 2 to 10 years maturity -> 2 to 120 cash flows

            LocalDate issueDate = LocalDate.of(2025, 1, 15);
            LocalDate maturityDate = issueDate.plusYears(years);
            LocalDate valuationDate = issueDate.plusDays(45 + (i % 120));

            String bondId = "BENCH-BOND-" + i;
            String correlationId = "ITEM-" + i;
            BigDecimal faceValue = new BigDecimal(1000 + (i % 5) * 1000);
            BigDecimal couponRate = new BigDecimal("0.03").add(new BigDecimal("0.0025").multiply(BigDecimal.valueOf(i % 12)));
            BigDecimal marketYield = new BigDecimal("0.035").add(new BigDecimal("0.002").multiply(BigDecimal.valueOf(i % 15)));

            Bond bond = new Bond(bondId, "Benchmark Bond " + i, "BondX Bench", USD, faceValue, issueDate, maturityDate);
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
