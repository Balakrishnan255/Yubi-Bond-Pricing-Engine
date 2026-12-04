package com.bondx.repository;

import com.bondx.entity.MarketDataSnapshotEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Spring Data JPA repository for {@link MarketDataSnapshotEntity} records.
 */
public interface MarketDataSnapshotEntityRepository extends JpaRepository<MarketDataSnapshotEntity, String> {

    Optional<MarketDataSnapshotEntity> findByContentHash(String contentHash);

    boolean existsByContentHash(String contentHash);

    Page<MarketDataSnapshotEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
