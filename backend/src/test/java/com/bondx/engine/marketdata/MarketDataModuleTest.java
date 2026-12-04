package com.bondx.engine.marketdata;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.InterpolationMethod;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.MarketDataSnapshot;
import com.bondx.model.market.MarketObservation;
import com.bondx.model.market.YieldCurve;
import com.bondx.service.MarketDataService;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MarketDataModuleTest {

    private static final Currency EUR = Currency.getInstance("EUR");
    private static final Currency USD = Currency.getInstance("USD");

    @Test
    void importsValidSyntheticCsvResourceAndStoresSnapshot() throws IOException {
        MarketDataService service = new MarketDataService();

        MarketDataSnapshot snapshot;
        try (InputStream stream = getClass().getResourceAsStream("/market-data/synthetic-eur-curve-sample.csv")) {
            assertThat(stream).isNotNull();
            snapshot = service.importCsv("synthetic-eur-curve-sample.csv", new InputStreamReader(stream, StandardCharsets.UTF_8));
        }

        assertThat(snapshot.snapshotId()).isNotBlank();
        assertThat(snapshot.sourceFile()).isEqualTo("synthetic-eur-curve-sample.csv");
        assertThat(snapshot.observationCount()).isEqualTo(4);
        assertThat(snapshot.observations()).hasSize(4);
        assertThat(snapshot.observationDates()).containsExactly(LocalDate.of(2025, 6, 2));
        assertThat(snapshot.observations().get(0).marketData().yield()).isEqualByComparingTo("-0.0025");

        assertThat(service.getSnapshot(snapshot.snapshotId())).isEqualTo(snapshot);
        assertThat(service.listSnapshots()).containsExactly(snapshot);
    }

    @Test
    void rejectsEmptyAndHeaderOnlyCsv() {
        MarketDataService service = new MarketDataService();

        assertThatThrownBy(() -> service.importCsv("empty.csv", new StringReader("")))
                .isInstanceOf(MarketDataImportException.class)
                .hasMessageContaining("empty");

        String headerOnly = "observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield\n";
        assertThatThrownBy(() -> service.importCsv("header-only.csv", new StringReader(headerOnly)))
                .isInstanceOf(MarketDataImportException.class)
                .hasMessageContaining("no data rows");
    }

    @Test
    void rejectsMissingRequiredColumns() {
        MarketDataService service = new MarketDataService();
        String missingCurrencyColumn = """
                observation_id,observation_date,instrument_id,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,2026-06-02,1Y,0.0350
                """;

        assertThatThrownBy(() -> service.importCsv("missing-col.csv", new StringReader(missingCurrencyColumn)))
                .isInstanceOf(MarketDataImportException.class)
                .satisfies(ex -> {
                    MarketDataImportException importEx = (MarketDataImportException) ex;
                    assertThat(importEx.getErrors())
                            .anyMatch(err -> err.rowNumber() == 1 && err.field().equals("currency"));
                });
    }

    @Test
    void rejectsMalformedAndNonExistentDatesWithRowNumbers() {
        MarketDataService service = new MarketDataService();
        String badDatesCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,02-06-2025,INST-1,USD,2026-06-02,,0.0420
                OBS-2,2025-02-30,INST-2,USD,2026-06-02,,0.0430
                """;

        assertThatThrownBy(() -> service.importCsv("bad-dates.csv", new StringReader(badDatesCsv)))
                .isInstanceOf(MarketDataImportException.class)
                .satisfies(ex -> {
                    List<MarketDataRowError> errors = ((MarketDataImportException) ex).getErrors();
                    assertThat(errors).hasSize(2);
                    assertThat(errors.get(0).rowNumber()).isEqualTo(2);
                    assertThat(errors.get(0).field()).isEqualTo("observation_date");
                    assertThat(errors.get(1).rowNumber()).isEqualTo(3);
                    assertThat(errors.get(1).field()).isEqualTo("observation_date");
                });
    }

    @Test
    void rejectsInvalidIsoCurrencyCodes() {
        MarketDataService service = new MarketDataService();
        String badCurrencyCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,usd,2026-06-02,,0.0420
                OBS-2,2025-06-02,INST-2,XYZ,2026-06-02,,0.0430
                """;

        assertThatThrownBy(() -> service.importCsv("bad-ccy.csv", new StringReader(badCurrencyCsv)))
                .isInstanceOf(MarketDataImportException.class)
                .satisfies(ex -> {
                    List<MarketDataRowError> errors = ((MarketDataImportException) ex).getErrors();
                    assertThat(errors).hasSize(2);
                    assertThat(errors).allMatch(err -> err.field().equals("currency"));
                    assertThat(errors).extracting(MarketDataRowError::rowNumber).containsExactly(2, 3);
                });
    }

    @Test
    void rejectsInvalidYieldFormats() {
        MarketDataService service = new MarketDataService();
        String badYieldCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,USD,2026-06-02,,not_a_number
                OBS-2,2025-06-02,INST-2,USD,2027-06-02,,NaN
                """;

        assertThatThrownBy(() -> service.importCsv("bad-yield.csv", new StringReader(badYieldCsv)))
                .isInstanceOf(MarketDataImportException.class)
                .satisfies(ex -> {
                    List<MarketDataRowError> errors = ((MarketDataImportException) ex).getErrors();
                    assertThat(errors).hasSize(2);
                    assertThat(errors).allMatch(err -> err.field().equals("yield"));
                });
    }

    @Test
    void acceptsNegativeMarketYieldsWithExactBigDecimalPrecision() {
        MarketDataService service = new MarketDataService();
        String negativeYieldCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-NEG-1,2025-06-02,DE-1Y,EUR,,1Y,-0.004525
                OBS-NEG-2,2025-06-02,CH-2Y,CHF,2027-06-02,,-0.0075
                """;

        MarketDataSnapshot snapshot = service.importCsv("neg-yield.csv", new StringReader(negativeYieldCsv));

        assertThat(snapshot.observations().get(0).marketData().yield()).isEqualTo(new BigDecimal("-0.004525"));
        assertThat(snapshot.observations().get(0).maturityDate()).isEqualTo(LocalDate.of(2026, 6, 2));
        assertThat(snapshot.observations().get(1).marketData().yield()).isEqualTo(new BigDecimal("-0.0075"));
    }

    @Test
    void rejectsDuplicateObservationIdAndDuplicateObservationKey() {
        MarketDataService service = new MarketDataService();
        String duplicateCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,USD,2026-06-02,,0.0410
                OBS-1,2025-06-02,INST-2,USD,2027-06-02,,0.0420
                OBS-3,2025-06-02,INST-1,USD,2026-06-02,,0.0415
                """;

        assertThatThrownBy(() -> service.importCsv("dup.csv", new StringReader(duplicateCsv)))
                .isInstanceOf(MarketDataImportException.class)
                .satisfies(ex -> {
                    List<MarketDataRowError> errors = ((MarketDataImportException) ex).getErrors();
                    assertThat(errors).hasSize(2);
                    assertThat(errors.get(0).rowNumber()).isEqualTo(3);
                    assertThat(errors.get(0).field()).isEqualTo("observation_id");
                    assertThat(errors.get(1).rowNumber()).isEqualTo(4);
                    assertThat(errors.get(1).field()).isEqualTo("observation");
                });
    }

    @Test
    void rejectsMaturityNotAfterObservationDateAndConflictingTenor() {
        MarketDataService service = new MarketDataService();
        String badMaturityCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,USD,2025-06-02,,0.0410
                OBS-2,2025-06-02,INST-2,USD,2025-05-01,,0.0420
                OBS-3,2025-06-02,INST-3,USD,2027-06-02,1Y,0.0430
                """;

        assertThatThrownBy(() -> service.importCsv("bad-maturity.csv", new StringReader(badMaturityCsv)))
                .isInstanceOf(MarketDataImportException.class)
                .satisfies(ex -> {
                    List<MarketDataRowError> errors = ((MarketDataImportException) ex).getErrors();
                    assertThat(errors).hasSize(3);
                    assertThat(errors).extracting(MarketDataRowError::rowNumber).containsExactly(2, 3, 4);
                });
    }

    @Test
    void reportsAllRowErrorsUnderAllOrNothingPolicyWithoutCreatingSnapshot() {
        MarketDataService service = new MarketDataService();
        String mixedCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-OK,2025-06-02,INST-1,USD,2026-06-02,,0.0410
                ,2025-06-02,INST-2,BAD,2025-06-01,,bad
                """;

        assertThatThrownBy(() -> service.importCsv("mixed.csv", new StringReader(mixedCsv)))
                .isInstanceOf(MarketDataImportException.class)
                .satisfies(ex -> {
                    List<MarketDataRowError> errors = ((MarketDataImportException) ex).getErrors();
                    assertThat(errors).hasSize(4);
                    assertThat(errors).allMatch(err -> err.rowNumber() == 3);
                });

        assertThat(service.listSnapshots()).isEmpty();
    }

    @Test
    void enforcesSnapshotImmutabilityAndDefensiveCopies() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-01-10T09:30:00Z"), ZoneOffset.UTC);
        MarketDataSnapshotFactory factory = new MarketDataSnapshotFactory(fixedClock);
        MarketObservation obs = new MarketObservation(
                new MarketData("OBS-1", LocalDate.of(2025, 6, 2), new BigDecimal("0.0410"), USD, "INST-1"),
                LocalDate.of(2026, 6, 2),
                "1Y"
        );
        List<MarketObservation> mutableInput = new ArrayList<>();
        mutableInput.add(obs);

        MarketDataSnapshot snapshot = factory.createSnapshot("usd.csv", mutableInput);
        mutableInput.clear();

        assertThat(snapshot.createdAt()).isEqualTo(Instant.parse("2026-01-10T09:30:00Z"));
        assertThat(snapshot.observationDates()).containsExactly(LocalDate.of(2025, 6, 2));
        assertThat(snapshot.observations()).hasSize(1);
        assertThatThrownBy(() -> snapshot.observations().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> snapshot.observationDates().add(LocalDate.of(2026, 1, 1)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void producesOrderIndependentDeterministicHashAndDistinguishesMeaningfulChanges() {
        MarketDataService service = new MarketDataService();
        String csvOrderA = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,EUR,2026-06-02,1Y,-0.0025
                OBS-2,2025-06-02,INST-2,EUR,2027-06-02,2Y,0.0040
                """;
        String csvReorderedWithTrailingZeros = "observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield\r\n"
                + " OBS-2 , 2025-06-02 , INST-2 , EUR , 2027-06-02 , 2Y , 0.004 \r\n"
                + " OBS-1 , 2025-06-02 , INST-1 , EUR , 2026-06-02 , 1Y , -0.00250 \r\n";
        String csvDifferentYield = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,EUR,2026-06-02,1Y,-0.0025
                OBS-2,2025-06-02,INST-2,EUR,2027-06-02,2Y,0.0041
                """;
        String csvDifferentInstrument = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,EUR,2026-06-02,1Y,-0.0025
                OBS-2,2025-06-02,INST-9,EUR,2027-06-02,2Y,0.0040
                """;

        MarketDataSnapshot first = service.importCsv("run1.csv", new StringReader(csvOrderA));
        MarketDataSnapshot reordered = service.importCsv("run2.csv", new StringReader(csvReorderedWithTrailingZeros));
        MarketDataSnapshot diffYield = service.importCsv("run3.csv", new StringReader(csvDifferentYield));
        MarketDataSnapshot diffInstrument = service.importCsv("run4.csv", new StringReader(csvDifferentInstrument));

        assertThat(first.snapshotId()).isNotEqualTo(reordered.snapshotId());
        assertThat(first.contentHash()).hasSize(64);
        assertThat(first.contentHash()).isEqualTo(reordered.contentHash());
        assertThat(first.contentHash()).isNotEqualTo(diffYield.contentHash());
        assertThat(first.contentHash()).isNotEqualTo(diffInstrument.contentHash());
    }

    @Test
    void buildsYieldCurveFromValidObservationsAndRejectsMixedDatesOrCurrencies() throws IOException {
        MarketDataService service = new MarketDataService();
        MarketDataSnapshot snapshot;
        try (InputStream stream = getClass().getResourceAsStream("/market-data/synthetic-eur-curve-sample.csv")) {
            assertThat(stream).isNotNull();
            snapshot = service.importCsv("synthetic-eur-curve-sample.csv", new InputStreamReader(stream, StandardCharsets.UTF_8));
        }

        YieldCurve curve = service.buildYieldCurve(
                snapshot.snapshotId(),
                "EUR-SYN-CURVE",
                LocalDate.of(2025, 6, 2),
                EUR,
                CompoundingConvention.ANNUAL,
                InterpolationMethod.LINEAR
        );

        assertThat(curve.curveId()).isEqualTo("EUR-SYN-CURVE");
        assertThat(curve.interpolationMethod()).isEqualTo(InterpolationMethod.LINEAR);
        assertThat(curve.points()).hasSize(4);
        assertThat(curve.points().get(0).yield()).isEqualByComparingTo("-0.0025");
        assertThat(curve.points().get(3).maturityDate()).isEqualTo(LocalDate.of(2035, 6, 2));

        String mixedDateCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,EUR,2026-06-02,,0.0100
                OBS-2,2025-06-03,INST-2,EUR,2027-06-03,,0.0120
                """;
        MarketDataSnapshot mixedDateSnapshot = service.importCsv("mixed-date.csv", new StringReader(mixedDateCsv));
        assertThatThrownBy(() -> service.buildYieldCurve(
                mixedDateSnapshot.snapshotId(),
                "EUR-MIXED-DATE",
                LocalDate.of(2025, 6, 2),
                EUR,
                CompoundingConvention.ANNUAL,
                InterpolationMethod.NONE
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("Incompatible observationDate");

        String mixedCurrencyCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-1,2025-06-02,INST-1,EUR,2026-06-02,,0.0100
                OBS-2,2025-06-02,INST-2,USD,2027-06-02,,0.0420
                """;
        MarketDataSnapshot mixedCurrencySnapshot = service.importCsv("mixed-ccy.csv", new StringReader(mixedCurrencyCsv));
        assertThatThrownBy(() -> service.buildYieldCurve(
                mixedCurrencySnapshot.snapshotId(),
                "EUR-MIXED-CCY",
                LocalDate.of(2025, 6, 2),
                EUR,
                CompoundingConvention.ANNUAL,
                InterpolationMethod.NONE
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("Incompatible currency");

        String duplicateMaturityCsv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-A,2025-06-02,INST-A,EUR,2027-06-02,,0.0100
                OBS-B,2025-06-02,INST-B,EUR,2027-06-02,,0.0120
                """;
        MarketDataSnapshot dupMatSnapshot = service.importCsv("dup-mat.csv", new StringReader(duplicateMaturityCsv));
        assertThatThrownBy(() -> service.buildYieldCurve(
                dupMatSnapshot.snapshotId(),
                "EUR-DUP-MAT",
                LocalDate.of(2025, 6, 2),
                EUR,
                CompoundingConvention.ANNUAL,
                InterpolationMethod.NONE
        ))
                .isInstanceOf(DomainValidationException.class)
                .hasMessageContaining("Duplicate maturityDate");
    }

    @Test
    void supportsSafeConcurrentSnapshotInsertionAndListing() throws Exception {
        MarketDataService service = new MarketDataService();
        int threadCount = 8;
        int importsPerThread = 5;
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);

        try {
            List<Callable<List<MarketDataSnapshot>>> tasks = new ArrayList<>();
            for (int t = 0; t < threadCount; t++) {
                final int worker = t;
                tasks.add(() -> {
                    startGate.await();
                    List<MarketDataSnapshot> created = new ArrayList<>();
                    for (int i = 0; i < importsPerThread; i++) {
                        String csv = """
                                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                                OBS-%d-%d,2025-06-02,INST-%d-%d,USD,2026-06-02,1Y,0.0425
                                """.formatted(worker, i, worker, i);
                        MarketDataSnapshot snapshot = service.importCsv(
                                "worker-" + worker + "-" + i + ".csv",
                                new StringReader(csv)
                        );
                        created.add(snapshot);
                        assertThat(service.getSnapshot(snapshot.snapshotId())).isEqualTo(snapshot);
                        assertThat(service.listSnapshots()).isNotEmpty();
                    }
                    return created;
                });
            }

            startGate.countDown();
            List<Future<List<MarketDataSnapshot>>> futures = pool.invokeAll(tasks);
            int totalCreated = 0;
            for (Future<List<MarketDataSnapshot>> future : futures) {
                totalCreated += future.get().size();
            }

            List<MarketDataSnapshot> allSnapshots = service.listSnapshots();
            assertThat(totalCreated).isEqualTo(threadCount * importsPerThread);
            assertThat(allSnapshots).hasSize(totalCreated);
            assertThatThrownBy(() -> allSnapshots.clear())
                    .isInstanceOf(UnsupportedOperationException.class);
        } finally {
            pool.shutdownNow();
        }
    }
}
