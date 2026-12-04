package com.bondx.config;

import com.bondx.engine.batch.BatchBondPricingEngine;
import com.bondx.engine.batch.BatchProcessingConfig;
import com.bondx.engine.elasticity.BondValuationDemandAdapter;
import com.bondx.engine.elasticity.PriceElasticityEngine;
import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.schedule.CashFlowScheduleGenerator;
import com.bondx.engine.schedule.RegularCashFlowScheduleGenerator;
import com.bondx.engine.sensitivity.YieldSensitivityEngine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers BondX's framework-agnostic pure Java financial engines as managed Spring singletons
 * and manages {@link BatchBondPricingEngine} executor shutdown cleanly with the application context.
 */
@Configuration
public class FinancialEngineConfig {

    @Bean
    public CashFlowScheduleGenerator cashFlowScheduleGenerator() {
        return new RegularCashFlowScheduleGenerator();
    }

    @Bean
    public BondPricingEngine bondPricingEngine() {
        return new BondPricingEngine();
    }

    @Bean
    public YieldSensitivityEngine yieldSensitivityEngine(BondPricingEngine bondPricingEngine) {
        return new YieldSensitivityEngine(bondPricingEngine);
    }

    @Bean
    public PriceElasticityEngine priceElasticityEngine() {
        return new PriceElasticityEngine();
    }

    @Bean
    public BondValuationDemandAdapter bondValuationDemandAdapter(PriceElasticityEngine priceElasticityEngine) {
        return new BondValuationDemandAdapter(priceElasticityEngine);
    }

    @Bean(destroyMethod = "close")
    public BatchBondPricingEngine batchBondPricingEngine(
            BondPricingEngine bondPricingEngine,
            @Value("${bondx.batch.max-batch-size:10000}") int maxBatchSize,
            @Value("${bondx.batch.concurrency:0}") int configuredConcurrency,
            @Value("${bondx.batch.queue-capacity:10000}") int queueCapacity) {
        int effectiveConcurrency = configuredConcurrency > 0
                ? configuredConcurrency
                : BatchProcessingConfig.defaultConcurrency();
        BatchProcessingConfig config = new BatchProcessingConfig(
                maxBatchSize, effectiveConcurrency, queueCapacity
        );
        return new BatchBondPricingEngine(bondPricingEngine, config);
    }
}
