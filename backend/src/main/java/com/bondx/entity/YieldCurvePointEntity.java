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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * JPA entity mapped to {@code yield_curve_points}.
 */
@Entity
@Table(
        name = "yield_curve_points",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uq_yield_curve_points_curve_maturity",
                        columnNames = {"curve_id", "maturity_date"}
                )
        }
)
public class YieldCurvePointEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "curve_id", nullable = false)
    private YieldCurveEntity yieldCurve;

    @Column(name = "maturity_date", nullable = false)
    private LocalDate maturityDate;

    @Column(name = "yield", nullable = false, precision = 24, scale = 16)
    private BigDecimal yield;

    protected YieldCurvePointEntity() {
    }

    public YieldCurvePointEntity(LocalDate maturityDate, BigDecimal yield) {
        this.maturityDate = maturityDate;
        this.yield = yield;
    }

    public Long getId() {
        return id;
    }

    public YieldCurveEntity getYieldCurve() {
        return yieldCurve;
    }

    public void setYieldCurve(YieldCurveEntity yieldCurve) {
        this.yieldCurve = yieldCurve;
    }

    public LocalDate getMaturityDate() {
        return maturityDate;
    }

    public void setMaturityDate(LocalDate maturityDate) {
        this.maturityDate = maturityDate;
    }

    public BigDecimal getYield() {
        return yield;
    }

    public void setYield(BigDecimal yield) {
        this.yield = yield;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof YieldCurvePointEntity other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
