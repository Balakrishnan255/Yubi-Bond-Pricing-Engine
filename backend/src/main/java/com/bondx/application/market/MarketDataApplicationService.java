package com.bondx.application.market;

import com.bondx.api.dto.common.PagedResponse;
import com.bondx.api.dto.market.MarketDataImportRequest;
import com.bondx.api.dto.market.MarketDataSnapshotResponse;
import com.bondx.api.dto.market.MarketDataSnapshotSummaryResponse;
import com.bondx.api.dto.market.MarketObservationResponse;
import com.bondx.entity.MarketDataSnapshotEntity;
import com.bondx.entity.MarketObservationEntity;
import com.bondx.exception.BondXException;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.MarketDataSnapshot;
import com.bondx.model.market.MarketObservation;
import com.bondx.persistence.mapper.MarketDataPersistenceMapper;
import com.bondx.repository.MarketDataSnapshotEntityRepository;
import com.bondx.repository.MarketObservationEntityRepository;
import com.bondx.service.MarketDataService;
import com.bondx.validation.DomainInvariants;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.StringReader;
import java.util.List;
import java.util.Optional;

/**
 * Application service orchestrating CSV market data import via {@link MarketDataService},
 * PostgreSQL persistence, duplicate content-hash prevention, and snapshot retrieval.
 */
@Service
public class MarketDataApplicationService {

    private final MarketDataService marketDataService;
    private final MarketDataSnapshotEntityRepository snapshotRepository;
    private final MarketObservationEntityRepository observationRepository;
    private final MarketDataPersistenceMapper marketDataMapper;

    public MarketDataApplicationService(
            MarketDataService marketDataService,
            MarketDataSnapshotEntityRepository snapshotRepository,
            MarketObservationEntityRepository observationRepository,
            MarketDataPersistenceMapper marketDataMapper) {
        this.marketDataService = DomainInvariants.requireNonNull(marketDataService, "marketDataService");
        this.snapshotRepository = DomainInvariants.requireNonNull(snapshotRepository, "snapshotRepository");
        this.observationRepository = DomainInvariants.requireNonNull(observationRepository, "observationRepository");
        this.marketDataMapper = DomainInvariants.requireNonNull(marketDataMapper, "marketDataMapper");
    }

    /**
     * Parses and validates CSV rows all-or-nothing via {@link MarketDataService}, checks for duplicate
     * persistent content hashes, and atomically persists the snapshot and all observations.
     */
    @Transactional
    public MarketDataSnapshotResponse importMarketData(MarketDataImportRequest request) {
        DomainInvariants.requireNonNull(request, "marketDataImportRequest");
        String sourceFile = DomainInvariants.requireNonBlank(request.sourceFile(), "sourceFile");
        String csvContent = DomainInvariants.requireNonBlank(request.csvContent(), "csvContent");

        MarketDataSnapshot snapshot = marketDataService.importCsv(sourceFile, new StringReader(csvContent));

        Optional<MarketDataSnapshotEntity> existingDuplicate =
                snapshotRepository.findByContentHash(snapshot.contentHash());
        if (existingDuplicate.isPresent()) {
            throw new BondXException(
                    HttpStatus.CONFLICT,
                    "Market data snapshot with identical content already exists: "
                            + existingDuplicate.get().getSnapshotId()
            );
        }

        MarketDataSnapshotEntity saved = snapshotRepository.save(marketDataMapper.toEntity(snapshot));
        return toSnapshotResponse(snapshot, saved);
    }

    /**
     * Retrieves a persisted snapshot and its ordered observations cleanly inside a read-only transaction.
     */
    @Transactional(readOnly = true)
    public MarketDataSnapshotResponse getSnapshot(String snapshotId) {
        String normalizedId = DomainInvariants.requireNonBlank(snapshotId, "snapshotId");
        MarketDataSnapshotEntity entity = snapshotRepository.findById(normalizedId)
                .orElseThrow(() -> new BondXException(
                        HttpStatus.NOT_FOUND,
                        "Market data snapshot not found: " + normalizedId
                ));

        List<MarketObservationEntity> observations = observationRepository
                .findBySnapshotSnapshotIdOrderByIdAsc(normalizedId, Pageable.unpaged())
                .getContent();

        MarketDataSnapshot domainSnapshot = marketDataMapper.toDomain(entity, observations);
        return toSnapshotResponse(domainSnapshot, entity);
    }

    /**
     * Lists persisted market data snapshots ordered by newest creation timestamp first.
     */
    @Transactional(readOnly = true)
    public PagedResponse<MarketDataSnapshotSummaryResponse> listSnapshots(Pageable pageable) {
        DomainInvariants.requireNonNull(pageable, "pageable");
        Page<MarketDataSnapshotSummaryResponse> page = snapshotRepository
                .findAllByOrderByCreatedAtDesc(pageable)
                .map(entity -> new MarketDataSnapshotSummaryResponse(
                        entity.getSnapshotId(),
                        entity.getCreatedAt(),
                        entity.getSourceFile(),
                        entity.getObservationCount(),
                        entity.getContentHash()
                ));
        return PagedResponse.from(page);
    }

    /**
     * Resolves a persisted {@link MarketData} quote belonging to {@code snapshotId} and {@code observationId}.
     */
    @Transactional(readOnly = true)
    public MarketData resolveMarketData(String snapshotId, String observationId) {
        String normalizedSnapId = DomainInvariants.requireNonBlank(snapshotId, "snapshotId");
        String normalizedObsId = DomainInvariants.requireNonBlank(observationId, "marketDataReference");

        if (!snapshotRepository.existsById(normalizedSnapId)) {
            throw new BondXException(
                    HttpStatus.NOT_FOUND,
                    "Market data snapshot not found: " + normalizedSnapId
            );
        }

        List<MarketObservationEntity> observations = observationRepository
                .findBySnapshotSnapshotIdOrderByIdAsc(normalizedSnapId, Pageable.unpaged())
                .getContent();

        return observations.stream()
                .filter(obs -> normalizedObsId.equals(obs.getObservationId()))
                .findFirst()
                .map(obs -> marketDataMapper.toDomain(obs).marketData())
                .orElseThrow(() -> new BondXException(
                        HttpStatus.NOT_FOUND,
                        "Market observation '" + normalizedObsId + "' not found in snapshot '" + normalizedSnapId + "'"
                ));
    }

    private MarketDataSnapshotResponse toSnapshotResponse(
            MarketDataSnapshot snapshot,
            MarketDataSnapshotEntity savedEntity) {
        List<MarketObservationResponse> observationResponses = snapshot.observations().stream()
                .map(this::toObservationResponse)
                .toList();

        return new MarketDataSnapshotResponse(
                savedEntity.getSnapshotId(),
                savedEntity.getCreatedAt(),
                savedEntity.getSourceFile(),
                List.copyOf(snapshot.observationDates()),
                observationResponses,
                savedEntity.getObservationCount(),
                savedEntity.getContentHash()
        );
    }

    private MarketObservationResponse toObservationResponse(MarketObservation observation) {
        MarketData md = observation.marketData();
        return new MarketObservationResponse(
                md.observationId(),
                md.observationDate(),
                md.yield(),
                md.currency().getCurrencyCode(),
                md.instrumentReference(),
                observation.maturityDate(),
                observation.tenor()
        );
    }
}
