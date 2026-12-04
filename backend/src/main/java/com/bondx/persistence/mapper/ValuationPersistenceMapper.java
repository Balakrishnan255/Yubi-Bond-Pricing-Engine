package com.bondx.persistence.mapper;

import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchItemStatus;
import com.bondx.engine.batch.BatchProcessingMetadata;
import com.bondx.engine.batch.BatchValuationItem;
import com.bondx.engine.batch.BatchValuationItemResult;
import com.bondx.engine.batch.BatchValuationResponse;
import com.bondx.engine.pricing.BondValuationResult;
import com.bondx.entity.BatchRunEntity;
import com.bondx.entity.BondEntity;
import com.bondx.entity.ValuationRecordEntity;
import com.bondx.model.bond.PricingResult;
import com.bondx.model.market.ValuationRequest;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Explicit mapper for persisting single valuations, batch run headers, and per-item valuation outcomes
 * without re-running or duplicating financial calculations.
 */
@Component
public class ValuationPersistenceMapper {

    public ValuationRecordEntity toSingleValuationEntity(
            ValuationRequest request,
            BondValuationResult valuationResult,
            BondEntity optionalCatalogBond) {
        DomainInvariants.requireNonNull(request, "request");
        DomainInvariants.requireNonNull(valuationResult, "valuationResult");

        PricingResult pricingResult = valuationResult.pricingResult();
        return new ValuationRecordEntity(
                UUID.randomUUID(),
                optionalCatalogBond,
                valuationResult.bondId(),
                null,
                null,
                valuationResult.valuationDate(),
                valuationResult.marketYield(),
                request.marketDataReference(),
                request.dayCountConvention(),
                request.compoundingConvention(),
                BatchItemStatus.SUCCESS,
                BatchFailureType.NONE,
                pricingResult.currency().getCurrencyCode(),
                pricingResult.cleanPrice(),
                pricingResult.dirtyPrice(),
                pricingResult.accruedInterest(),
                valuationResult.futureCashFlowCount(),
                null,
                Instant.now()
        );
    }

    public ValuationRecordEntity toBatchItemEntity(
            BatchValuationItem item,
            BatchValuationItemResult itemResult,
            int itemIndex,
            BondEntity optionalCatalogBond) {
        DomainInvariants.requireNonNull(item, "item");
        DomainInvariants.requireNonNull(itemResult, "itemResult");
        if (itemIndex < 0) {
            throw new DomainValidationException("itemIndex must not be negative");
        }

        ValuationRequest request = item.valuationRequest();
        Instant now = Instant.now();

        if (itemResult.isSuccess()) {
            BondValuationResult valResult = itemResult.valuationResult();
            PricingResult pricingResult = valResult.pricingResult();
            return new ValuationRecordEntity(
                    UUID.randomUUID(),
                    optionalCatalogBond,
                    item.bond().bondId(),
                    itemIndex,
                    itemResult.correlationId(),
                    request.valuationDate(),
                    valResult.marketYield(),
                    request.marketDataReference(),
                    request.dayCountConvention(),
                    request.compoundingConvention(),
                    BatchItemStatus.SUCCESS,
                    BatchFailureType.NONE,
                    pricingResult.currency().getCurrencyCode(),
                    pricingResult.cleanPrice(),
                    pricingResult.dirtyPrice(),
                    pricingResult.accruedInterest(),
                    valResult.futureCashFlowCount(),
                    null,
                    now
            );
        }

        BigDecimal requestedYield = item.marketData() != null
                ? item.marketData().yield()
                : request.marketYield();

        return new ValuationRecordEntity(
                UUID.randomUUID(),
                optionalCatalogBond,
                item.bond().bondId(),
                itemIndex,
                itemResult.correlationId(),
                request.valuationDate(),
                requestedYield,
                request.marketDataReference(),
                request.dayCountConvention(),
                request.compoundingConvention(),
                BatchItemStatus.FAILURE,
                itemResult.failureType(),
                null,
                null,
                null,
                null,
                null,
                itemResult.errorMessage(),
                now
        );
    }

    public BatchRunEntity toBatchRunEntity(
            BatchValuationResponse response,
            List<BatchValuationItem> items,
            Map<String, BondEntity> optionalCatalogBondsByCorrelationId) {
        DomainInvariants.requireNonNull(response, "response");
        DomainInvariants.requireNonEmpty(items, "items");
        if (items.size() != response.results().size()) {
            throw new DomainValidationException(
                    "items size (" + items.size() + ") must match response results size ("
                            + response.results().size() + ")"
            );
        }

        BatchProcessingMetadata metadata = response.metadata();
        BatchRunEntity batchRun = new BatchRunEntity(
                parseUuid(response.batchId(), "batchId"),
                metadata.executionMode(),
                metadata.configuredConcurrency(),
                metadata.configuredQueueCapacity(),
                metadata.maxBatchSize(),
                response.totalCount(),
                response.successCount(),
                response.failureCount(),
                metadata.startedAt(),
                metadata.completedAt(),
                response.processingDuration().toNanos()
        );

        for (int i = 0; i < items.size(); i++) {
            BatchValuationItem item = items.get(i);
            BatchValuationItemResult result = response.results().get(i);
            BondEntity catalogBond = optionalCatalogBondsByCorrelationId == null
                    ? null
                    : optionalCatalogBondsByCorrelationId.get(item.correlationId());
            batchRun.addValuationRecord(toBatchItemEntity(item, result, i, catalogBond));
        }

        return batchRun;
    }

    public PricingResult toPricingResult(ValuationRecordEntity entity) {
        DomainInvariants.requireNonNull(entity, "valuationRecordEntity");
        if (entity.getStatus() != BatchItemStatus.SUCCESS) {
            throw new DomainValidationException(
                    "Cannot map failed valuation record (" + entity.getId() + ") to PricingResult"
            );
        }

        return new PricingResult(
                entity.getBondId(),
                entity.getValuationDate(),
                entity.getCleanPrice(),
                entity.getDirtyPrice(),
                entity.getAccruedInterest(),
                BondPersistenceMapper.parseCurrency(entity.getCurrency())
        );
    }

    public ValuationRequest toValuationRequest(ValuationRecordEntity entity) {
        DomainInvariants.requireNonNull(entity, "valuationRecordEntity");
        return new ValuationRequest(
                entity.getBondId(),
                entity.getValuationDate(),
                entity.getMarketYield(),
                entity.getMarketDataReference(),
                entity.getDiscountDayCountConvention(),
                entity.getCompoundingConvention()
        );
    }

    private static UUID parseUuid(String rawUuid, String fieldName) {
        String normalized = DomainInvariants.requireNonBlank(rawUuid, fieldName);
        try {
            return UUID.fromString(normalized);
        } catch (IllegalArgumentException ex) {
            throw new DomainValidationException("Invalid UUID format for " + fieldName + ": " + normalized);
        }
    }
}
