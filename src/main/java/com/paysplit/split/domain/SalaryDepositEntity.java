package com.paysplit.split.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "salary_deposits")
public class SalaryDepositEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "salary_account_id", nullable = false)
    private UUID salaryAccountId;

    @Column(name = "provider_name", nullable = false, length = 32)
    private String providerName;

    @Column(name = "provider_reference", nullable = false, unique = true, length = 128)
    private String providerReference;

    @Column(name = "sender_name", length = 200)
    private String senderName;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(name = "unallocated_amount_minor", nullable = false)
    private long unallocatedAmountMinor;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "ledger_transaction_id", nullable = false, unique = true)
    private UUID ledgerTransactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private SalaryDepositStatus status;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SalaryDepositEntity() {}

    public SalaryDepositEntity(
            UUID userId,
            UUID salaryAccountId,
            String providerName,
            String providerReference,
            String senderName,
            long amountMinor,
            String currencyCode,
            UUID ledgerTransactionId,
            Instant receivedAt) {
        Instant now = Instant.now();
        this.userId = userId;
        this.salaryAccountId = salaryAccountId;
        this.providerName = providerName;
        this.providerReference = providerReference;
        this.senderName = senderName;
        this.amountMinor = amountMinor;
        this.unallocatedAmountMinor = amountMinor;
        this.currencyCode = currencyCode;
        this.ledgerTransactionId = ledgerTransactionId;
        this.status = SalaryDepositStatus.CONFIRMED;
        this.receivedAt = receivedAt != null ? receivedAt : now;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void allocateAmount(long allocatedMinor) {
        if (allocatedMinor < 0L || allocatedMinor > this.unallocatedAmountMinor) {
            throw new IllegalArgumentException("Invalid allocation amount against deposit");
        }
        this.unallocatedAmountMinor -= allocatedMinor;
        refreshStatus();
    }

    public void restoreUnallocatedAmount(long restoredMinor) {
        if (restoredMinor <= 0L) {
            return;
        }
        this.unallocatedAmountMinor = Math.min(this.amountMinor, this.unallocatedAmountMinor + restoredMinor);
        refreshStatus();
    }

    private void refreshStatus() {
        if (this.unallocatedAmountMinor == 0L) {
            this.status = SalaryDepositStatus.ALLOCATED;
        } else if (this.unallocatedAmountMinor < this.amountMinor) {
            this.status = SalaryDepositStatus.PARTIALLY_ALLOCATED;
        } else {
            this.status = SalaryDepositStatus.CONFIRMED;
        }
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSalaryAccountId() {
        return salaryAccountId;
    }

    public String getProviderName() {
        return providerName;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public String getSenderName() {
        return senderName;
    }

    public long getAmountMinor() {
        return amountMinor;
    }

    public long getUnallocatedAmountMinor() {
        return unallocatedAmountMinor;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public UUID getLedgerTransactionId() {
        return ledgerTransactionId;
    }

    public SalaryDepositStatus getStatus() {
        return status;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
