package com.bondx.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * JPA entity mapped to the {@code bonds} PostgreSQL table.
 */
@Entity
@Table(name = "bonds")
public class BondEntity {

    @Id
    @Column(name = "bond_id", nullable = false, length = 64)
    private String bondId;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "issuer", nullable = false, length = 255)
    private String issuer;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "face_value", nullable = false, precision = 38, scale = 12)
    private BigDecimal faceValue;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "maturity_date", nullable = false)
    private LocalDate maturityDate;

    @Embedded
    private BondTermsEmbeddable bondTerms;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected BondEntity() {
    }

    public BondEntity(
            String bondId,
            String name,
            String issuer,
            String currency,
            BigDecimal faceValue,
            LocalDate issueDate,
            LocalDate maturityDate,
            BondTermsEmbeddable bondTerms,
            Instant createdAt) {
        this.bondId = bondId;
        this.name = name;
        this.issuer = issuer;
        this.currency = currency;
        this.faceValue = faceValue;
        this.issueDate = issueDate;
        this.maturityDate = maturityDate;
        this.bondTerms = bondTerms;
        this.createdAt = createdAt;
    }

    @PrePersist
    void ensureCreatedAt() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public String getBondId() {
        return bondId;
    }

    public void setBondId(String bondId) {
        this.bondId = bondId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public BigDecimal getFaceValue() {
        return faceValue;
    }

    public void setFaceValue(BigDecimal faceValue) {
        this.faceValue = faceValue;
    }

    public LocalDate getIssueDate() {
        return issueDate;
    }

    public void setIssueDate(LocalDate issueDate) {
        this.issueDate = issueDate;
    }

    public LocalDate getMaturityDate() {
        return maturityDate;
    }

    public void setMaturityDate(LocalDate maturityDate) {
        this.maturityDate = maturityDate;
    }

    public BondTermsEmbeddable getBondTerms() {
        return bondTerms;
    }

    public void setBondTerms(BondTermsEmbeddable bondTerms) {
        this.bondTerms = bondTerms;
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
        if (!(o instanceof BondEntity other)) {
            return false;
        }
        return bondId != null && Objects.equals(bondId, other.bondId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
