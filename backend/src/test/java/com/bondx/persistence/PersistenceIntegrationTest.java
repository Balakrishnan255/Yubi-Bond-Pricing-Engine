package com.bondx.persistence;

import com.bondx.engine.batch.BatchBondPricingEngine;
import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchItemStatus;
import com.bondx.engine.batch.BatchProcessingConfig;
import com.bondx.engine.batch.BatchValuationItem;
import com.bondx.engine.batch.BatchValuationResponse;
import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.entity.BatchRunEntity;
import com.bondx.entity.BondEntity;
import com.bondx.entity.MarketDataSnapshotEntity;
import com.bondx.entity.MarketObservationEntity;
import com.bondx.entity.ValuationRecordEntity;
import com.bondx.entity.YieldCurveEntity;
import com.bondx.entity.YieldCurvePointEntity;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.model.bond.PricingResult;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.model.common.InterpolationMethod;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.MarketDataSnapshot;
import com.bondx.model.market.MarketObservation;
import com.bondx.model.market.ValuationRequest;
import com.bondx.model.market.YieldCurve;
import com.bondx.model.market.YieldCurvePoint;
import com.bondx.persistence.mapper.BondPersistenceMapper;
import com.bondx.persistence.mapper.MarketDataPersistenceMapper;
import com.bondx.persistence.mapper.ValuationPersistenceMapper;
import com.bondx.persistence.mapper.YieldCurvePersistenceMapper;
import com.bondx.repository.BatchRunEntityRepository;
import com.bondx.repository.BondEntityRepository;
import com.bondx.repository.MarketDataSnapshotEntityRepository;
import com.bondx.repository.MarketObservationEntityRepository;
import com.bondx.repository.ValuationRecordEntityRepository;
import com.bondx.repository.YieldCurveEntityRepository;
import com.bondx.repository.YieldCurvePointEntityRepository;
import com.bondx.validation.DomainValidationException;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Persistence layer tests exercising JPA entities, schema validation, BigDecimal precision,
 * UUIDs, enums, lazy relationships, nullable foreign keys, pagination, and explicit domain mappers
 * under the H2 test profile (see PostgresPersistenceIT for live PostgreSQL 17 verification).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({
        BondPersistenceMapper.class,
        MarketDataPersistenceMapper.class,
        YieldCurvePersistenceMapper.class,
        ValuationPersistenceMapper.class
})
class PersistenceIntegrationTest {

    private static final Currency USD = Currency.getInstance("USD");
    private static final Currency EUR = Currency.getInstance("EUR");

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private BondEntityRepository bondRepository;

    @Autowired
    private MarketDataSnapshotEntityRepository snapshotRepository;

    @Autowired
    private MarketObservationEntityRepository observationRepository;

    @Autowired
    private YieldCurveEntityRepository yieldCurveRepository;

    @Autowired
    private YieldCurvePointEntityRepository yieldCurvePointRepository;

    @Autowired
    private BatchRunEntityRepository batchRunRepository;

    @Autowired
    private ValuationRecordEntityRepository valuationRecordRepository;

    @Autowired
    private BondPersistenceMapper bondMapper;

    @Autowired
    private MarketDataPersistenceMapper marketDataMapper;

    @Autowired
    private YieldCurvePersistenceMapper yieldCurveMapper;

    @Autowired
    private ValuationPersistenceMapper valuationMapper;

    @Test
    void persistsAndMapsBondsPreservingBigDecimalPrecisionEnumsAndPagination() {
        Bond b1 = new Bond(
                "BOND-JPA-1", "Treasury High Precision", "US Treasury", USD,
                new BigDecimal("1234567890123456.123456789012"),
                LocalDate.of(2025, 1, 15), LocalDate.of(2030, 1, 15)
        );
        BondTerms t1 = new BondTerms(
                new CouponConfiguration(new BigDecimal("0.051234567891"), CouponFrequency.SEMIANNUAL, CouponPaymentRule.REGULAR),
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.SEMIANNUAL,
                CouponFrequency.SEMIANNUAL
        );

        Bond b2 = new Bond(
                "BOND-JPA-2", "Euro Bund", "German Finance Agency", EUR,
                new BigDecimal("1000.00"),
                LocalDate.of(2025, 3, 1), LocalDate.of(2029, 3, 1)
        );
        BondTerms t2 = new BondTerms(
                new CouponConfiguration(new BigDecimal("0.0325"), CouponFrequency.ANNUAL, CouponPaymentRule.END_OF_MONTH),
                DayCountConvention.ACT_ACT_ISDA,
                CompoundingConvention.CONTINUOUS,
                CouponFrequency.ANNUAL
        );

        bondRepository.save(bondMapper.toEntity(b1, t1));
        bondRepository.save(bondMapper.toEntity(b2, t2));
        entityManager.flush();
        entityManager.clear();

        BondEntity loaded = bondRepository.findById("BOND-JPA-1").orElseThrow();
        assertThat(bondMapper.toDomain(loaded)).isEqualTo(b1);
        assertThat(bondMapper.toBondTerms(loaded)).isEqualTo(t1);
        assertThat(loaded.getFaceValue()).isEqualByComparingTo("1234567890123456.123456789012");
        assertThat(loaded.getBondTerms().getCouponConfiguration().getCouponRate())
                .isEqualByComparingTo("0.051234567891");

        Page<BondEntity> usdPage = bondRepository.findByCurrency("USD", PageRequest.of(0, 10));
        assertThat(usdPage.getTotalElements()).isEqualTo(1);
        assertThat(usdPage.getContent().get(0).getBondId()).isEqualTo("BOND-JPA-1");

        Page<BondEntity> issuerPage = bondRepository.findByIssuerContainingIgnoreCase("finance", PageRequest.of(0, 10));
        assertThat(issuerPage.getTotalElements()).isEqualTo(1);
        assertThat(issuerPage.getContent().get(0).getBondId()).isEqualTo("BOND-JPA-2");
    }

    @Test
    void persistsMarketSnapshotsObservationsAndYieldCurvesIncludingNullableSnapshotFkAndNegativeYields() {
        LocalDate obsDate = LocalDate.of(2025, 4, 1);
        MarketObservation obs1 = new MarketObservation(
                new MarketData("OBS-1Y", obsDate, new BigDecimal("-0.0123456789012345"), EUR, "DE-1Y"),
                LocalDate.of(2026, 4, 1), "1Y"
        );
        MarketObservation obs2 = new MarketObservation(
                new MarketData("OBS-5Y", obsDate, new BigDecimal("0.0287500000000001"), EUR, "DE-5Y"),
                LocalDate.of(2030, 4, 1), "5Y"
        );
        SortedSet<LocalDate> dates = new TreeSet<>(List.of(obsDate));
        MarketDataSnapshot snapshot = new MarketDataSnapshot(
                "SNAP-JPA-1", Instant.parse("2025-04-01T10:15:30Z"), "eur-curve.csv",
                dates, List.of(obs1, obs2), 2, "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        );

        MarketDataSnapshotEntity savedSnap = snapshotRepository.save(marketDataMapper.toEntity(snapshot));

        YieldCurve curveWithSnapshot = new YieldCurve(
                "CURVE-WITH-SNAP", obsDate, EUR, CompoundingConvention.ANNUAL, InterpolationMethod.LINEAR,
                List.of(obs2.toYieldCurvePoint(), obs1.toYieldCurvePoint())
        );
        YieldCurve curveWithoutSnapshot = new YieldCurve(
                "CURVE-NO-SNAP", obsDate, USD, CompoundingConvention.CONTINUOUS, InterpolationMethod.CUBIC_SPLINE,
                List.of(new YieldCurvePoint(LocalDate.of(2027, 4, 1), new BigDecimal("0.045")))
        );

        yieldCurveRepository.save(yieldCurveMapper.toEntity(curveWithSnapshot, savedSnap));
        yieldCurveRepository.save(yieldCurveMapper.toEntity(curveWithoutSnapshot, null));
        entityManager.flush();
        entityManager.clear();

        MarketDataSnapshotEntity reloadedSnap = snapshotRepository
                .findByContentHash("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef")
                .orElseThrow();
        Page<MarketObservationEntity> obsPage = observationRepository
                .findBySnapshotSnapshotIdOrderByIdAsc("SNAP-JPA-1", PageRequest.of(0, 1));
        assertThat(obsPage.getTotalElements()).isEqualTo(2);
        assertThat(obsPage.getTotalPages()).isEqualTo(2);

        List<MarketObservationEntity> allObs = observationRepository
                .findBySnapshotSnapshotIdOrderByIdAsc("SNAP-JPA-1", PageRequest.of(0, 10))
                .getContent();
        MarketDataSnapshot roundTrippedSnapshot = marketDataMapper.toDomain(reloadedSnap, allObs);
        assertThat(roundTrippedSnapshot.snapshotId()).isEqualTo(snapshot.snapshotId());
        assertThat(roundTrippedSnapshot.createdAt()).isEqualTo(snapshot.createdAt());
        assertThat(roundTrippedSnapshot.sourceFile()).isEqualTo(snapshot.sourceFile());
        assertThat(roundTrippedSnapshot.observationDates()).isEqualTo(snapshot.observationDates());
        assertThat(roundTrippedSnapshot.observationCount()).isEqualTo(snapshot.observationCount());
        assertThat(roundTrippedSnapshot.contentHash()).isEqualTo(snapshot.contentHash());
        assertThat(roundTrippedSnapshot.observations()).hasSize(2);
        assertThat(roundTrippedSnapshot.observations().get(0).marketData().yield())
                .isEqualByComparingTo("-0.0123456789012345");
        assertThat(roundTrippedSnapshot.observations().get(1).marketData().yield())
                .isEqualByComparingTo("0.0287500000000001");

        // Pagination by currency & date
        assertThat(observationRepository.findByCurrencyAndObservationDate("EUR", obsDate, PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(2);
        assertThat(snapshotRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(1);

        // Yield curve with nullable vs present snapshot link
        YieldCurveEntity loadedNoSnap = yieldCurveRepository.findById("CURVE-NO-SNAP").orElseThrow();
        assertThat(loadedNoSnap.getSnapshot()).isNull();
        List<YieldCurvePointEntity> noSnapPoints =
                yieldCurvePointRepository.findByYieldCurveCurveIdOrderByMaturityDateAsc("CURVE-NO-SNAP");
        YieldCurve roundTrippedCurve = yieldCurveMapper.toDomain(loadedNoSnap, noSnapPoints);
        assertThat(roundTrippedCurve.curveId()).isEqualTo(curveWithoutSnapshot.curveId());
        assertThat(roundTrippedCurve.curveDate()).isEqualTo(curveWithoutSnapshot.curveDate());
        assertThat(roundTrippedCurve.currency()).isEqualTo(curveWithoutSnapshot.currency());
        assertThat(roundTrippedCurve.compoundingConvention()).isEqualTo(curveWithoutSnapshot.compoundingConvention());
        assertThat(roundTrippedCurve.interpolationMethod()).isEqualTo(curveWithoutSnapshot.interpolationMethod());
        assertThat(roundTrippedCurve.points()).hasSize(1);
        assertThat(roundTrippedCurve.points().get(0).maturityDate()).isEqualTo(LocalDate.of(2027, 4, 1));
        assertThat(roundTrippedCurve.points().get(0).yield()).isEqualByComparingTo("0.045");

        assertThat(yieldCurveRepository.findByCurveDateAndCurrency(obsDate, "EUR", PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(1);
    }

    @Test
    void persistsBatchRunsSingleAndBatchValuationRecordsWithNullableFksAndMixedOutcomes() {
        Bond bond = new Bond(
                "VAL-BOND-1", "Benchmark Bond", "BondX Corp", USD,
                new BigDecimal("10000.00"), LocalDate.of(2025, 1, 1), LocalDate.of(2030, 1, 1)
        );
        BondTerms terms = new BondTerms(
                new CouponConfiguration(new BigDecimal("0.08"), CouponFrequency.ANNUAL, CouponPaymentRule.REGULAR),
                DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL, CouponFrequency.ANNUAL
        );
        BondEntity savedBond = bondRepository.save(bondMapper.toEntity(bond, terms));

        // 1. Standalone single valuation linked to catalogBond
        BondPricingEngine pricingEngine = new BondPricingEngine();
        ValuationRequest singleReq = new ValuationRequest(
                "VAL-BOND-1", LocalDate.of(2025, 1, 1), new BigDecimal("0.10"),
                null, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL
        );
        BondValuationResult singleVal = pricingEngine.price(bond, terms, singleReq);
        ValuationRecordEntity singleEntity = valuationMapper.toSingleValuationEntity(singleReq, singleVal, savedBond);
        valuationRecordRepository.save(singleEntity);

        // 2. Batch run containing 1 SUCCESS (without catalogBond FK) and 1 FAILURE (invalid valuation date)
        BatchValuationItem validItem = new BatchValuationItem("CORR-OK", bond, terms, singleReq);
        BatchValuationItem invalidItem = new BatchValuationItem(
                "CORR-BAD",
                bond,
                terms,
                new ValuationRequest("VAL-BOND-1", LocalDate.of(2024, 12, 1), new BigDecimal("0.10"),
                        null, DayCountConvention.THIRTY_360_US, CompoundingConvention.ANNUAL)
        );

        BatchValuationResponse batchResponse;
        try (BatchBondPricingEngine batchEngine = new BatchBondPricingEngine(
                pricingEngine, new BatchProcessingConfig(50, 2, 50))) {
            batchResponse = batchEngine.executeParallel(
                    new com.bondx.engine.batch.BatchValuationRequest(List.of(validItem, invalidItem))
            );
        }

        BatchRunEntity batchRunEntity = valuationMapper.toBatchRunEntity(
                batchResponse,
                List.of(validItem, invalidItem),
                Map.of("CORR-OK", savedBond)
        );
        batchRunRepository.save(batchRunEntity);
        entityManager.flush();
        entityManager.clear();

        // Verify BatchRunEntity UUID & metadata
        UUID batchUuid = UUID.fromString(batchResponse.batchId());
        BatchRunEntity loadedBatch = batchRunRepository.findById(batchUuid).orElseThrow();
        assertThat(loadedBatch.getTotalCount()).isEqualTo(2);
        assertThat(loadedBatch.getSuccessCount()).isEqualTo(1);
        assertThat(loadedBatch.getFailureCount()).isEqualTo(1);
        assertThat(batchRunRepository.findAllByOrderByStartedAtDesc(PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(1);

        // Verify paginated batch items preserve exact itemIndex ordering and nullable catalogBond FK
        Page<ValuationRecordEntity> batchItemsPage = valuationRecordRepository
                .findByBatchRunBatchIdOrderByItemIndexAsc(batchUuid, PageRequest.of(0, 10));
        assertThat(batchItemsPage.getTotalElements()).isEqualTo(2);

        ValuationRecordEntity okItem = batchItemsPage.getContent().get(0);
        assertThat(okItem.getStatus()).isEqualTo(BatchItemStatus.SUCCESS);
        assertThat(okItem.getFailureType()).isEqualTo(BatchFailureType.NONE);
        assertThat(okItem.getDirtyPrice()).isEqualByComparingTo("9241.84");
        assertThat(okItem.getCatalogBond().getBondId()).isEqualTo("VAL-BOND-1");
        PricingResult mappedPricing = valuationMapper.toPricingResult(okItem);
        assertThat(mappedPricing.dirtyPrice()).isEqualByComparingTo("9241.84");
        ValuationRequest roundTrippedReq = valuationMapper.toValuationRequest(okItem);
        assertThat(roundTrippedReq.bondId()).isEqualTo(singleReq.bondId());
        assertThat(roundTrippedReq.valuationDate()).isEqualTo(singleReq.valuationDate());
        assertThat(roundTrippedReq.marketYield()).isEqualByComparingTo(singleReq.marketYield());
        assertThat(roundTrippedReq.marketDataReference()).isEqualTo(singleReq.marketDataReference());
        assertThat(roundTrippedReq.dayCountConvention()).isEqualTo(singleReq.dayCountConvention());
        assertThat(roundTrippedReq.compoundingConvention()).isEqualTo(singleReq.compoundingConvention());

        ValuationRecordEntity badItem = batchItemsPage.getContent().get(1);
        assertThat(badItem.getStatus()).isEqualTo(BatchItemStatus.FAILURE);
        assertThat(badItem.getFailureType()).isEqualTo(BatchFailureType.VALIDATION_ERROR);
        assertThat(badItem.getCatalogBond()).isNull();
        assertThat(badItem.getDirtyPrice()).isNull();
        assertThat(badItem.getErrorMessage()).contains("valuationDate");

        // Failure valuation cannot silently convert into PricingResult
        assertThatThrownBy(() -> valuationMapper.toPricingResult(badItem))
                .isInstanceOf(DomainValidationException.class);

        // Single + batch valuations queryable by bondId (3 total for VAL-BOND-1, 2 linked to catalogBond)
        assertThat(valuationRecordRepository
                .findByBondIdOrderByValuationDateDescCreatedAtDesc("VAL-BOND-1", PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(3);
        assertThat(valuationRecordRepository
                .findByCatalogBondBondIdOrderByValuationDateDescCreatedAtDesc("VAL-BOND-1", PageRequest.of(0, 10))
                .getTotalElements()).isEqualTo(2);
    }

    @Test
    void lazyRelationshipsStayUninitializedByDefaultAndMappersEnforceDomainGuards() {
        Bond bond = new Bond(
                "LAZY-BOND", "Lazy Check Bond", "BondX Corp", USD,
                new BigDecimal("1000.00"), LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 1)
        );
        BondTerms terms = new BondTerms(
                new CouponConfiguration(new BigDecimal("0.04"), CouponFrequency.QUARTERLY, CouponPaymentRule.REGULAR),
                DayCountConvention.ACT_360, CompoundingConvention.QUARTERLY, CouponFrequency.QUARTERLY
        );
        bondRepository.save(bondMapper.toEntity(bond, terms));

        LocalDate d = LocalDate.of(2025, 5, 1);
        MarketObservation obs = new MarketObservation(
                new MarketData("OBS-Q", d, new BigDecimal("0.04"), USD, null), null, null
        );
        MarketDataSnapshot snap = new MarketDataSnapshot(
                "SNAP-LAZY", Instant.parse("2025-05-01T00:00:00Z"), "lazy.csv",
                new TreeSet<>(List.of(d)), List.of(obs), 1,
                "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
        );
        MarketDataSnapshotEntity savedSnap = snapshotRepository.save(marketDataMapper.toEntity(snap));

        YieldCurve curve = new YieldCurve(
                "CURVE-LAZY", d, USD, CompoundingConvention.QUARTERLY, InterpolationMethod.LOG_LINEAR,
                List.of(new YieldCurvePoint(LocalDate.of(2026, 5, 1), new BigDecimal("0.041")))
        );
        yieldCurveRepository.save(yieldCurveMapper.toEntity(curve, savedSnap));
        entityManager.flush();
        entityManager.clear();

        // Reload snapshot and curve separately after clearing L1 cache: lazy child collections & parent proxy stay uninitialized
        MarketDataSnapshotEntity reloadedSnap = snapshotRepository.findById("SNAP-LAZY").orElseThrow();
        assertThat(Hibernate.isInitialized(reloadedSnap.getObservations())).isFalse();
        entityManager.clear();

        YieldCurveEntity reloadedCurve = yieldCurveRepository.findById("CURVE-LAZY").orElseThrow();
        assertThat(Hibernate.isInitialized(reloadedCurve.getPoints())).isFalse();
        assertThat(Hibernate.isInitialized(reloadedCurve.getSnapshot())).isFalse();

        // Mapper guard checks: refuse null inputs cleanly without fabricating defaults
        assertThatThrownBy(() -> bondMapper.toDomain(null)).isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> bondMapper.toBondTerms(null)).isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> marketDataMapper.toDomain(reloadedSnap, List.of()))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> yieldCurveMapper.toDomain(reloadedCurve, List.of()))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> valuationMapper.toPricingResult(null))
                .isInstanceOf(DomainValidationException.class);
    }
}
