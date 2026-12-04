package com.bondx.entity;

import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.InterpolationMethod;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * JPA entity mapped to {@code yield_curves}.
 */
@Entity
@Table(name = "yield_curves")
public class YieldCurveEntity {

    @Id
    @Column(name = "curve_id", nullable = false, length = 128)
    private String curveId;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "snapshot_id")
    private MarketDataSnapshotEntity snapshot;

    @Column(name = "curve_date", nullable = false)
    private LocalDate curveDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "compounding_convention", nullable = false, length = 20)
    private CompoundingConvention compoundingConvention;

    @Enumerated(EnumType.STRING)
    @Column(name = "interpolation_method", nullable = false, length = 20)
    private InterpolationMethod interpolationMethod;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @OneToMany(
            mappedBy = "yieldCurve",
            cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE},
            orphanRemoval = true,
            fetch = FetchType.LAZY
    )
    @OrderBy("maturityDate ASC")
    private List<YieldCurvePointEntity> points = new ArrayList<>();

    protected YieldCurveEntity() {
    }

    public YieldCurveEntity(
            String curveId,
            MarketDataSnapshotEntity snapshot,
            LocalDate curveDate,
            String currency,
            CompoundingConvention compoundingConvention,
            InterpolationMethod interpolationMethod,
            Instant createdAt) {
        this.curveId = curveId;
        this.snapshot = snapshot;
        this.curveDate = curveDate;
        this.currency = currency;
        this.compoundingConvention = compoundingConvention;
        this.interpolationMethod = interpolationMethod;
        this.createdAt = createdAt;
    }

    @PrePersist
    void ensureCreatedAt() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public void addPoint(YieldCurvePointEntity point) {
        points.add(point);
        point.setYieldCurve(this);
    }

    public String getCurveId() {
        return curveId;
    }

    public void setCurveId(String curveId) {
        this.curveId = curveId;
    }

    public MarketDataSnapshotEntity getSnapshot() {
        return snapshot;
    }

    public void setSnapshot(MarketDataSnapshotEntity snapshot) {
        this.snapshot = snapshot;
    }

    public LocalDate getCurveDate() {
        return curveDate;
    }

    public void setCurveDate(LocalDate curveDate) {
        this.curveDate = curveDate;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public CompoundingConvention getCompoundingConvention() {
        return compoundingConvention;
    }

    public void setCompoundingConvention(CompoundingConvention compoundingConvention) {
        this.compoundingConvention = compoundingConvention;
    }

    public InterpolationMethod getInterpolationMethod() {
        return interpolationMethod;
    }

    public void setInterpolationMethod(InterpolationMethod interpolationMethod) {
        this.interpolationMethod = interpolationMethod;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public List<YieldCurvePointEntity> getPoints() {
        return points;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof YieldCurveEntity other)) {
            return false;
        }
        return curveId != null && Objects.equals(curveId, other.curveId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
