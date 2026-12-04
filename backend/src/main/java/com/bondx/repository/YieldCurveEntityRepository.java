package com.bondx.repository;

import com.bondx.entity.YieldCurveEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;

/**
 * Spring Data JPA repository for {@link YieldCurveEntity} records.
 */
public interface YieldCurveEntityRepository extends JpaRepository<YieldCurveEntity, String> {

    Page<YieldCurveEntity> findByCurveDateAndCurrency(LocalDate curveDate, String currency, Pageable pageable);

    Page<YieldCurveEntity> findBySnapshotSnapshotId(String snapshotId, Pageable pageable);
}
