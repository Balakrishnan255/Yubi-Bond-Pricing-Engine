package com.bondx.repository;

import com.bondx.entity.ValuationRecordEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Spring Data JPA repository for {@link ValuationRecordEntity} records.
 */
public interface ValuationRecordEntityRepository extends JpaRepository<ValuationRecordEntity, UUID> {

    Page<ValuationRecordEntity> findByBondIdOrderByValuationDateDescCreatedAtDesc(
            String bondId,
            Pageable pageable
    );

    Page<ValuationRecordEntity> findByCatalogBondBondIdOrderByValuationDateDescCreatedAtDesc(
            String bondId,
            Pageable pageable
    );

    Page<ValuationRecordEntity> findByBatchRunBatchIdOrderByItemIndexAsc(UUID batchId, Pageable pageable);
}
