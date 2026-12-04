package com.bondx.persistence.mapper;

import com.bondx.entity.MarketDataSnapshotEntity;
import com.bondx.entity.MarketObservationEntity;
import com.bondx.model.market.MarketData;
import com.bondx.model.market.MarketDataSnapshot;
import com.bondx.model.market.MarketObservation;
import com.bondx.validation.DomainInvariants;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

/**
 * Explicit mapper between {@link MarketDataSnapshot}/{@link MarketObservation} domain models
 * and {@link MarketDataSnapshotEntity}/{@link MarketObservationEntity}.
 */
@Component
public class MarketDataPersistenceMapper {

    public MarketDataSnapshotEntity toEntity(MarketDataSnapshot snapshot) {
        DomainInvariants.requireNonNull(snapshot, "snapshot");

        MarketDataSnapshotEntity entity = new MarketDataSnapshotEntity(
                snapshot.snapshotId(),
                snapshot.createdAt(),
                snapshot.sourceFile(),
                snapshot.observationCount(),
                snapshot.contentHash()
        );

        for (MarketObservation observation : snapshot.observations()) {
            entity.addObservation(toEntity(observation));
        }

        return entity;
    }

    public MarketObservationEntity toEntity(MarketObservation observation) {
        DomainInvariants.requireNonNull(observation, "observation");
        MarketData marketData = observation.marketData();

        return new MarketObservationEntity(
                marketData.observationId(),
                marketData.observationDate(),
                marketData.yield(),
                marketData.currency().getCurrencyCode(),
                marketData.instrumentReference(),
                observation.maturityDate(),
                observation.tenor()
        );
    }

    public MarketObservation toDomain(MarketObservationEntity entity) {
        DomainInvariants.requireNonNull(entity, "marketObservationEntity");
        MarketData marketData = new MarketData(
                entity.getObservationId(),
                entity.getObservationDate(),
                entity.getYield(),
                BondPersistenceMapper.parseCurrency(entity.getCurrency()),
                entity.getInstrumentReference()
        );
        return new MarketObservation(marketData, entity.getMaturityDate(), entity.getTenor());
    }

    /**
     * Reconstructs {@link MarketDataSnapshot} from a snapshot entity and explicitly provided
     * observation entities so callers avoid triggering unintended lazy collection queries.
     */
    public MarketDataSnapshot toDomain(
            MarketDataSnapshotEntity entity,
            List<MarketObservationEntity> observationEntities) {
        DomainInvariants.requireNonNull(entity, "marketDataSnapshotEntity");
        DomainInvariants.requireNonEmpty(observationEntities, "observationEntities");

        List<MarketObservation> observations = observationEntities.stream()
                .map(this::toDomain)
                .toList();

        SortedSet<LocalDate> observationDates = new TreeSet<>();
        for (MarketObservation obs : observations) {
            observationDates.add(obs.marketData().observationDate());
        }

        return new MarketDataSnapshot(
                entity.getSnapshotId(),
                entity.getCreatedAt(),
                entity.getSourceFile(),
                observationDates,
                observations,
                entity.getObservationCount(),
                entity.getContentHash()
        );
    }
}
