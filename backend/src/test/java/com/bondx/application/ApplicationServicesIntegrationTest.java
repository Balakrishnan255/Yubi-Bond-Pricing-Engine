package com.bondx.application;

import com.bondx.api.dto.batch.BatchValuationItemRequest;
import com.bondx.api.dto.batch.BatchValuationRequest;
import com.bondx.api.dto.batch.BatchValuationResponse;
import com.bondx.api.dto.bond.BondResponse;
import com.bondx.api.dto.bond.BondTermsRequest;
import com.bondx.api.dto.bond.CreateBondRequest;
import com.bondx.api.dto.elasticity.DemandCalculationRequest;
import com.bondx.api.dto.elasticity.DemandCalculationResponse;
import com.bondx.api.dto.market.MarketDataImportRequest;
import com.bondx.api.dto.market.MarketDataSnapshotResponse;
import com.bondx.api.dto.pricing.BondValuationRequest;
import com.bondx.api.dto.pricing.BondValuationResponse;
import com.bondx.api.dto.sensitivity.YieldSensitivityRequest;
import com.bondx.api.dto.sensitivity.YieldSensitivityResponse;
import com.bondx.application.batch.BatchApplicationService;
import com.bondx.application.bond.BondApplicationService;
import com.bondx.application.elasticity.ElasticityApplicationService;
import com.bondx.application.market.MarketDataApplicationService;
import com.bondx.application.pricing.PricingApplicationService;
import com.bondx.application.sensitivity.SensitivityApplicationService;
import com.bondx.engine.batch.BatchExecutionMode;
import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchItemStatus;
import com.bondx.entity.ValuationRecordEntity;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.repository.BatchRunEntityRepository;
import com.bondx.repository.ValuationRecordEntityRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end Spring Boot integration tests for Phase 11 Step 4.1 application services
 * using the H2 test profile, real financial engines, real mappers, and real JPA repositories.
 */
@SpringBootTest
@ActiveProfiles("test")
class ApplicationServicesIntegrationTest {

    @Autowired
    private BondApplicationService bondService;

    @Autowired
    private MarketDataApplicationService marketDataService;

    @Autowired
    private PricingApplicationService pricingService;

    @Autowired
    private SensitivityApplicationService sensitivityService;

    @Autowired
    private ElasticityApplicationService elasticityService;

    @Autowired
    private BatchApplicationService batchService;

    @Autowired
    private ValuationRecordEntityRepository valuationRecordRepository;

    @Autowired
    private BatchRunEntityRepository batchRunRepository;

    @Test
    void fullEndToEndWorkflowAcrossBondMarketPricingSensitivityElasticityAndBatchServices() {
        // 1. Create catalog bond (5Y 8% annual $10,000 benchmark)
        CreateBondRequest createBond = new CreateBondRequest(
                "IT-BENCH-5Y",
                "Integration 5Y Benchmark",
                "BondX Treasury",
                "USD",
                new BigDecimal("10000.00"),
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2030, 1, 1),
                new BondTermsRequest(
                        new BigDecimal("0.08"),
                        CouponFrequency.ANNUAL,
                        CouponPaymentRule.REGULAR,
                        DayCountConvention.THIRTY_360_US,
                        CompoundingConvention.ANNUAL,
                        CouponFrequency.ANNUAL
                )
        );
        BondResponse createdBond = bondService.createBond(createBond);
        assertThat(createdBond.bondId()).isEqualTo("IT-BENCH-5Y");

        // 2. Import market data CSV into PostgreSQL/H2
        String csv = """
                observation_id,observation_date,instrument_id,currency,maturity_date,tenor,yield
                OBS-10PCT,2025-01-01,IT-BENCH-5Y,USD,2030-01-01,5Y,0.10
                """;
        MarketDataSnapshotResponse snapshot = marketDataService.importMarketData(
                new MarketDataImportRequest("bench.csv", csv)
        );
        assertThat(snapshot.observationCount()).isEqualTo(1);
        assertThat(marketDataService.getSnapshot(snapshot.snapshotId()).observations()).hasSize(1);

        // 3. Single pricing using MarketData quote resolved from snapshot + persist record
        BondValuationRequest marketPricingReq = new BondValuationRequest(
                "IT-BENCH-5Y",
                LocalDate.of(2025, 1, 1),
                null,
                snapshot.snapshotId(),
                "OBS-10PCT",
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL,
                true
        );
        BondValuationResponse priced = pricingService.priceBond(marketPricingReq);
        assertThat(priced.valuationRecordId()).isNotNull();
        assertThat(priced.dirtyPrice()).isEqualByComparingTo("9241.84");
        assertThat(priced.accruedInterest()).isEqualByComparingTo("0.00");
        assertThat(priced.cleanPrice()).isEqualByComparingTo("9241.84");
        assertThat(priced.trace().entries()).hasSize(5);

        ValuationRecordEntity persistedSingle = valuationRecordRepository.findById(priced.valuationRecordId()).orElseThrow();
        assertThat(persistedSingle.getCatalogBond()).isNotNull();
        assertThat(persistedSingle.getDirtyPrice()).isEqualByComparingTo("9241.84");

        // 4. Sensitivity analytics via SensitivityApplicationService
        YieldSensitivityResponse sens = sensitivityService.analyzeSensitivity(
                new YieldSensitivityRequest(marketPricingReq)
        );
        assertThat(sens.macaulayDuration()).isGreaterThan(new BigDecimal("4.0"));
        assertThat(sens.modifiedDuration()).isLessThan(sens.macaulayDuration());
        assertThat(sens.dv01()).isGreaterThan(BigDecimal.ZERO);
        assertThat(sens.convexity()).isGreaterThan(BigDecimal.ZERO);

        // 5. Elasticity via BondValuationDemandAdapter
        DemandCalculationResponse demand = elasticityService.calculateDemand(
                new DemandCalculationRequest(
                        null,
                        marketPricingReq,
                        new BigDecimal("10000.00"),
                        new BigDecimal("500"),
                        new BigDecimal("-1.5")
                )
        );
        assertThat(demand.proposedPrice()).isEqualByComparingTo("9241.84");
        assertThat(demand.estimatedDemandQuantity()).isGreaterThan(new BigDecimal("500"));

        // 6. Batch execution mixing SUCCESS, engine VALIDATION_ERROR, and missing bond
        BondValuationRequest invalidDateReq = new BondValuationRequest(
                "IT-BENCH-5Y",
                LocalDate.of(2024, 6, 1),
                new BigDecimal("0.10"),
                null, null,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL,
                false
        );
        BondValuationRequest missingBondReq = new BondValuationRequest(
                "DOES-NOT-EXIST",
                LocalDate.of(2025, 1, 1),
                new BigDecimal("0.10"),
                null, null,
                DayCountConvention.THIRTY_360_US,
                CompoundingConvention.ANNUAL,
                false
        );

        BatchValuationResponse batchResp = batchService.executeBatch(new BatchValuationRequest(
                BatchExecutionMode.PARALLEL,
                true,
                List.of(
                        new BatchValuationItemRequest("CORR-1", marketPricingReq),
                        new BatchValuationItemRequest("CORR-2", invalidDateReq),
                        new BatchValuationItemRequest("CORR-3", missingBondReq)
                )
        ));

        assertThat(batchResp.totalCount()).isEqualTo(3);
        assertThat(batchResp.successCount()).isEqualTo(1);
        assertThat(batchResp.failureCount()).isEqualTo(2);
        assertThat(batchResp.persisted()).isTrue();
        assertThat(batchResp.results().get(0).correlationId()).isEqualTo("CORR-1");
        assertThat(batchResp.results().get(0).status()).isEqualTo(BatchItemStatus.SUCCESS);
        assertThat(batchResp.results().get(0).valuation().dirtyPrice()).isEqualByComparingTo("9241.84");
        assertThat(batchResp.results().get(1).correlationId()).isEqualTo("CORR-2");
        assertThat(batchResp.results().get(1).failureType()).isEqualTo(BatchFailureType.VALIDATION_ERROR);
        assertThat(batchResp.results().get(2).correlationId()).isEqualTo("CORR-3");
        assertThat(batchResp.results().get(2).failureType()).isEqualTo(BatchFailureType.VALIDATION_ERROR);

        UUID batchUuid = UUID.fromString(batchResp.batchId());
        assertThat(batchRunRepository.findById(batchUuid)).isPresent();
        assertThat(valuationRecordRepository.findByBatchRunBatchIdOrderByItemIndexAsc(
                batchUuid, PageRequest.of(0, 10)
        ).getTotalElements()).isEqualTo(3);
    }
}
