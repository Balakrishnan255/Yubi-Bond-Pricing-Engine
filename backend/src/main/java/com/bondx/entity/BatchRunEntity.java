package com.bondx.entity;

import com.bondx.engine.batch.BatchExecutionMode;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * JPA entity mapped to {@code batch_runs}.
 */
@Entity
@Table(name = "batch_runs")
public class BatchRunEntity {

    @Id
    @Column(name = "batch_id", nullable = false)
    private UUID batchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "execution_mode", nullable = false, length = 20)
    private BatchExecutionMode executionMode;

    @Column(name = "configured_concurrency", nullable = false)
    private Integer configuredConcurrency;

    @Column(name = "configured_queue_capacity", nullable = false)
    private Integer configuredQueueCapacity;

    @Column(name = "max_batch_size", nullable = false)
    private Integer maxBatchSize;

    @Column(name = "total_count", nullable = false)
    private Integer totalCount;

    @Column(name = "success_count", nullable = false)
    private Integer successCount;

    @Column(name = "failure_count", nullable = false)
    private Integer failureCount;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at", nullable = false)
    private Instant completedAt;

    @Column(name = "processing_duration_nanos", nullable = false)
    private Long processingDurationNanos;

    @OneToMany(
            mappedBy = "batchRun",
            cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.REMOVE},
            orphanRemoval = true,
            fetch = FetchType.LAZY
    )
    @OrderBy("itemIndex ASC")
    private List<ValuationRecordEntity> valuationRecords = new ArrayList<>();

    protected BatchRunEntity() {
    }

    public BatchRunEntity(
            UUID batchId,
            BatchExecutionMode executionMode,
            Integer configuredConcurrency,
            Integer configuredQueueCapacity,
            Integer maxBatchSize,
            Integer totalCount,
            Integer successCount,
            Integer failureCount,
            Instant startedAt,
            Instant completedAt,
            Long processingDurationNanos) {
        this.batchId = batchId;
        this.executionMode = executionMode;
        this.configuredConcurrency = configuredConcurrency;
        this.configuredQueueCapacity = configuredQueueCapacity;
        this.maxBatchSize = maxBatchSize;
        this.totalCount = totalCount;
        this.successCount = successCount;
        this.failureCount = failureCount;
        this.startedAt = startedAt;
        this.completedAt = completedAt;
        this.processingDurationNanos = processingDurationNanos;
    }

    public void addValuationRecord(ValuationRecordEntity record) {
        valuationRecords.add(record);
        record.setBatchRun(this);
    }

    public UUID getBatchId() {
        return batchId;
    }

    public void setBatchId(UUID batchId) {
        this.batchId = batchId;
    }

    public BatchExecutionMode getExecutionMode() {
        return executionMode;
    }

    public void setExecutionMode(BatchExecutionMode executionMode) {
        this.executionMode = executionMode;
    }

    public Integer getConfiguredConcurrency() {
        return configuredConcurrency;
    }

    public void setConfiguredConcurrency(Integer configuredConcurrency) {
        this.configuredConcurrency = configuredConcurrency;
    }

    public Integer getConfiguredQueueCapacity() {
        return configuredQueueCapacity;
    }

    public void setConfiguredQueueCapacity(Integer configuredQueueCapacity) {
        this.configuredQueueCapacity = configuredQueueCapacity;
    }

    public Integer getMaxBatchSize() {
        return maxBatchSize;
    }

    public void setMaxBatchSize(Integer maxBatchSize) {
        this.maxBatchSize = maxBatchSize;
    }

    public Integer getTotalCount() {
        return totalCount;
    }

    public void setTotalCount(Integer totalCount) {
        this.totalCount = totalCount;
    }

    public Integer getSuccessCount() {
        return successCount;
    }

    public void setSuccessCount(Integer successCount) {
        this.successCount = successCount;
    }

    public Integer getFailureCount() {
        return failureCount;
    }

    public void setFailureCount(Integer failureCount) {
        this.failureCount = failureCount;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public Long getProcessingDurationNanos() {
        return processingDurationNanos;
    }

    public void setProcessingDurationNanos(Long processingDurationNanos) {
        this.processingDurationNanos = processingDurationNanos;
    }

    public List<ValuationRecordEntity> getValuationRecords() {
        return valuationRecords;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof BatchRunEntity other)) {
            return false;
        }
        return batchId != null && Objects.equals(batchId, other.batchId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
