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
@Table(name = "split_executions")
public class SplitExecutionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "salary_deposit_id", nullable = false)
    private UUID salaryDepositId;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 24)
    private SplitExecutionTrigger triggerType;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 128)
    private String idempotencyKey;

    @Column(name = "base_salary_minor", nullable = false)
    private long baseSalaryMinor;

    @Column(name = "available_before_minor", nullable = false)
    private long availableBeforeMinor;

    @Column(name = "total_allocated_minor", nullable = false)
    private long totalAllocatedMinor;

    @Column(name = "remainder_minor", nullable = false)
    private long remainderMinor;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private SplitExecutionStatus status;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SplitExecutionEntity() {}

    public SplitExecutionEntity(
            UUID userId,
            UUID salaryDepositId,
            SplitExecutionTrigger triggerType,
            String idempotencyKey,
            long baseSalaryMinor,
            long availableBeforeMinor,
            String currencyCode) {
        Instant now = Instant.now();
        this.userId = userId;
        this.salaryDepositId = salaryDepositId;
        this.triggerType = triggerType;
        this.idempotencyKey = idempotencyKey;
        this.baseSalaryMinor = baseSalaryMinor;
        this.availableBeforeMinor = availableBeforeMinor;
        this.totalAllocatedMinor = 0L;
        this.remainderMinor = availableBeforeMinor;
        this.currencyCode = currencyCode;
        this.status = SplitExecutionStatus.PENDING;
        this.startedAt = now;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateTotalsAndStatus(
            long totalAllocatedMinor,
            long remainderMinor,
            SplitExecutionStatus status,
            String failureReason,
            Instant completedAt) {
        this.totalAllocatedMinor = totalAllocatedMinor;
        this.remainderMinor = remainderMinor;
        this.status = status;
        this.failureReason = failureReason;
        this.completedAt = completedAt;
        this.updatedAt = Instant.now();
    }

    public void updateStatus(SplitExecutionStatus status, String failureReason) {
        this.status = status;
        this.failureReason = failureReason;
        if (status == SplitExecutionStatus.COMPLETED
                || status == SplitExecutionStatus.PARTIALLY_COMPLETED
                || status == SplitExecutionStatus.FAILED) {
            if (this.completedAt == null) {
                this.completedAt = Instant.now();
            }
        }
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSalaryDepositId() {
        return salaryDepositId;
    }

    public SplitExecutionTrigger getTriggerType() {
        return triggerType;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public long getBaseSalaryMinor() {
        return baseSalaryMinor;
    }

    public long getAvailableBeforeMinor() {
        return availableBeforeMinor;
    }

    public long getTotalAllocatedMinor() {
        return totalAllocatedMinor;
    }

    public long getRemainderMinor() {
        return remainderMinor;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public SplitExecutionStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
