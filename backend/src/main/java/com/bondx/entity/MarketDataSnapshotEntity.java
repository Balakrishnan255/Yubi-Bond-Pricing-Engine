package com.bondx.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * JPA entity mapped to {@code market_data_snapshots}.
 */
@Entity
@Table(name = "market_data_snapshots")
public class MarketDataSnapshotEntity {

    @Id
    @Column(name = "snapshot_id", nullable = false, length = 128)
    private String snapshotId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "source_file", nullable = false, length = 512)
    private String sourceFile;

    @Column(name = "observation_count", nullable = false)
    private Integer observationCount;

    @Column(name = "content_hash", nullable = false, unique = true, length = 64)
    private String contentHash;

    @OneToMany(
            mappedBy = "snapshot",
            cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE},
            orphanRemoval = true,
            fetch = FetchType.LAZY
    )
    @OrderBy("id ASC")
    private List<MarketObservationEntity> observations = new ArrayList<>();

    protected MarketDataSnapshotEntity() {
    }

    public MarketDataSnapshotEntity(
            String snapshotId,
            Instant createdAt,
            String sourceFile,
            Integer observationCount,
            String contentHash) {
        this.snapshotId = snapshotId;
        this.createdAt = createdAt;
        this.sourceFile = sourceFile;
        this.observationCount = observationCount;
        this.contentHash = contentHash;
    }

    public void addObservation(MarketObservationEntity observation) {
        observations.add(observation);
        observation.setSnapshot(this);
    }

    public String getSnapshotId() {
        return snapshotId;
    }

    public void setSnapshotId(String snapshotId) {
        this.snapshotId = snapshotId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getSourceFile() {
        return sourceFile;
    }

    public void setSourceFile(String sourceFile) {
        this.sourceFile = sourceFile;
    }

    public Integer getObservationCount() {
        return observationCount;
    }

    public void setObservationCount(Integer observationCount) {
        this.observationCount = observationCount;
    }

    public String getContentHash() {
        return contentHash;
    }

    public void setContentHash(String contentHash) {
        this.contentHash = contentHash;
    }

    public List<MarketObservationEntity> getObservations() {
        return observations;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof MarketDataSnapshotEntity other)) {
            return false;
        }
        return snapshotId != null && Objects.equals(snapshotId, other.snapshotId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
