package com.bondx.application;

import com.bondx.api.dto.batch.BatchValuationItemRequest;
import com.bondx.api.dto.batch.BatchValuationRequest;
import com.bondx.api.dto.batch.BatchValuationResponse;
import com.bondx.api.dto.bond.BondResponse;
import com.bondx.api.dto.bond.BondSummaryResponse;
import com.bondx.api.dto.bond.BondTermsRequest;
import com.bondx.api.dto.bond.CreateBondRequest;
import com.bondx.api.dto.bond.UpdateBondRequest;
import com.bondx.api.dto.common.PagedResponse;
import com.bondx.api.dto.elasticity.DemandCalculationRequest;
import com.bondx.api.dto.elasticity.DemandCalculationResponse;
import com.bondx.api.dto.market.MarketDataImportRequest;
import com.bondx.api.dto.market.MarketDataSnapshotResponse;
import com.bondx.api.dto.pricing.BondValuationRequest;
import com.bondx.api.dto.pricing.BondValuationResponse;
import com.bondx.api.dto.sensitivity.YieldSensitivityRequest;
import com.bondx.api.dto.sensitivity.YieldSensitivityResponse;
import com.bondx.application.batch.BatchApplicationService;
import com.bondx.application.batch.BatchPersistenceSupport;
import com.bondx.application.bond.BondApplicationService;
import com.bondx.application.elasticity.ElasticityApplicationService;
import com.bondx.application.market.MarketDataApplicationService;
import com.bondx.application.pricing.PricingApplicationService;
import com.bondx.application.sensitivity.SensitivityApplicationService;
import com.bondx.engine.batch.BatchBondPricingEngine;
import com.bondx.engine.batch.BatchExecutionMode;
import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchItemStatus;
import com.bondx.engine.batch.BatchProcessingConfig;
import com.bondx.engine.batch.BatchProcessingMetadata;
import com.bondx.engine.batch.BatchValuationItemResult;
import com.bondx.engine.elasticity.BondValuationDemandAdapter;
import com.bondx.engine.elasticity.DemandCalculationMetadata;
import com.bondx.engine.elasticity.DemandCalculationResult;
import com.bondx.engine.elasticity.ElasticityPrecision;
import com.bondx.engine.elasticity.ElasticityRegime;
import com.bondx.engine.elasticity.PriceElasticityCoefficient;
import com.bondx.engine.elasticity.PriceElasticityEngine;
import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.engine.pricing.PricingTrace;
import com.bondx.engine.sensitivity.SensitivityPrecision;
import com.bondx.engine.sensitivity.YieldSensitivityEngine;
import com.bondx.engine.sensitivity.YieldSensitivityMetadata;
import com.bondx.engine.sensitivity.YieldSensitivityResult;
import com.bondx.entity.BatchRunEntity;
import com.bondx.entity.BondEntity;
import com.bondx.entity.MarketDataSnapshotEntity;
import com.bondx.entity.MarketObservationEntity;
import com.bondx.entity.ValuationRecordEntity;
import com.bondx.exception.BondXException;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.bond.CouponConfiguration;
import com.bondx.model.bond.PricingResult;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.MarketDataSnapshot;
import com.bondx.model.market.MarketObservation;
import com.bondx.model.market.ValuationRequest;
import com.bondx.persistence.mapper.BondPersistenceMapper;
import com.bondx.persistence.mapper.MarketDataPersistenceMapper;
import com.bondx.persistence.mapper.ValuationPersistenceMapper;
import com.bondx.repository.BondEntityRepository;
import com.bondx.repository.MarketDataSnapshotEntityRepository;
import com.bondx.repository.MarketObservationEntityRepository;
import com.bondx.repository.ValuationRecordEntityRepository;
import com.bondx.service.MarketDataService;
import com.bondx.validation.DomainValidationException;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Isolated Mockito unit tests verifying orchestration, validation, error semantics,
 * and strict delegation from application services to domain engines and repositories.
 */
class ApplicationServicesUnitTest {

    private static final Currency USD = Currency.getInstance("USD");
    private final BondPersistenceMapper bondMapper = new BondPersistenceMapper();
    private final MarketDataPersistenceMapper marketMapper = new MarketDataPersistenceMapper();
    private final ValuationPersistenceMapper valuationMapper = new ValuationPersistenceMapper();

    @Test
    void bondServiceCreatesRetrievesUpdatesListsAndRejectsDuplicateOrMissingBonds() {
        BondEntityRepository bondRepo = mock(BondEntityRepository.class);
        BondApplicationService service = new BondApplicationService(bondRepo, bondMapper);

        CreateBondRequest createReq = new CreateBondRequest(
                "BOND-U-1", "Unit Bond", "BondX QA", "USD",
                new BigDecimal("1000.00"), LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1),
                new BondTermsRequest(
                        new BigDecimal("0.05"), CouponFrequency.SEMIANNUAL, CouponPaymentRule.REGULAR,
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL, CouponFrequency.SEMIANNUAL
                )
        );

        BondEntity savedEntity = bondMapper.toEntity(sampleBond(), sampleTerms());
        when(bondRepo.existsById("BOND-U-1")).thenReturn(false).thenReturn(true);
        when(bondRepo.save(any(BondEntity.class))).thenReturn(savedEntity);

        BondResponse created = service.createBond(createReq);
        assertThat(created.bondId()).isEqualTo("BOND-U-1");
        assertThat(created.terms().couponRate()).isEqualByComparingTo("0.05");

        // Duplicate bond rejection -> 409 CONFLICT
        assertThatThrownBy(() -> service.createBond(createReq))
                .isInstanceOf(BondXException.class)
                .extracting("status").isEqualTo(HttpStatus.CONFLICT);

        // Retrieval + missing -> 404 NOT_FOUND
        when(bondRepo.findById("BOND-U-1")).thenReturn(Optional.of(savedEntity));
        when(bondRepo.findById("MISSING")).thenReturn(Optional.empty());
        assertThat(service.getBond("BOND-U-1").issuer()).isEqualTo("BondX QA");
        assertThatThrownBy(() -> service.getBond("MISSING"))
                .isInstanceOf(BondXException.class)
                .extracting("status").isEqualTo(HttpStatus.NOT_FOUND);

        // Update & list
        UpdateBondRequest updateReq = new UpdateBondRequest(
                "Updated Bond Name", "BondX QA", "USD",
                new BigDecimal("2000.00"), LocalDate.of(2025, 1, 1), LocalDate.of(2029, 1, 1),
                createReq.terms()
        );
        BondResponse updated = service.updateBond("BOND-U-1", updateReq);
        assertThat(updated.name()).isEqualTo("Updated Bond Name");
        assertThat(updated.faceValue()).isEqualByComparingTo("2000.00");

        when(bondRepo.findByCurrency("USD", PageRequest.of(0, 10)))
                .thenReturn(new PageImpl<>(List.of(savedEntity)));
        PagedResponse<BondSummaryResponse> page = service.listBonds("USD", null, PageRequest.of(0, 10));
        assertThat(page.totalElements()).isEqualTo(1);
    }

    @Test
    void pricingServiceDelegatesToEnginePersistsWhenRequestedAndSkipsOnInvalidRequest() {
        BondEntityRepository bondRepo = mock(BondEntityRepository.class);
        ValuationRecordEntityRepository valRepo = mock(ValuationRecordEntityRepository.class);
        MarketDataApplicationService marketService = mock(MarketDataApplicationService.class);
        BondPricingEngine mockEngine = mock(BondPricingEngine.class);

        PricingApplicationService service = new PricingApplicationService(
                bondRepo, valRepo, marketService, bondMapper, valuationMapper, mockEngine
        );

        BondEntity bondEntity = bondMapper.toEntity(sampleBond(), sampleTerms());
        when(bondRepo.findById("BOND-U-1")).thenReturn(Optional.of(bondEntity));

        BondValuationResult mockResult = sampleValuationResult("975.00", "0.00", "975.00");
        when(mockEngine.price(any(Bond.class), any(BondTerms.class), any(ValuationRequest.class)))
                .thenReturn(mockResult);
        when(valRepo.save(any(ValuationRecordEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        BondValuationRequest reqPersist = new BondValuationRequest(
                "BOND-U-1", LocalDate.of(2025, 1, 1), new BigDecimal("0.06"),
                null, null, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL, true
        );
        BondValuationResponse resp = service.priceBond(reqPersist);

        assertThat(resp.valuationRecordId()).isNotNull();
        assertThat(resp.dirtyPrice()).isEqualByComparingTo("975.00");
        verify(mockEngine).price(any(Bond.class), any(BondTerms.class), any(ValuationRequest.class));
        verify(valRepo).save(any(ValuationRecordEntity.class));

        // Invalid valuation (no marketYield and no marketDataReference) rejects before saving
        BondValuationRequest invalidReq = new BondValuationRequest(
                "BOND-U-1", LocalDate.of(2025, 1, 1), null,
                null, null, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL, true
        );
        assertThatThrownBy(() -> service.priceBond(invalidReq))
                .isInstanceOf(DomainValidationException.class);
    }

    @Test
    void sensitivityAndElasticityServicesDelegateStrictlyToRespectiveEngines() {
        BondEntityRepository bondRepo = mock(BondEntityRepository.class);
        MarketDataApplicationService marketService = mock(MarketDataApplicationService.class);
        YieldSensitivityEngine mockSensEngine = mock(YieldSensitivityEngine.class);

        BondEntity bondEntity = bondMapper.toEntity(sampleBond(), sampleTerms());
        when(bondRepo.findById("BOND-U-1")).thenReturn(Optional.of(bondEntity));

        SensitivityApplicationService sensService = new SensitivityApplicationService(
                bondRepo, marketService, bondMapper, mockSensEngine
        );
        YieldSensitivityMetadata sensMeta = new YieldSensitivityMetadata(
                40, 8, 2, RoundingMode.HALF_EVEN, 6,
                SensitivityPrecision.DV01_SIGN_CONVENTION,
                new BigDecimal("1000"), new BigDecimal("2.8"), new BigDecimal("2.7"),
                new BigDecimal("0.27"), new BigDecimal("9.1")
        );
        when(mockSensEngine.calculate(any(Bond.class), any(BondTerms.class), any(ValuationRequest.class)))
                .thenReturn(new YieldSensitivityResult(
                        "BOND-U-1", LocalDate.of(2025, 1, 1), USD, new BigDecimal("0.05"),
                        CompoundingConvention.SEMIANNUAL, DayCountConvention.THIRTY_360_US,
                        new BigDecimal("2.80000000"), new BigDecimal("2.70000000"),
                        new BigDecimal("0.27"), new BigDecimal("9.10000000"), sensMeta
                ));

        BondValuationRequest valReq = new BondValuationRequest(
                "BOND-U-1", LocalDate.of(2025, 1, 1), new BigDecimal("0.05"),
                null, null, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL, false
        );
        YieldSensitivityResponse sensResp = sensService.analyzeSensitivity(new YieldSensitivityRequest(valReq));
        assertThat(sensResp.macaulayDuration()).isEqualByComparingTo("2.80000000");
        assertThat(sensResp.dv01()).isEqualByComparingTo("0.27");
        verify(mockSensEngine).calculate(any(Bond.class), any(BondTerms.class), any(ValuationRequest.class));

        // Elasticity delegation (direct proposedPrice AND valuationRequest adapter)
        BondPricingEngine mockPricingEngine = mock(BondPricingEngine.class);
        PriceElasticityEngine mockElasticityEngine = mock(PriceElasticityEngine.class);
        BondValuationDemandAdapter mockAdapter = mock(BondValuationDemandAdapter.class);
        ElasticityApplicationService elastService = new ElasticityApplicationService(
                bondRepo, marketService, bondMapper, mockPricingEngine, mockElasticityEngine, mockAdapter
        );

        DemandCalculationResult directResult = new DemandCalculationResult(
                new BigDecimal("100"), new BigDecimal("125"), new BigDecimal("1000"),
                new BigDecimal("640.000000"), new BigDecimal("25.00000000"),
                new BigDecimal("-36.00000000"), new BigDecimal("-50.00000000"),
                PriceElasticityCoefficient.of("-2"),
                new DemandCalculationMetadata(
                        40, 6, 8, RoundingMode.HALF_EVEN, ElasticityPrecision.SIGN_CONVENTION,
                        ElasticityRegime.ELASTIC, new BigDecimal("1.25"), new BigDecimal("640"),
                        new BigDecimal("25"), new BigDecimal("-36"), new BigDecimal("-50")
                )
        );
        when(mockElasticityEngine.calculate(any())).thenReturn(directResult);

        DemandCalculationResponse directResp = elastService.calculateDemand(new DemandCalculationRequest(
                new BigDecimal("125"), null, new BigDecimal("100"), new BigDecimal("1000"), new BigDecimal("-2")
        ));
        assertThat(directResp.estimatedDemandQuantity()).isEqualByComparingTo("640.000000");
        verify(mockElasticityEngine).calculate(any());

        // Adapter delegation
        BondValuationResult priced = sampleValuationResult("975.00", "0.00", "975.00");
        when(mockPricingEngine.price(any(), any(), any())).thenReturn(priced);
        when(mockAdapter.estimateFromDirtyPrice(any(), any(), any())).thenReturn(directResult);
        elastService.calculateDemand(new DemandCalculationRequest(
                null, valReq, new BigDecimal("100"), new BigDecimal("1000"), new BigDecimal("-2")
        ));
        verify(mockAdapter).estimateFromDirtyPrice(any(), any(), any());

        // Ambiguous request (neither proposedPrice nor valuationRequest) -> DomainValidationException
        assertThatThrownBy(() -> elastService.calculateDemand(new DemandCalculationRequest(
                null, null, new BigDecimal("100"), new BigDecimal("1000"), new BigDecimal("-2")
        ))).isInstanceOf(DomainValidationException.class);
    }

    @Test
    void batchServicePreservesOrderingAndIsolatesPreResolutionAndEngineFailures() {
        BatchPersistenceSupport persistenceSupport = mock(BatchPersistenceSupport.class);
        MarketDataApplicationService marketService = mock(MarketDataApplicationService.class);
        BatchBondPricingEngine mockBatchEngine = mock(BatchBondPricingEngine.class);

        when(mockBatchEngine.config()).thenReturn(new BatchProcessingConfig(100, 2, 100));
        BatchApplicationService batchService = new BatchApplicationService(
                persistenceSupport, marketService, bondMapper, valuationMapper, mockBatchEngine
        );

        BondEntity bondEntity = bondMapper.toEntity(sampleBond(), sampleTerms());
        when(persistenceSupport.loadCatalogBondsById(any())).thenReturn(Map.of("BOND-U-1", bondEntity));

        UUID batchUuid = UUID.randomUUID();
        Instant now = Instant.now();
        com.bondx.engine.batch.BatchValuationResponse mockEngineResp =
                new com.bondx.engine.batch.BatchValuationResponse(
                        batchUuid.toString(),
                        2, 1, 1,
                        List.of(
                                BatchValuationItemResult.success("C-OK", sampleValuationResult("990.00", "0.00", "990.00")),
                                BatchValuationItemResult.failure("C-FAIL", BatchFailureType.VALIDATION_ERROR, "bad yield")
                        ),
                        new BatchProcessingMetadata(BatchExecutionMode.PARALLEL, 2, 100, 100, now, now),
                        Duration.ofMillis(5)
                );
        when(mockBatchEngine.execute(any(), any())).thenReturn(mockEngineResp);
        when(persistenceSupport.persistBatchRun(any(BatchRunEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        BondValuationRequest validVal = new BondValuationRequest(
                "BOND-U-1", LocalDate.of(2025, 1, 1), new BigDecimal("0.05"),
                null, null, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL, false
        );
        BondValuationRequest missingBondVal = new BondValuationRequest(
                "MISSING-BOND", LocalDate.of(2025, 1, 1), new BigDecimal("0.05"),
                null, null, DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL, false
        );

        // Order: C-OK, C-MISSING (pre-resolution failure), C-FAIL (engine failure)
        BatchValuationResponse response = batchService.executeBatch(new BatchValuationRequest(
                BatchExecutionMode.PARALLEL,
                true,
                List.of(
                        new BatchValuationItemRequest("C-OK", validVal),
                        new BatchValuationItemRequest("C-MISSING", missingBondVal),
                        new BatchValuationItemRequest("C-FAIL", validVal)
                )
        ));

        assertThat(response.totalCount()).isEqualTo(3);
        assertThat(response.successCount()).isEqualTo(1);
        assertThat(response.failureCount()).isEqualTo(2);
        assertThat(response.persisted()).isTrue();
        assertThat(response.results().get(0).correlationId()).isEqualTo("C-OK");
        assertThat(response.results().get(0).status()).isEqualTo(BatchItemStatus.SUCCESS);
        assertThat(response.results().get(1).correlationId()).isEqualTo("C-MISSING");
        assertThat(response.results().get(1).failureType()).isEqualTo(BatchFailureType.VALIDATION_ERROR);
        assertThat(response.results().get(2).correlationId()).isEqualTo("C-FAIL");
        assertThat(response.results().get(2).failureType()).isEqualTo(BatchFailureType.VALIDATION_ERROR);

        verify(persistenceSupport).persistBatchRun(any(BatchRunEntity.class));
    }

    @Test
    void marketDataApplicationServiceReusesMarketDataServiceAndPreventsDuplicateContentHash() {
        MarketDataService mockCoreMarketService = mock(MarketDataService.class);
        MarketDataSnapshotEntityRepository snapRepo = mock(MarketDataSnapshotEntityRepository.class);
        MarketObservationEntityRepository obsRepo = mock(MarketObservationEntityRepository.class);

        MarketDataApplicationService service = new MarketDataApplicationService(
                mockCoreMarketService, snapRepo, obsRepo, marketMapper
        );

        LocalDate d = LocalDate.of(2025, 3, 1);
        MarketObservation obs = new MarketObservation(
                new MarketData("OBS-1", d, new BigDecimal("0.04"), USD, "BOND-U-1"),
                LocalDate.of(2026, 3, 1), "1Y"
        );
        MarketDataSnapshot snap = new MarketDataSnapshot(
                "SNAP-U-1", Instant.now(), "sample.csv", new TreeSet<>(List.of(d)),
                List.of(obs), 1, "abc123def456"
        );
        when(mockCoreMarketService.importCsv(any(String.class), any())).thenReturn(snap);
        when(snapRepo.findByContentHash("abc123def456"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(marketMapper.toEntity(snap)));
        when(snapRepo.save(any(MarketDataSnapshotEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        MarketDataImportRequest importReq = new MarketDataImportRequest("sample.csv", "header\nrow");
        MarketDataSnapshotResponse imported = service.importMarketData(importReq);
        assertThat(imported.snapshotId()).isEqualTo("SNAP-U-1");
        assertThat(imported.observations()).hasSize(1);

        // Re-importing same contentHash throws 409 CONFLICT
        assertThatThrownBy(() -> service.importMarketData(importReq))
                .isInstanceOf(BondXException.class)
                .extracting("status").isEqualTo(HttpStatus.CONFLICT);
        verify(snapRepo).save(any(MarketDataSnapshotEntity.class));

        // Retrieval & resolveMarketData
        MarketDataSnapshotEntity snapEntity = marketMapper.toEntity(snap);
        MarketObservationEntity obsEntity = marketMapper.toEntity(obs);
        when(snapRepo.findById("SNAP-U-1")).thenReturn(Optional.of(snapEntity));
        when(snapRepo.existsById("SNAP-U-1")).thenReturn(true);
        when(obsRepo.findBySnapshotSnapshotIdOrderByIdAsc("SNAP-U-1", Pageable.unpaged()))
                .thenReturn(new PageImpl<>(List.of(obsEntity)));

        assertThat(service.getSnapshot("SNAP-U-1").observationCount()).isEqualTo(1);
        assertThat(service.resolveMarketData("SNAP-U-1", "OBS-1").yield()).isEqualByComparingTo("0.04");
        assertThatThrownBy(() -> service.resolveMarketData("SNAP-U-1", "OBS-NONE"))
                .isInstanceOf(BondXException.class)
                .extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
        verify(snapRepo, never()).deleteAll();
    }

    private Bond sampleBond() {
        return new Bond(
                "BOND-U-1", "Unit Bond", "BondX QA", USD,
                new BigDecimal("1000.00"), LocalDate.of(2025, 1, 1), LocalDate.of(2028, 1, 1)
        );
    }

    private BondTerms sampleTerms() {
        return new BondTerms(
                new CouponConfiguration(new BigDecimal("0.05"), CouponFrequency.SEMIANNUAL, CouponPaymentRule.REGULAR),
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.SEMIANNUAL,
                CouponFrequency.SEMIANNUAL
        );
    }

    private BondValuationResult sampleValuationResult(String clean, String accrued, String dirty) {
        LocalDate valDate = LocalDate.of(2025, 1, 1);
        return new BondValuationResult(
                new PricingResult(
                        "BOND-U-1", valDate, new BigDecimal(clean), new BigDecimal(dirty), new BigDecimal(accrued), USD
                ),
                new BigDecimal("0.06"),
                0,
                new PricingTrace(
                        "BOND-U-1", valDate, new BigDecimal("0.06"), USD,
                        DayCountConvention.THIRTY_360_US, CompoundingConvention.SEMIANNUAL,
                        List.of(), new BigDecimal(dirty), new BigDecimal(accrued), new BigDecimal(clean)
                )
        );
    }
}
