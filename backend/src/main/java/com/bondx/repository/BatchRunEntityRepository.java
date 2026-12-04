package com.bondx.repository;

import com.bondx.engine.batch.BatchExecutionMode;
import com.bondx.entity.BatchRunEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Spring Data JPA repository for {@link BatchRunEntity} audit records.
 */
public interface BatchRunEntityRepository extends JpaRepository<BatchRunEntity, UUID> {

    Page<BatchRunEntity> findAllByOrderByStartedAtDesc(Pageable pageable);

    Page<BatchRunEntity> findByExecutionModeOrderByStartedAtDesc(
            BatchExecutionMode executionMode,
            Pageable pageable
    );
}
