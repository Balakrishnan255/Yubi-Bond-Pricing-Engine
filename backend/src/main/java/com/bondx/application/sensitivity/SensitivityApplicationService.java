package com.bondx.application.sensitivity;

import com.bondx.api.dto.sensitivity.YieldSensitivityRequest;
import com.bondx.api.dto.sensitivity.YieldSensitivityResponse;
import com.bondx.application.market.MarketDataApplicationService;
import com.bondx.application.pricing.ValuationDtoSupport;
import com.bondx.application.pricing.ValuationDtoSupport.ResolvedValuationInput;
import com.bondx.engine.sensitivity.YieldSensitivityEngine;
import com.bondx.engine.sensitivity.YieldSensitivityResult;
import com.bondx.persistence.mapper.BondPersistenceMapper;
import com.bondx.repository.BondEntityRepository;
import com.bondx.validation.DomainInvariants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Application service delegating yield sensitivity analytics strictly to {@link YieldSensitivityEngine}.
 */
@Service
public class SensitivityApplicationService {

    private final BondEntityRepository bondRepository;
    private final MarketDataApplicationService marketDataApplicationService;
    private final BondPersistenceMapper bondMapper;
    private final YieldSensitivityEngine sensitivityEngine;

    public SensitivityApplicationService(
            BondEntityRepository bondRepository,
            MarketDataApplicationService marketDataApplicationService,
            BondPersistenceMapper bondMapper,
            YieldSensitivityEngine sensitivityEngine) {
        this.bondRepository = DomainInvariants.requireNonNull(bondRepository, "bondRepository");
        this.marketDataApplicationService = DomainInvariants.requireNonNull(
                marketDataApplicationService, "marketDataApplicationService"
        );
        this.bondMapper = DomainInvariants.requireNonNull(bondMapper, "bondMapper");
        this.sensitivityEngine = DomainInvariants.requireNonNull(sensitivityEngine, "sensitivityEngine");
    }

    /**
     * Computes Macaulay duration, modified duration, DV01, and convexity in a read-only transaction boundary.
     */
    @Transactional(readOnly = true)
    public YieldSensitivityResponse analyzeSensitivity(YieldSensitivityRequest request) {
        DomainInvariants.requireNonNull(request, "yieldSensitivityRequest");
        ResolvedValuationInput input = ValuationDtoSupport.resolveInput(
                request.valuationRequest(), bondRepository, marketDataApplicationService, bondMapper
        );

        YieldSensitivityResult result = input.optionalMarketData() != null
                ? sensitivityEngine.calculate(
                        input.bond(), input.terms(), input.domainRequest(), input.optionalMarketData()
                )
                : sensitivityEngine.calculate(input.bond(), input.terms(), input.domainRequest());

        return new YieldSensitivityResponse(
                result.bondId(),
                result.valuationDate(),
                result.currency().getCurrencyCode(),
                result.valuationYield(),
                result.compoundingConvention(),
                result.discountDayCountConvention(),
                result.macaulayDuration(),
                result.modifiedDuration(),
                result.dv01(),
                result.convexity(),
                result.metadata().unroundedDirtyPrice(),
                result.metadata().futureCashFlowCount(),
                result.metadata().dv01SignConvention()
        );
    }
}
