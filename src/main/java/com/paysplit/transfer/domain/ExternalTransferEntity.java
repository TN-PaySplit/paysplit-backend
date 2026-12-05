package com.paysplit.transfer.domain;

import com.paysplit.account.domain.TransferStatus;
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
@Table(name = "external_transfers")
public class ExternalTransferEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "execution_id", nullable = false)
    private UUID executionId;

    @Column(name = "execution_item_id", nullable = false, unique = true)
    private UUID executionItemId;

    @Column(name = "beneficiary_id", nullable = false)
    private UUID beneficiaryId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "provider_name", nullable = false, length = 32)
    private String providerName;

    @Column(name = "provider_reference", length = 128)
    private String providerReference;

    @Column(name = "bank_code", nullable = false, length = 32)
    private String bankCode;

    @Column(name = "bank_name", nullable = false, length = 120)
    private String bankName;

    @Column(name = "account_number_snapshot", nullable = false, length = 20)
    private String accountNumberSnapshot;

    @Column(name = "account_name_snapshot", nullable = false, length = 200)
    private String accountNameSnapshot;

    @Column(length = 160)
    private String narration;

    @Column(name = "amount_minor", nullable = false)
    private long amountMinor;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private TransferStatus status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "gateway_message", length = 255)
    private String gatewayMessage;

    @Column(name = "hold_ledger_transaction_id", nullable = false)
    private UUID holdLedgerTransactionId;

    @Column(name = "final_ledger_transaction_id")
    private UUID finalLedgerTransactionId;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "settled_at")
    private Instant settledAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExternalTransferEntity() {}

    public ExternalTransferEntity(
            UUID userId,
            UUID executionId,
            UUID executionItemId,
            UUID beneficiaryId,
            String idempotencyKey,
            String providerName,
            String bankCode,
            String bankName,
            String accountNumberSnapshot,
            String accountNameSnapshot,
            String narration,
            long amountMinor,
            String currencyCode,
            UUID holdLedgerTransactionId) {
        Instant now = Instant.now();
        this.userId = userId;
        this.executionId = executionId;
        this.executionItemId = executionItemId;
        this.beneficiaryId = beneficiaryId;
        this.idempotencyKey = idempotencyKey;
        this.providerName = providerName;
        this.bankCode = bankCode;
        this.bankName = bankName;
        this.accountNumberSnapshot = accountNumberSnapshot;
        this.accountNameSnapshot = accountNameSnapshot;
        this.narration = narration;
        this.amountMinor = amountMinor;
        this.currencyCode = currencyCode;
        this.status = TransferStatus.INITIATED;
        this.attemptCount = 0;
        this.holdLedgerTransactionId = holdLedgerTransactionId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void markAttempted(TransferStatus nextStatus, String providerReference, String message) {
        Instant now = Instant.now();
        this.attemptCount += 1;
        this.status = nextStatus;
        if (providerReference != null && !providerReference.isBlank()) {
            this.providerReference = providerReference;
        }
        this.gatewayMessage = truncate(message, 255);
        this.lastCheckedAt = now;
        this.updatedAt = now;
    }

    public void markSettled(String providerReference, String message, UUID finalLedgerTransactionId) {
        Instant now = Instant.now();
        this.status = TransferStatus.SUCCESS;
        if (providerReference != null && !providerReference.isBlank()) {
            this.providerReference = providerReference;
        }
        this.gatewayMessage = truncate(message, 255);
        this.finalLedgerTransactionId = finalLedgerTransactionId;
        this.lastCheckedAt = now;
        this.settledAt = now;
        this.updatedAt = now;
    }

    public void markReversed(
            TransferStatus terminalStatus,
            String providerReference,
            String message,
            UUID finalLedgerTransactionId) {
        Instant now = Instant.now();
        this.status = terminalStatus;
        if (providerReference != null && !providerReference.isBlank()) {
            this.providerReference = providerReference;
        }
        this.gatewayMessage = truncate(message, 255);
        this.finalLedgerTransactionId = finalLedgerTransactionId;
        this.lastCheckedAt = now;
        this.updatedAt = now;
    }

    public void touchChecked() {
        Instant now = Instant.now();
        this.lastCheckedAt = now;
        this.updatedAt = now;
    }

    private static String truncate(String val, int max) {
        if (val == null) {
            return null;
        }
        return val.length() <= max ? val : val.substring(0, max);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getExecutionId() {
        return executionId;
    }

    public UUID getExecutionItemId() {
        return executionItemId;
    }

    public UUID getBeneficiaryId() {
        return beneficiaryId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getProviderName() {
        return providerName;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public String getBankCode() {
        return bankCode;
    }

    public String getBankName() {
        return bankName;
    }

    public String getAccountNumberSnapshot() {
        return accountNumberSnapshot;
    }

    public String getAccountNameSnapshot() {
        return accountNameSnapshot;
    }

    public String getNarration() {
        return narration;
    }

    public long getAmountMinor() {
        return amountMinor;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public TransferStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public String getGatewayMessage() {
        return gatewayMessage;
    }

    public UUID getHoldLedgerTransactionId() {
        return holdLedgerTransactionId;
    }

    public UUID getFinalLedgerTransactionId() {
        return finalLedgerTransactionId;
    }

    public Instant getLastCheckedAt() {
        return lastCheckedAt;
    }

    public Instant getSettledAt() {
        return settledAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
