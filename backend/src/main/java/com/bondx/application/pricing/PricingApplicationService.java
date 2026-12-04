package com.bondx.application.pricing;

import com.bondx.api.dto.pricing.BondValuationRequest;
import com.bondx.api.dto.pricing.BondValuationResponse;
import com.bondx.application.market.MarketDataApplicationService;
import com.bondx.application.pricing.ValuationDtoSupport.ResolvedValuationInput;
import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.entity.ValuationRecordEntity;
import com.bondx.persistence.mapper.BondPersistenceMapper;
import com.bondx.persistence.mapper.ValuationPersistenceMapper;
import com.bondx.repository.BondEntityRepository;
import com.bondx.repository.ValuationRecordEntityRepository;
import com.bondx.validation.DomainInvariants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Application service orchestrating single-bond valuation via {@link BondPricingEngine}
 * and optional valuation audit persistence.
 */
@Service
public class PricingApplicationService {

    private final BondEntityRepository bondRepository;
    private final ValuationRecordEntityRepository valuationRepository;
    private final MarketDataApplicationService marketDataApplicationService;
    private final BondPersistenceMapper bondMapper;
    private final ValuationPersistenceMapper valuationMapper;
    private final BondPricingEngine pricingEngine;

    public PricingApplicationService(
            BondEntityRepository bondRepository,
            ValuationRecordEntityRepository valuationRepository,
            MarketDataApplicationService marketDataApplicationService,
            BondPersistenceMapper bondMapper,
            ValuationPersistenceMapper valuationMapper,
            BondPricingEngine pricingEngine) {
        this.bondRepository = DomainInvariants.requireNonNull(bondRepository, "bondRepository");
        this.valuationRepository = DomainInvariants.requireNonNull(valuationRepository, "valuationRepository");
        this.marketDataApplicationService = DomainInvariants.requireNonNull(
                marketDataApplicationService, "marketDataApplicationService"
        );
        this.bondMapper = DomainInvariants.requireNonNull(bondMapper, "bondMapper");
        this.valuationMapper = DomainInvariants.requireNonNull(valuationMapper, "valuationMapper");
        this.pricingEngine = DomainInvariants.requireNonNull(pricingEngine, "pricingEngine");
    }

    /**
     * Resolves bond/market inputs, executes {@link BondPricingEngine}, optionally persists the record,
     * and returns the currency-rounded valuation alongside unrounded trace metadata.
     */
    @Transactional
    public BondValuationResponse priceBond(BondValuationRequest request) {
        ResolvedValuationInput input = ValuationDtoSupport.resolveInput(
                request, bondRepository, marketDataApplicationService, bondMapper
        );

        BondValuationResult result = input.optionalMarketData() != null
                ? pricingEngine.price(input.bond(), input.terms(), input.domainRequest(), input.optionalMarketData())
                : pricingEngine.price(input.bond(), input.terms(), input.domainRequest());

        UUID persistedId = null;
        if (request.persistRecord()) {
            ValuationRecordEntity entity = valuationMapper.toSingleValuationEntity(
                    input.domainRequest(), result, input.catalogBond()
            );
            ValuationRecordEntity saved = valuationRepository.save(entity);
            persistedId = saved.getId();
        }

        return ValuationDtoSupport.toResponse(persistedId, result);
    }
}
