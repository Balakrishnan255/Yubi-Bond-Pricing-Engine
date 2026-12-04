package com.bondx.repository;

import com.bondx.entity.BondEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Spring Data JPA repository for persisted {@link BondEntity} records.
 */
public interface BondEntityRepository extends JpaRepository<BondEntity, String> {

    Page<BondEntity> findByCurrency(String currency, Pageable pageable);

    Page<BondEntity> findByIssuerContainingIgnoreCase(String issuer, Pageable pageable);
}
