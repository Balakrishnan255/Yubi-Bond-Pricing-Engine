package com.bondx.repository;

import com.bondx.entity.YieldCurvePointEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * Spring Data JPA repository for {@link YieldCurvePointEntity} rows.
 */
public interface YieldCurvePointEntityRepository extends JpaRepository<YieldCurvePointEntity, Long> {

    List<YieldCurvePointEntity> findByYieldCurveCurveIdOrderByMaturityDateAsc(String curveId);

    Page<YieldCurvePointEntity> findByYieldCurveCurveIdOrderByMaturityDateAsc(String curveId, Pageable pageable);
}
