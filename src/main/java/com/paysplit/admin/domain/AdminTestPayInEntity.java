package com.paysplit.admin.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "admin_test_payins")
public class AdminTestPayInEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "admin_user_id", nullable = false)
    private UUID adminUserId;

    @Column(name = "target_user_id", nullable = false)
    private UUID targetUserId;

    @Column(name = "salary_account_id", nullable = false)
    private UUID salaryAccountId;

    @Column(name = "salary_deposit_id")
    private UUID salaryDepositId;

    @Column(name = "split_execution_id")
    private UUID splitExecutionId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "provider_reference", nullable = false, unique = true, length = 128)
    private String providerReference;

    @Column(name = "sender_name", nullable = false, length = 200)
    private String senderName;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "trigger_auto_split", nullable = false)
    private boolean triggerAutoSplit;

    @Column(nullable = false, length = 32)
    private String status;

    @Column(length = 500)
    private String notes;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AdminTestPayInEntity() {}

    public AdminTestPayInEntity(
            UUID adminUserId,
            UUID targetUserId,
            UUID salaryAccountId,
            UUID salaryDepositId,
            UUID splitExecutionId,
            String idempotencyKey,
            String providerReference,
            String senderName,
            long amountMinor,
            String currencyCode,
            boolean triggerAutoSplit,
            String status,
            String notes) {
        this.adminUserId = adminUserId;
        this.targetUserId = targetUserId;
        this.salaryAccountId = salaryAccountId;
        this.salaryDepositId = salaryDepositId;
        this.splitExecutionId = splitExecutionId;
        this.idempotencyKey = idempotencyKey;
        this.providerReference = providerReference;
        this.senderName = senderName;
        this.amountMinor = amountMinor;
        this.currencyCode = currencyCode;
        this.triggerAutoSplit = triggerAutoSplit;
        this.status = status;
        this.notes = notes;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getAdminUserId() {
        return adminUserId;
    }

    public UUID getTargetUserId() {
        return targetUserId;
    }

    public UUID getSalaryAccountId() {
        return salaryAccountId;
    }

    public UUID getSalaryDepositId() {
        return salaryDepositId;
    }

    public UUID getSplitExecutionId() {
        return splitExecutionId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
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

    public String getCurrencyCode() {
        return currencyCode;
    }

    public boolean isTriggerAutoSplit() {
        return triggerAutoSplit;
    }

    public String getStatus() {
        return status;
    }

    public String getNotes() {
        return notes;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
