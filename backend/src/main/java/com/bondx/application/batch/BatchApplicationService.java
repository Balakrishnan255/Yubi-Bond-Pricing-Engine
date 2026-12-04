package com.bondx.application.batch;

import com.bondx.api.dto.batch.BatchValuationItemRequest;
import com.bondx.api.dto.batch.BatchValuationItemResponse;
import com.bondx.api.dto.batch.BatchValuationRequest;
import com.bondx.api.dto.batch.BatchValuationResponse;
import com.bondx.api.dto.pricing.BondValuationRequest;
import com.bondx.api.dto.pricing.BondValuationResponse;
import com.bondx.application.market.MarketDataApplicationService;
import com.bondx.application.pricing.ValuationDtoSupport;
import com.bondx.application.pricing.ValuationDtoSupport.ResolvedValuationInput;
import com.bondx.engine.batch.BatchBondPricingEngine;
import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchItemStatus;
import com.bondx.engine.batch.BatchProcessingConfig;
import com.bondx.engine.batch.BatchValuationItem;
import com.bondx.engine.batch.BatchValuationItemResult;
import com.bondx.entity.BatchRunEntity;
import com.bondx.entity.BondEntity;
import com.bondx.entity.ValuationRecordEntity;
import com.bondx.exception.BondXException;
import com.bondx.persistence.mapper.BondPersistenceMapper;
import com.bondx.persistence.mapper.ValuationPersistenceMapper;
import com.bondx.validation.DomainInvariants;
import com.bondx.validation.DomainValidationException;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Application service orchestrating batch bond valuation via {@link BatchBondPricingEngine}
 * with short, decoupled read/write transactions via {@link BatchPersistenceSupport}.
 */
@Service
public class BatchApplicationService {

    private final BatchPersistenceSupport persistenceSupport;
    private final MarketDataApplicationService marketDataApplicationService;
    private final BondPersistenceMapper bondMapper;
    private final ValuationPersistenceMapper valuationMapper;
    private final BatchBondPricingEngine batchPricingEngine;

    public BatchApplicationService(
            BatchPersistenceSupport persistenceSupport,
            MarketDataApplicationService marketDataApplicationService,
            BondPersistenceMapper bondMapper,
            ValuationPersistenceMapper valuationMapper,
            BatchBondPricingEngine batchPricingEngine) {
        this.persistenceSupport = DomainInvariants.requireNonNull(persistenceSupport, "persistenceSupport");
        this.marketDataApplicationService = DomainInvariants.requireNonNull(
                marketDataApplicationService, "marketDataApplicationService"
        );
        this.bondMapper = DomainInvariants.requireNonNull(bondMapper, "bondMapper");
        this.valuationMapper = DomainInvariants.requireNonNull(valuationMapper, "valuationMapper");
        this.batchPricingEngine = DomainInvariants.requireNonNull(batchPricingEngine, "batchPricingEngine");
    }

    /**
     * Resolves catalog inputs in a brief read-only transaction, executes CPU pricing without holding
     * a database connection open, and optionally persists aggregated outcomes in a single write transaction.
     */
    public BatchValuationResponse executeBatch(BatchValuationRequest request) {
        DomainInvariants.requireNonNull(request, "batchValuationRequest");
        DomainInvariants.requireNonNull(request.executionMode(), "executionMode");
        List<BatchValuationItemRequest> itemRequests = DomainInvariants.requireNonEmpty(request.items(), "items");

        BatchProcessingConfig config = batchPricingEngine.config();
        if (itemRequests.size() > config.maxBatchSize()) {
            throw new DomainValidationException(
                    "Batch size (" + itemRequests.size() + ") exceeds configured maximum (" + config.maxBatchSize() + ")"
            );
        }

        Set<String> seenCorrelationIds = new HashSet<>(itemRequests.size());
        Set<String> requestedBondIds = new LinkedHashSet<>();
        for (int i = 0; i < itemRequests.size(); i++) {
            BatchValuationItemRequest itemReq = itemRequests.get(i);
            if (itemReq == null) {
                throw new DomainValidationException("Batch item at index " + i + " must not be null");
            }
            String corrId = DomainInvariants.requireNonBlank(itemReq.correlationId(), "correlationId");
            if (!seenCorrelationIds.add(corrId)) {
                throw new DomainValidationException("Duplicate correlationId in batch request: " + corrId);
            }
            DomainInvariants.requireNonNull(itemReq.valuationRequest(), "valuationRequest");
            requestedBondIds.add(DomainInvariants.requireNonBlank(itemReq.valuationRequest().bondId(), "bondId"));
        }

        // 1. Short read-only lookup
        Map<String, BondEntity> bondsById = persistenceSupport.loadCatalogBondsById(requestedBondIds);

        List<BatchValuationItem> executableItems = new ArrayList<>();
        List<Integer> executableOriginalIndices = new ArrayList<>();
        Map<Integer, BatchValuationItemResult> preResolutionFailures = new LinkedHashMap<>();
        Map<Integer, BondEntity> catalogBondsByIndex = new HashMap<>();

        for (int i = 0; i < itemRequests.size(); i++) {
            BatchValuationItemRequest itemReq = itemRequests.get(i);
            String corrId = itemReq.correlationId().trim();
            BondValuationRequest valReq = itemReq.valuationRequest();
            String bondId = valReq.bondId().trim();

            BondEntity bondEntity = bondsById.get(bondId);
            if (bondEntity == null) {
                preResolutionFailures.put(i, BatchValuationItemResult.failure(
                        corrId, BatchFailureType.VALIDATION_ERROR, "Bond not found: " + bondId
                ));
                continue;
            }
            catalogBondsByIndex.put(i, bondEntity);

            try {
                ResolvedValuationInput resolved = ValuationDtoSupport.resolveWithLoadedBond(
                        valReq, bondEntity, marketDataApplicationService, bondMapper
                );
                executableItems.add(new BatchValuationItem(
                        corrId, resolved.bond(), resolved.terms(), resolved.domainRequest(), resolved.optionalMarketData()
                ));
                executableOriginalIndices.add(i);
            } catch (BondXException | DomainValidationException ex) {
                preResolutionFailures.put(i, BatchValuationItemResult.failure(
                        corrId, BatchFailureType.VALIDATION_ERROR, ex.getMessage()
                ));
            }
        }

        // 2. Execute pricing outside any database transaction
        com.bondx.engine.batch.BatchValuationResponse engineResponse = null;
        Instant startedAt = Instant.now();
        long startNanos = System.nanoTime();
        if (!executableItems.isEmpty()) {
            engineResponse = batchPricingEngine.execute(
                    new com.bondx.engine.batch.BatchValuationRequest(executableItems),
                    request.executionMode()
            );
            startedAt = engineResponse.metadata().startedAt();
        }
        Instant completedAt = engineResponse != null ? engineResponse.metadata().completedAt() : Instant.now();
        if (completedAt.isBefore(startedAt)) {
            completedAt = startedAt;
        }
        long durationNanos = engineResponse != null
                ? engineResponse.processingDuration().toNanos()
                : Math.max(0L, System.nanoTime() - startNanos);

        String batchId = engineResponse != null ? engineResponse.batchId() : UUID.randomUUID().toString();
        int effectiveConcurrency = request.executionMode() == com.bondx.engine.batch.BatchExecutionMode.SEQUENTIAL
                ? 1
                : config.concurrency();
        int effectiveQueueCapacity = request.executionMode() == com.bondx.engine.batch.BatchExecutionMode.SEQUENTIAL
                ? 0
                : config.queueCapacity();

        // Merge engine results and pre-resolution failures back in exact input index order
        List<BatchValuationItemResult> mergedResults = new ArrayList<>(itemRequests.size());
        for (int i = 0; i < itemRequests.size(); i++) {
            mergedResults.add(preResolutionFailures.get(i));
        }
        if (engineResponse != null) {
            for (int k = 0; k < executableOriginalIndices.size(); k++) {
                mergedResults.set(executableOriginalIndices.get(k), engineResponse.results().get(k));
            }
        }

        int successCount = 0;
        for (BatchValuationItemResult r : mergedResults) {
            if (r.isSuccess()) {
                successCount++;
            }
        }
        int failureCount = mergedResults.size() - successCount;

        // 3. Optional short write transaction for batch + item audit persistence
        Map<Integer, UUID> persistedItemRecordIds = new HashMap<>();
        if (request.persistResults()) {
            BatchRunEntity batchRunEntity = new BatchRunEntity(
                    UUID.fromString(batchId),
                    request.executionMode(),
                    effectiveConcurrency,
                    effectiveQueueCapacity,
                    config.maxBatchSize(),
                    mergedResults.size(),
                    successCount,
                    failureCount,
                    startedAt,
                    completedAt,
                    durationNanos
            );

            Map<Integer, BatchValuationItem> executableByOriginalIndex = new HashMap<>();
            for (int k = 0; k < executableOriginalIndices.size(); k++) {
                executableByOriginalIndex.put(executableOriginalIndices.get(k), executableItems.get(k));
            }

            for (int i = 0; i < itemRequests.size(); i++) {
                BatchValuationItemResult itemResult = mergedResults.get(i);
                ValuationRecordEntity recordEntity;
                BatchValuationItem execItem = executableByOriginalIndex.get(i);
                if (execItem != null) {
                    recordEntity = valuationMapper.toBatchItemEntity(
                            execItem, itemResult, i, catalogBondsByIndex.get(i)
                    );
                } else {
                    BondValuationRequest valReq = itemRequests.get(i).valuationRequest();
                    recordEntity = new ValuationRecordEntity(
                            UUID.randomUUID(),
                            catalogBondsByIndex.get(i),
                            valReq.bondId().trim(),
                            i,
                            itemResult.correlationId(),
                            valReq.valuationDate(),
                            valReq.marketYield(),
                            valReq.marketDataReference(),
                            valReq.dayCountConvention(),
                            valReq.compoundingConvention(),
                            BatchItemStatus.FAILURE,
                            itemResult.failureType(),
                            null,
                            null,
                            null,
                            null,
                            null,
                            itemResult.errorMessage(),
                            Instant.now()
                    );
                }
                persistedItemRecordIds.put(i, recordEntity.getId());
                batchRunEntity.addValuationRecord(recordEntity);
            }

            persistenceSupport.persistBatchRun(batchRunEntity);
        }

        List<BatchValuationItemResponse> responseItems = new ArrayList<>(mergedResults.size());
        for (int i = 0; i < mergedResults.size(); i++) {
            BatchValuationItemResult r = mergedResults.get(i);
            BondValuationRequest valReq = itemRequests.get(i).valuationRequest();
            BondValuationResponse valResp = r.isSuccess()
                    ? ValuationDtoSupport.toResponse(persistedItemRecordIds.get(i), r.valuationResult())
                    : null;
            responseItems.add(new BatchValuationItemResponse(
                    r.correlationId(),
                    valReq.bondId().trim(),
                    r.status(),
                    r.failureType(),
                    valResp,
                    r.errorMessage()
            ));
        }

        return new BatchValuationResponse(
                batchId,
                request.persistResults(),
                request.executionMode(),
                effectiveConcurrency,
                effectiveQueueCapacity,
                mergedResults.size(),
                successCount,
                failureCount,
                durationNanos / 1_000_000L,
                startedAt,
                completedAt,
                responseItems
        );
    }
}
