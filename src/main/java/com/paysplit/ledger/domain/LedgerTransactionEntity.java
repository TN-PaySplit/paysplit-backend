package com.paysplit.ledger.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "ledger_transactions")
public class LedgerTransactionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "transaction_type", nullable = false, length = 40)
    private LedgerTransactionType transactionType;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(name = "reference_code", nullable = false, unique = true, length = 64)
    private String referenceCode;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> metadata;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected LedgerTransactionEntity() {}

    public LedgerTransactionEntity(
            String idempotencyKey,
            LedgerTransactionType transactionType,
            String description,
            String referenceCode,
            Map<String, Object> metadata) {
        this.idempotencyKey = idempotencyKey;
        this.transactionType = transactionType;
        this.description = description;
        this.referenceCode = referenceCode;
        this.metadata = metadata == null ? Map.of() : metadata;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public LedgerTransactionType getTransactionType() {
        return transactionType;
    }

    public String getDescription() {
        return description;
    }

    public String getReferenceCode() {
        return referenceCode;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
