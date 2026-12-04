package com.bondx.repository;

import com.bondx.entity.MarketObservationEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

/**
 * Spring Data JPA repository for {@link MarketObservationEntity} rows.
 */
public interface MarketObservationEntityRepository extends JpaRepository<MarketObservationEntity, Long> {

    Page<MarketObservationEntity> findBySnapshotSnapshotIdOrderByIdAsc(String snapshotId, Pageable pageable);

    Page<MarketObservationEntity> findByCurrencyAndObservationDate(
            String currency,
            LocalDate observationDate,
            Pageable pageable
    );
}
