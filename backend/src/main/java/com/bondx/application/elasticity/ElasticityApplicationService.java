package com.bondx.application.elasticity;

import com.bondx.api.dto.elasticity.DemandCalculationRequest;
import com.bondx.api.dto.elasticity.DemandCalculationResponse;
import com.bondx.application.market.MarketDataApplicationService;
import com.bondx.application.pricing.ValuationDtoSupport;
import com.bondx.application.pricing.ValuationDtoSupport.ResolvedValuationInput;
import com.bondx.engine.elasticity.BondValuationDemandAdapter;
import com.bondx.engine.elasticity.DemandCalculationResult;
import com.bondx.engine.elasticity.DemandReferencePoint;
import com.bondx.engine.elasticity.PriceElasticityCoefficient;
import com.bondx.engine.elasticity.PriceElasticityEngine;
import com.bondx.engine.pricing.BondPricingEngine;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.persistence.mapper.BondPersistenceMapper;
import com.bondx.repository.BondEntityRepository;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service delegating constant-elasticity demand calculations to
 * {@link PriceElasticityEngine} and {@link BondValuationDemandAdapter}.
 */
@Service
public class ElasticityApplicationService {

    private final BondEntityRepository bondRepository;
    private final MarketDataApplicationService marketDataApplicationService;
    private final BondPersistenceMapper bondMapper;
    private final BondPricingEngine pricingEngine;
    private final PriceElasticityEngine elasticityEngine;
    private final BondValuationDemandAdapter valuationDemandAdapter;

    public ElasticityApplicationService(
            BondEntityRepository bondRepository,
            MarketDataApplicationService marketDataApplicationService,
            BondPersistenceMapper bondMapper,
            BondPricingEngine pricingEngine,
            PriceElasticityEngine elasticityEngine,
            BondValuationDemandAdapter valuationDemandAdapter) {
        this.bondRepository = DomainInvariants.requireNonNull(bondRepository, "bondRepository");
        this.marketDataApplicationService = DomainInvariants.requireNonNull(
                marketDataApplicationService, "marketDataApplicationService"
        );
        this.bondMapper = DomainInvariants.requireNonNull(bondMapper, "bondMapper");
        this.pricingEngine = DomainInvariants.requireNonNull(pricingEngine, "pricingEngine");
        this.elasticityEngine = DomainInvariants.requireNonNull(elasticityEngine, "elasticityEngine");
        this.valuationDemandAdapter = DomainInvariants.requireNonNull(
                valuationDemandAdapter, "valuationDemandAdapter"
        );
    }

    /**
     * Evaluates constant-elasticity demand using either an explicit {@code proposedPrice}
     * or a bond valuation dirty price derived via {@link BondPricingEngine}.
     */
    @Transactional(readOnly = true)
    public DemandCalculationResponse calculateDemand(DemandCalculationRequest request) {
        DomainInvariants.requireNonNull(request, "demandCalculationRequest");

        boolean hasProposedPrice = request.proposedPrice() != null;
        boolean hasValuationReq = request.valuationRequest() != null;
        if (hasProposedPrice == hasValuationReq) {
            throw new DomainValidationException(
                    "Exactly one of proposedPrice or valuationRequest must be provided"
            );
        }

        DemandReferencePoint referencePoint = new DemandReferencePoint(
                request.referencePrice(),
                request.referenceDemandQuantity()
        );
        PriceElasticityCoefficient elasticity = new PriceElasticityCoefficient(
                request.elasticityCoefficient()
        );

        DemandCalculationResult result;
        if (hasValuationReq) {
            ResolvedValuationInput input = ValuationDtoSupport.resolveInput(
                    request.valuationRequest(), bondRepository, marketDataApplicationService, bondMapper
            );
            BondValuationResult valuation = input.optionalMarketData() != null
                    ? pricingEngine.price(
                            input.bond(), input.terms(), input.domainRequest(), input.optionalMarketData()
                    )
                    : pricingEngine.price(input.bond(), input.terms(), input.domainRequest());
            result = valuationDemandAdapter.estimateFromDirtyPrice(valuation, referencePoint, elasticity);
        } else {
            com.bondx.engine.elasticity.DemandCalculationRequest domainReq =
                    new com.bondx.engine.elasticity.DemandCalculationRequest(
                            request.proposedPrice(), referencePoint, elasticity
                    );
            result = elasticityEngine.calculate(domainReq);
        }

        return new DemandCalculationResponse(
                result.referencePrice(),
                result.proposedPrice(),
                result.referenceDemandQuantity(),
                result.estimatedDemandQuantity(),
                result.priceChangePercentage(),
                result.demandChangePercentage(),
                result.localLinearDemandChangePercentage(),
                result.elasticityCoefficient().value(),
                result.metadata().elasticityRegime(),
                result.metadata().signConvention()
        );
    }
}
