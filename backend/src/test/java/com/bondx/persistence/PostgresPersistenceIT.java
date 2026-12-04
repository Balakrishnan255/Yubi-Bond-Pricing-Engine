package com.bondx.persistence;

import com.bondx.entity.BondEntity;
import com.bondx.entity.BondTermsEmbeddable;
import com.bondx.entity.CouponConfigurationEmbeddable;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.CouponFrequency;
import com.bondx.model.common.CouponPaymentRule;
import com.bondx.model.common.DayCountConvention;
import com.bondx.repository.BondEntityRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Live PostgreSQL 17 schema validation & persistence integration test (no Docker required).
 * <p>
 * Intentionally named {@code *IT.java} so standard {@code mvn clean test} runs cleanly without live
 * PostgreSQL credentials. Execute against local {@code bondx_db} with {@code BONDX_DB_PASSWORD} set:
 * <pre>{@code
 * .\mvnw.cmd test -Dtest=PostgresPersistenceIT
 * }</pre>
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class PostgresPersistenceIT {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private BondEntityRepository bondRepository;

    @Test
    void validatesJpaMappingsAgainstFlywayV1PostgreSqlSchemaAndPreservesPrecision() {
        BondEntity entity = new BondEntity(
                "PG-IT-CHECK-1",
                "PostgreSQL Validation Bond",
                "BondX Integration",
                "USD",
                new BigDecimal("100000000000.123456789012"),
                LocalDate.of(2025, 1, 1),
                LocalDate.of(2030, 1, 1),
                new BondTermsEmbeddable(
                        new CouponConfigurationEmbeddable(
                                new BigDecimal("0.055000000001"),
                                CouponFrequency.SEMIANNUAL,
                                CouponPaymentRule.REGULAR
                        ),
                        DayCountConvention.THIRTY_360_US,
                        CompoundingConvention.SEMIANNUAL,
                        CouponFrequency.SEMIANNUAL
                ),
                Instant.now()
        );

        bondRepository.saveAndFlush(entity);
        entityManager.clear();

        BondEntity reloaded = bondRepository.findById("PG-IT-CHECK-1").orElseThrow();
        assertThat(reloaded.getCurrency()).isEqualTo("USD");
        assertThat(reloaded.getFaceValue()).isEqualByComparingTo("100000000000.123456789012");
        assertThat(reloaded.getBondTerms().getCouponConfiguration().getCouponRate())
                .isEqualByComparingTo("0.055000000001");
    }
}
