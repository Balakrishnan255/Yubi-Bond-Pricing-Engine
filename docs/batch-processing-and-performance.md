# BondX Batch Processing & Performance Engineering (`com.bondx.engine.batch`)

## 1. Architecture Overview

`com.bondx.engine.batch` provides deterministic sequential and bounded-parallel batch valuation by orchestrating [`BondPricingEngine`](../backend/src/main/java/com/bondx/engine/pricing/BondPricingEngine.java) across independent bond valuation items without duplicating financial math or altering any core pricing/day-count/schedule engine.

- **`BatchBondPricingEngine`**: Thread-safe batch orchestrator (`AutoCloseable`) exposing `executeSequential`, `executeParallel`, and `execute(request, mode)`.
- **`BatchProcessingConfig`**: Validates and bounds `maxBatchSize` (default `10,000`, cap `100,000`), `concurrency` (default `Runtime.availableProcessors()`, cap `256`), and `queueCapacity` (default `10,000`, cap `200,000`).
- **`BatchExecutionMode`**: `SEQUENTIAL` or `PARALLEL`.
- **`BatchValuationRequest` & `BatchValuationItem`**: Immutable request wrappers holding unique non-blank `correlationId` values alongside `(Bond, BondTerms, ValuationRequest, optional MarketData)`.
- **`BatchValuationResponse` & `BatchValuationItemResult` & `BatchProcessingMetadata`**: Immutable responses tracking `batchId`, `totalCount`, `successCount`, `failureCount`, strictly ordered per-item outcomes (`SUCCESS` / `FAILURE`), coarse `BatchFailureType` (`NONE`, `VALIDATION_ERROR`, `PROCESSING_ERROR`, `TASK_REJECTED`, `INTERRUPTED`), execution metadata, and monotonic `processingDuration`.

---

## 2. Executor Queue, Bounded Concurrency & Overload Policy

### Sequential Execution
- Evaluates each `BatchValuationItem` sequentially on the calling thread (`configuredConcurrency = 1`, `configuredQueueCapacity = 0`).
- Zero queue, thread-scheduling, or `Future` overhead.

### Configuration Knobs & Distinct Bounds (`BatchProcessingConfig`)

| Parameter | Default | Hard Limit | Scope | Purpose |
|---|---:|---:|---|---|
| `maxBatchSize` | `10,000` | `1..100,000` | Per `BatchValuationRequest` | Rejects oversized single-batch requests fail-fast before execution starts. |
| `queueCapacity` | `10,000` | `1..200,000` | Shared `ArrayBlockingQueue` across all concurrent batches on one engine | Caps queued unstarted `FutureTask` objects in heap; full-queue overflow triggers per-item `TASK_REJECTED`. |
| `concurrency` | `availableProcessors()` | `1..256` | Shared fixed worker pool (`ThreadPoolExecutor`) | Caps maximum simultaneous pricing worker threads (`bondx-batch-worker-*`) regardless of concurrent caller count. |

Notice that setting `maxBatchSize <= concurrency + queueCapacity` guarantees a single uncontended batch fits within the pool; larger or multiple concurrent batches rely on bounded queue saturation + per-item `TASK_REJECTED` isolation.

### Bounded Parallel Executor Configuration
- Uses a dedicated bounded `ThreadPoolExecutor(concurrency, concurrency, 0L, MILLISECONDS, new ArrayBlockingQueue<>(config.queueCapacity()), namedDaemonFactory, new ThreadPoolExecutor.AbortPolicy())`.
- Worker threads are named `bondx-batch-worker-*` (`daemon = true`).
- **Does not use `ForkJoinPool.commonPool()`** or `Collection.parallelStream()`.
- **Bounded memory & thread count:** Even under heavy concurrent multi-caller submissions to a shared `BatchBondPricingEngine`, active worker threads never exceed `config.concurrency()` and queued tasks never exceed `config.queueCapacity()`.

### Overload & Rejection Policy Trade-offs
When workers (`concurrency`) and the bounded `ArrayBlockingQueue` (`queueCapacity`) are both full, `AbortPolicy` raises `RejectedExecutionException`. Inside `BatchBondPricingEngine`, every rejected item is isolated per item into a `FAILURE` result with `BatchFailureType.TASK_REJECTED` at its exact index:

- **Why `AbortPolicy` + per-item `TASK_REJECTED` was chosen:**
  - **Memory safety:** Strictly bounds queued `FutureTask` objects in memory rather than buffering unbounded concurrent bursts.
  - **Deterministic non-blocking caller behavior & fail-fast backpressure:** Submitting callers receive complete responses immediately under overload rather than silently stalling HTTP/worker threads.
  - **Complete response invariant:** Rejecting tasks per-item rather than throwing mid-batch ensures already-queued items complete and rejected items receive explicit `TASK_REJECTED` records with zero silent drops.
- **Why not `CallerRunsPolicy`:** Running overflow tasks on the submitting caller thread breaks strict pool isolation (`effective concurrency` grows by the number of caller threads), creates unpredictable caller thread latency stalls, and hides overload events from callers monitoring rejection rates.
- **Why not `DiscardPolicy` / `DiscardOldestPolicy`:** Silently dropping queued tasks violates the exactly-one-result-per-item contract and risks hanging callers on incomplete futures.

---

## 3. Shutdown & Lifecycle Contract

`BatchBondPricingEngine` coordinates `executeParallel(...)` and `shutdown()` / `close()` with an atomic shutdown flag (`closed`) and a `ReentrantReadWriteLock` (`lifecycleLock`):

1. **New calls after shutdown:** Any `executeParallel(...)` invoked after `close()`/`shutdown()` begins checks `isShutdown()` before and inside `lifecycleLock.readLock()` and immediately throws `DomainValidationException` without queuing work. `executeSequential(...)` continues to work on the calling thread without using the executor pool.
2. **Active batches during `close()` / `shutdown()`:** `shutdown()` sets `closed = true` first, then waits up to `5` seconds (`lifecycleLock.writeLock().tryLock(5, SECONDS)`) for active in-flight parallel batches holding `readLock()` to finish submitting and collecting their items before calling `executor.shutdown()`.
3. **Timeout & forced termination (`tryLock == false` or `InterruptedException` on `close()`):**
   - If active batches still hold `readLock()` when the 5-second `writeLock().tryLock(...)` expires (`tryLock` returns `false`), `shutdown()` calls `executor.shutdown()` (any remaining items still inside `runParallel`'s submission loop hit `RejectedExecutionException` and become `TASK_REJECTED`), then waits up to 5 seconds via `executor.awaitTermination(...)`.
   - If tasks remain blocked, or if the thread invoking `close()`/`shutdown()` is interrupted while awaiting `tryLock` or `awaitTermination`, `forceShutdownAndCancelQueued()` runs `executor.shutdownNow()` AND **explicitly cancels every drained unstarted `Future<?>` (`future.cancel(false)`)** before restoring `Thread.currentThread().interrupt()`. Cancelling drained tasks guarantees active `runParallel` callers awaiting `future.get()` wake immediately with `CancellationException` -> `TASK_REJECTED` instead of hanging indefinitely.
4. **Caller thread interruption (`InterruptedException`):** If the calling thread waiting on `future.get()` is interrupted, remaining pending futures are cancelled (`future.cancel(true)`), incomplete items are recorded as `BatchFailureType.INTERRUPTED`, the complete `BatchValuationResponse` is returned, and **`Thread.currentThread().interrupt()` is restored** so the interrupt flag is never swallowed.

---

## 4. Ordering, Determinism & Exactly-One-Result Guarantee

1. **Exact index ordering:** Parallel execution submits items `[0 .. n-1]` into an ordered `List<Future<BatchValuationItemResult>>` and drains them strictly in index order.
2. **Correlation ID & parity:** Repeated sequential and parallel runs with identical valid inputs produce identical `BondValuationResult` values and preserve every `correlationId`.
3. **Exactly-one-result-per-item:** For any accepted batch (`1 <= items.size() <= config.maxBatchSize()` and `!isShutdown()` at start), the returned `BatchValuationResponse` always satisfies `totalCount == results.size() == successCount + failureCount == items.size()` across `SUCCESS`, `VALIDATION_ERROR`, `PROCESSING_ERROR`, `TASK_REJECTED`, and `INTERRUPTED`. Invalid valuations never silently default to `0`.

---

## 5. Reproducible JMH Benchmark Methodology & Measured Results

### Harness Configuration (Audit-Revised)
- Benchmark class: [`BatchPricingBenchmark`](../backend/src/test/java/com/bondx/engine/batch/benchmark/BatchPricingBenchmark.java) (JMH `1.37`, isolated in `src/test/java`, excluded from unit tests).
- Input preparation (`buildRepresentativeBatch(batchSize)` and `BatchBondPricingEngine` setup) runs once per trial in `@Setup(Level.Trial)`, excluded from timed `@Benchmark` invocations; `BatchBondPricingEngine.close()` runs in `@TearDown(Level.Trial)`. Both `SEQUENTIAL` and `PARALLEL` modes evaluate identical immutable 2–10Y mixed-convention schedules.
- Protocol: `4` warmup iterations (`2s` each), `5` measurement iterations (`2s` each), **`2` independent JVM forks** (`10` total measurement samples per configuration, `Mode.AverageTime`, `ms/op`).

### Reproducible Commands (Windows PowerShell)
```powershell
cd d:\Yubi-Bond-Pricing-Engine\backend
.\mvnw.cmd test-compile
.\mvnw.cmd -q dependency:build-classpath "-DincludeScope=test" "-Dmdep.outputFile=target\test-classpath.txt"
$cp = "target\test-classes;target\classes;" + (Get-Content target\test-classpath.txt -Raw).Trim()
java -cp $cp com.bondx.engine.batch.benchmark.BatchPricingBenchmark
```

### Measured Environment
- **JVM:** `21.0.12` (Java HotSpot(TM) 64-Bit Server VM, `21.0.12+7-LTS-205`)
- **OS / Arch:** `Windows 11 10.0 (amd64)`
- **Logical CPUs / Configured Concurrency / Queue Capacity:** `12` / `12` / `10,000`

### Actual Measured JMH Results (2 Forks, 10 Samples per Row)

> [!NOTE]
> **Amortized Batch Time vs. Individual-Item Latency:** `Amortized Time / Valuation` below equals `Avg Batch Time (ms) * 1000 / BatchSize`. It measures total batch throughput amortized across `N` items, **not** individual per-bond wall-clock latencies (which were not measured individually and vary between short `ANNUAL` 2-flow schedules, long `MONTHLY` 120-flow schedules, and parallel queue wait times).

| Batch Size | Mode | Avg Batch Time (ms/op) | 99.9% CI Error (ms/op) | Throughput (valuations/s) | Amortized Time / Valuation (us) | Speedup vs Seq |
|---:|---|---:|---:|---:|---:|---:|
| `10` | `SEQUENTIAL` | `16.802` | `± 1.393` | `595.18` | `1,680.17` | `1.00x` |
| `10` | `PARALLEL` | `6.958` | `± 1.598` | `1,437.23` | `695.78` | `2.41x` |
| `250` | `SEQUENTIAL` | `420.203` | `± 86.190` | `594.95` | `1,680.81` | `1.00x` |
| `250` | `PARALLEL` | `121.609` | `± 11.806` | `2,055.76` | `486.44` | `3.46x` |
| `2000` | `SEQUENTIAL` | `3,553.964` | `± 160.363` | `562.75` | `1,776.98` | `1.00x` |
| `2000` | `PARALLEL` | `965.591` | `± 113.552` | `2,071.27` | `482.80` | `3.68x` |

---

## 6. Performance Trade-offs & Scalability Limitations

1. **Why parallelism improves representative batches & scales with size:** Amortized batch compute (`~1.68 ms` per mixed 2–10Y 40-digit bond single-threaded) outweighs worker coordination as batch size grows: amortized batch time per valuation improves from `695.78 us` (`batchSize = 10`, `2.41x` speedup) to `482.80 us` (`batchSize = 2000`, `3.68x` speedup).
2. **Why tiny or cold-pool batches may not gain from parallelism:** Queueing futures and coordinating worker wakeups carry fixed overhead, and creating a fresh pool per small batch adds thread-startup latency. For batches of `1–3` simple schedules where compute takes `< 1 ms`, `SEQUENTIAL` avoids pool overhead entirely.
3. **Sub-linear scaling (`~3.7x` on 12 logical CPUs):** Driven by hyperthreading/P+E core asymmetry, 40-digit `BigDecimal` allocation/GC pressure across threads, and tail latency from 10-year monthly (`120`-period) bonds.
4. **Queue sizing consideration:** When multiple concurrent callers share one `BatchBondPricingEngine`, ensure `queueCapacity` reflects desired peak concurrent backlog (`> concurrency`), or handle `BatchFailureType.TASK_REJECTED` retries upstream.
