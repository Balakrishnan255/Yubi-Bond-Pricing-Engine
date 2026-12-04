package com.bondx.entity;

import com.bondx.engine.batch.BatchFailureType;
import com.bondx.engine.batch.BatchItemStatus;
import com.bondx.model.common.CompoundingConvention;
import com.bondx.model.common.DayCountConvention;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * JPA entity mapped to {@code valuation_records}.
 */
@Entity
@Table(name = "valuation_records")
public class ValuationRecordEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "catalog_bond_id")
    private BondEntity catalogBond;

    @Column(name = "bond_id", nullable = false, length = 64)
    private String bondId;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "batch_id")
    private BatchRunEntity batchRun;

    @Column(name = "item_index")
    private Integer itemIndex;

    @Column(name = "correlation_id", length = 128)
    private String correlationId;

    @Column(name = "valuation_date", nullable = false)
    private LocalDate valuationDate;

    @Column(name = "market_yield", precision = 24, scale = 16)
    private BigDecimal marketYield;

    @Column(name = "market_data_reference", length = 128)
    private String marketDataReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_day_count_convention", nullable = false, length = 30)
    private DayCountConvention discountDayCountConvention;

    @Enumerated(EnumType.STRING)
    @Column(name = "compounding_convention", nullable = false, length = 20)
    private CompoundingConvention compoundingConvention;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BatchItemStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_type", nullable = false, length = 30)
    private BatchFailureType failureType;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", length = 3)
    private String currency;

    @Column(name = "clean_price", precision = 38, scale = 12)
    private BigDecimal cleanPrice;

    @Column(name = "dirty_price", precision = 38, scale = 12)
    private BigDecimal dirtyPrice;

    @Column(name = "accrued_interest", precision = 38, scale = 12)
    private BigDecimal accruedInterest;

    @Column(name = "future_cash_flow_count")
    private Integer futureCashFlowCount;

    @Column(name = "error_message", length = 1024)
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ValuationRecordEntity() {
    }

    public ValuationRecordEntity(
            UUID id,
            BondEntity catalogBond,
            String bondId,
            Integer itemIndex,
            String correlationId,
            LocalDate valuationDate,
            BigDecimal marketYield,
            String marketDataReference,
            DayCountConvention discountDayCountConvention,
            CompoundingConvention compoundingConvention,
            BatchItemStatus status,
            BatchFailureType failureType,
            String currency,
            BigDecimal cleanPrice,
            BigDecimal dirtyPrice,
            BigDecimal accruedInterest,
            Integer futureCashFlowCount,
            String errorMessage,
            Instant createdAt) {
        this.id = id;
        this.catalogBond = catalogBond;
        this.bondId = bondId;
        this.itemIndex = itemIndex;
        this.correlationId = correlationId;
        this.valuationDate = valuationDate;
        this.marketYield = marketYield;
        this.marketDataReference = marketDataReference;
        this.discountDayCountConvention = discountDayCountConvention;
        this.compoundingConvention = compoundingConvention;
        this.status = status;
        this.failureType = failureType;
        this.currency = currency;
        this.cleanPrice = cleanPrice;
        this.dirtyPrice = dirtyPrice;
        this.accruedInterest = accruedInterest;
        this.futureCashFlowCount = futureCashFlowCount;
        this.errorMessage = errorMessage;
        this.createdAt = createdAt;
    }

    @PrePersist
    void ensureDefaults() {
        if (this.id == null) {
            this.id = UUID.randomUUID();
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public BondEntity getCatalogBond() {
        return catalogBond;
    }

    public void setCatalogBond(BondEntity catalogBond) {
        this.catalogBond = catalogBond;
    }

    public String getBondId() {
        return bondId;
    }

    public void setBondId(String bondId) {
        this.bondId = bondId;
    }

    public BatchRunEntity getBatchRun() {
        return batchRun;
    }

    public void setBatchRun(BatchRunEntity batchRun) {
        this.batchRun = batchRun;
    }

    public Integer getItemIndex() {
        return itemIndex;
    }

    public void setItemIndex(Integer itemIndex) {
        this.itemIndex = itemIndex;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public LocalDate getValuationDate() {
        return valuationDate;
    }

    public void setValuationDate(LocalDate valuationDate) {
        this.valuationDate = valuationDate;
    }

    public BigDecimal getMarketYield() {
        return marketYield;
    }

    public void setMarketYield(BigDecimal marketYield) {
        this.marketYield = marketYield;
    }

    public String getMarketDataReference() {
        return marketDataReference;
    }

    public void setMarketDataReference(String marketDataReference) {
        this.marketDataReference = marketDataReference;
    }

    public DayCountConvention getDiscountDayCountConvention() {
        return discountDayCountConvention;
    }

    public void setDiscountDayCountConvention(DayCountConvention discountDayCountConvention) {
        this.discountDayCountConvention = discountDayCountConvention;
    }

    public CompoundingConvention getCompoundingConvention() {
        return compoundingConvention;
    }

    public void setCompoundingConvention(CompoundingConvention compoundingConvention) {
        this.compoundingConvention = compoundingConvention;
    }

    public BatchItemStatus getStatus() {
        return status;
    }

    public void setStatus(BatchItemStatus status) {
        this.status = status;
    }

    public BatchFailureType getFailureType() {
        return failureType;
    }

    public void setFailureType(BatchFailureType failureType) {
        this.failureType = failureType;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BigDecimal getCleanPrice() {
        return cleanPrice;
    }

    public void setCleanPrice(BigDecimal cleanPrice) {
        this.cleanPrice = cleanPrice;
    }

    public BigDecimal getDirtyPrice() {
        return dirtyPrice;
    }

    public void setDirtyPrice(BigDecimal dirtyPrice) {
        this.dirtyPrice = dirtyPrice;
    }

    public BigDecimal getAccruedInterest() {
        return accruedInterest;
    }

    public void setAccruedInterest(BigDecimal accruedInterest) {
        this.accruedInterest = accruedInterest;
    }

    public Integer getFutureCashFlowCount() {
        return futureCashFlowCount;
    }

    public void setFutureCashFlowCount(Integer futureCashFlowCount) {
        this.futureCashFlowCount = futureCashFlowCount;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ValuationRecordEntity other)) {
            return false;
        }
        return id != null && Objects.equals(id, other.id);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
