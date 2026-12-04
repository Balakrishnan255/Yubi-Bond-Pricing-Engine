package com.bondx.application.pricing;

import com.bondx.api.dto.pricing.BondValuationRequest;
import com.bondx.api.dto.pricing.BondValuationResponse;
import com.bondx.api.dto.pricing.PricingTraceEntryResponse;
import com.bondx.api.dto.pricing.PricingTraceResponse;
import com.bondx.application.market.MarketDataApplicationService;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.engine.pricing.PricingTrace;
import com.bondx.engine.pricing.PricingTraceEntry;
import com.bondx.entity.BondEntity;
import com.bondx.exception.BondXException;
import com.bondx.model.bond.Bond;
import com.bondx.model.bond.BondTerms;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.ValuationRequest;
import com.bondx.persistence.mapper.BondPersistenceMapper;
import com.bondx.repository.BondEntityRepository;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.UUID;

/**
 * Shared non-calculating helper resolving persisted valuation inputs and mapping pricing responses
 * consistently across {@code PricingApplicationService}, {@code SensitivityApplicationService},
 * {@code ElasticityApplicationService}, and {@code BatchApplicationService}.
 */
public final class ValuationDtoSupport {

    private ValuationDtoSupport() {
    }

    public record ResolvedValuationInput(
            BondEntity catalogBond,
            Bond bond,
            BondTerms terms,
            ValuationRequest domainRequest,
            MarketData optionalMarketData
    ) {
    }

    public static ResolvedValuationInput resolveInput(
            BondValuationRequest request,
            BondEntityRepository bondRepository,
            MarketDataApplicationService marketDataApplicationService,
            BondPersistenceMapper bondMapper) {
        DomainInvariants.requireNonNull(request, "bondValuationRequest");

        String bondId = DomainInvariants.requireNonBlank(request.bondId(), "bondId");
        BondEntity bondEntity = bondRepository.findById(bondId)
                .orElseThrow(() -> new BondXException(HttpStatus.NOT_FOUND, "Bond not found: " + bondId));

        return resolveWithLoadedBond(request, bondEntity, marketDataApplicationService, bondMapper);
    }

    public static ResolvedValuationInput resolveWithLoadedBond(
            BondValuationRequest request,
            BondEntity bondEntity,
            MarketDataApplicationService marketDataApplicationService,
            BondPersistenceMapper bondMapper) {
        Bond bond = bondMapper.toDomain(bondEntity);
        BondTerms terms = bondMapper.toBondTerms(bondEntity);

        MarketData resolvedMarketData = null;
        if (request.marketYield() == null && request.marketDataReference() != null) {
            if (request.snapshotId() == null || request.snapshotId().isBlank()) {
                throw new DomainValidationException(
                        "snapshotId must be provided when marketDataReference is used without marketYield"
                );
            }
            resolvedMarketData = marketDataApplicationService.resolveMarketData(
                    request.snapshotId(), request.marketDataReference()
            );
        }

        ValuationRequest domainRequest = new ValuationRequest(
                bond.bondId(),
                request.valuationDate(),
                request.marketYield(),
                request.marketDataReference(),
                request.dayCountConvention(),
                request.compoundingConvention()
        );

        return new ResolvedValuationInput(bondEntity, bond, terms, domainRequest, resolvedMarketData);
    }

    public static BondValuationResponse toResponse(UUID valuationRecordId, BondValuationResult result) {
        PricingTrace trace = result.trace();
        List<PricingTraceEntryResponse> traceEntries = trace.entries().stream()
                .map(ValuationDtoSupport::toTraceEntryResponse)
                .toList();

        PricingTraceResponse traceResponse = new PricingTraceResponse(
                trace.bondId(),
                trace.valuationDate(),
                trace.marketYield(),
                trace.currency().getCurrencyCode(),
                trace.discountDayCountConvention(),
                trace.compoundingConvention(),
                traceEntries,
                trace.unroundedDirtyPrice(),
                trace.unroundedAccruedInterest(),
                trace.unroundedCleanPrice()
        );

        return new BondValuationResponse(
                valuationRecordId,
                result.bondId(),
                result.valuationDate(),
                result.currency().getCurrencyCode(),
                result.cleanPrice(),
                result.dirtyPrice(),
                result.accruedInterest(),
                result.marketYield(),
                result.futureCashFlowCount(),
                traceResponse
        );
    }

    private static PricingTraceEntryResponse toTraceEntryResponse(PricingTraceEntry entry) {
        return new PricingTraceEntryResponse(
                entry.accrualStartDate(),
                entry.accrualEndDate(),
                entry.paymentDate(),
                entry.couponAmount(),
                entry.principalAmount(),
                entry.totalCashFlow(),
                entry.yearFraction(),
                entry.discountFactor(),
                entry.presentValue()
        );
    }
}
