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
@Table(name = "split_execution_items")
public class SplitExecutionItemEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "execution_id", nullable = false)
    private UUID executionId;

    @Column(name = "split_rule_id")
    private UUID splitRuleId;

    @Column(name = "rule_name_snapshot", nullable = false, length = 100)
    private String ruleNameSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "destination_type", nullable = false, length = 20)
    private SplitDestinationType destinationType;

    @Column(name = "destination_id", nullable = false)
    private UUID destinationId;

    @Column(name = "destination_name_snapshot", nullable = false, length = 200)
    private String destinationNameSnapshot;

    @Column(name = "destination_subtitle_snapshot", length = 200)
    private String destinationSubtitleSnapshot;

    @Enumerated(EnumType.STRING)
    @Column(name = "allocation_type_snapshot", nullable = false, length = 20)
    private SplitAllocationType allocationTypeSnapshot;

    @Column(name = "allocation_value_snapshot", nullable = false)
    private long allocationValueSnapshot;

    @Column(name = "priority_snapshot", nullable = false)
    private short prioritySnapshot;

    @Column(name = "requested_amount_minor", nullable = false)
    private long requestedAmountMinor;

    @Column(name = "allocated_amount_minor", nullable = false)
    private long allocatedAmountMinor;

    @Column(name = "available_at_evaluation_minor", nullable = false)
    private long availableAtEvaluationMinor;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 36)
    private SplitExecutionItemStatus status;

    @Column(name = "skip_or_failure_reason", length = 255)
    private String skipOrFailureReason;

    @Column(name = "ledger_transaction_id")
    private UUID ledgerTransactionId;

    @Column(name = "settlement_ledger_transaction_id")
    private UUID settlementLedgerTransactionId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SplitExecutionItemEntity() {}

    public SplitExecutionItemEntity(
            UUID executionId,
            UUID splitRuleId,
            String ruleNameSnapshot,
            SplitDestinationType destinationType,
            UUID destinationId,
            String destinationNameSnapshot,
            String destinationSubtitleSnapshot,
            SplitAllocationType allocationTypeSnapshot,
            long allocationValueSnapshot,
            short prioritySnapshot,
            long requestedAmountMinor,
            long allocatedAmountMinor,
            long availableAtEvaluationMinor,
            String currencyCode,
            SplitExecutionItemStatus status,
            String skipOrFailureReason,
            UUID ledgerTransactionId) {
        Instant now = Instant.now();
        this.executionId = executionId;
        this.splitRuleId = splitRuleId;
        this.ruleNameSnapshot = ruleNameSnapshot;
        this.destinationType = destinationType;
        this.destinationId = destinationId;
        this.destinationNameSnapshot = destinationNameSnapshot;
        this.destinationSubtitleSnapshot = destinationSubtitleSnapshot;
        this.allocationTypeSnapshot = allocationTypeSnapshot;
        this.allocationValueSnapshot = allocationValueSnapshot;
        this.prioritySnapshot = prioritySnapshot;
        this.requestedAmountMinor = requestedAmountMinor;
        this.allocatedAmountMinor = allocatedAmountMinor;
        this.availableAtEvaluationMinor = availableAtEvaluationMinor;
        this.currencyCode = currencyCode;
        this.status = status;
        this.skipOrFailureReason = skipOrFailureReason;
        this.ledgerTransactionId = ledgerTransactionId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void markSettled(UUID settlementLedgerTransactionId) {
        this.status = SplitExecutionItemStatus.COMPLETED;
        this.settlementLedgerTransactionId = settlementLedgerTransactionId;
        this.skipOrFailureReason = null;
        this.updatedAt = Instant.now();
    }

    public void markTransferInFlight(SplitExecutionItemStatus status, String message) {
        this.status = status;
        this.skipOrFailureReason = message;
        this.updatedAt = Instant.now();
    }

    public void markReversedOrFailed(
            SplitExecutionItemStatus terminalStatus,
            String reason,
            UUID reversalLedgerTransactionId) {
        this.status = terminalStatus;
        this.allocatedAmountMinor = 0L;
        this.skipOrFailureReason = reason;
        this.settlementLedgerTransactionId = reversalLedgerTransactionId;
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getExecutionId() {
        return executionId;
    }

    public UUID getSplitRuleId() {
        return splitRuleId;
    }

    public String getRuleNameSnapshot() {
        return ruleNameSnapshot;
    }

    public SplitDestinationType getDestinationType() {
        return destinationType;
    }

    public UUID getDestinationId() {
        return destinationId;
    }

    public String getDestinationNameSnapshot() {
        return destinationNameSnapshot;
    }

    public String getDestinationSubtitleSnapshot() {
        return destinationSubtitleSnapshot;
    }

    public SplitAllocationType getAllocationTypeSnapshot() {
        return allocationTypeSnapshot;
    }

    public long getAllocationValueSnapshot() {
        return allocationValueSnapshot;
    }

    public short getPrioritySnapshot() {
        return prioritySnapshot;
    }

    public long getRequestedAmountMinor() {
        return requestedAmountMinor;
    }

    public long getAllocatedAmountMinor() {
        return allocatedAmountMinor;
    }

    public long getAvailableAtEvaluationMinor() {
        return availableAtEvaluationMinor;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public SplitExecutionItemStatus getStatus() {
        return status;
    }

    public String getSkipOrFailureReason() {
        return skipOrFailureReason;
    }

    public UUID getLedgerTransactionId() {
        return ledgerTransactionId;
    }

    public UUID getSettlementLedgerTransactionId() {
        return settlementLedgerTransactionId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
