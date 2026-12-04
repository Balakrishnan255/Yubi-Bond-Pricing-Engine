package com.bondx.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * JPA entity mapped to {@code market_observations}.
 */
@Entity
@Table(
        name = "market_observations",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_market_obs_snapshot_obs_id",
                        columnNames = {"snapshot_id", "observation_id"}
                )
        }
)
public class MarketObservationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "snapshot_id", nullable = false)
    private MarketDataSnapshotEntity snapshot;

    @Column(name = "observation_id", nullable = false, length = 128)
    private String observationId;

    @Column(name = "observation_date", nullable = false)
    private LocalDate observationDate;

    @Column(name = "yield", nullable = false, precision = 24, scale = 16)
    private BigDecimal yield;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "instrument_reference", length = 128)
    private String instrumentReference;

    @Column(name = "maturity_date")
    private LocalDate maturityDate;

    @Column(name = "tenor", length = 32)
    private String tenor;

    protected MarketObservationEntity() {
    }

    public MarketObservationEntity(
            String observationId,
            LocalDate observationDate,
            BigDecimal yield,
            String currency,
            String instrumentReference,
            LocalDate maturityDate,
            String tenor) {
        this.observationId = observationId;
        this.observationDate = observationDate;
        this.yield = yield;
        this.currency = currency;
        this.instrumentReference = instrumentReference;
        this.maturityDate = maturityDate;
        this.tenor = tenor;
    }

    public Long getId() {
        return id;
    }

    public MarketDataSnapshotEntity getSnapshot() {
        return snapshot;
    }

    public void setSnapshot(MarketDataSnapshotEntity snapshot) {
        this.snapshot = snapshot;
    }

    public String getObservationId() {
        return observationId;
    }

    public void setObservationId(String observationId) {
        this.observationId = observationId;
    }

    public LocalDate getObservationDate() {
        return observationDate;
    }

    public void setObservationDate(LocalDate observationDate) {
        this.observationDate = observationDate;
    }

    public BigDecimal getYield() {
        return yield;
    }

    public void setYield(BigDecimal yield) {
        this.yield = yield;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getInstrumentReference() {
        return instrumentReference;
    }

    public void setInstrumentReference(String instrumentReference) {
        this.instrumentReference = instrumentReference;
    }

    public LocalDate getMaturityDate() {
        return maturityDate;
    }

    public void setMaturityDate(LocalDate maturityDate) {
        this.maturityDate = maturityDate;
    }

    public String getTenor() {
        return tenor;
    }

    public void setTenor(String tenor) {
        this.tenor = tenor;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MarketObservationEntity other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
