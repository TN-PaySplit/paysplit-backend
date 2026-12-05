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
@Table(name = "split_rules")
public class SplitRuleEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "destination_type", nullable = false, length = 20)
    private SplitDestinationType destinationType;

    @Column(name = "destination_id", nullable = false)
    private UUID destinationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "allocation_type", nullable = false, length = 20)
    private SplitAllocationType allocationType;

    @Column(name = "fixed_amount_minor")
    private Long fixedAmountMinor;

    @Column(name = "percentage_bps")
    private Integer percentageBps;

    @Column(nullable = false)
    private Short priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SplitRuleStatus status;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    protected SplitRuleEntity() {}

    public SplitRuleEntity(
            UUID userId,
            String name,
            SplitDestinationType destinationType,
            UUID destinationId,
            SplitAllocationType allocationType,
            Long fixedAmountMinor,
            Integer percentageBps,
            short priority,
            SplitRuleStatus status,
            String currencyCode) {
        Instant now = Instant.now();
        this.userId = userId;
        this.name = name;
        this.destinationType = destinationType;
        this.destinationId = destinationId;
        this.allocationType = allocationType;
        this.fixedAmountMinor = fixedAmountMinor;
        this.percentageBps = percentageBps;
        this.priority = priority;
        this.status = status;
        this.currencyCode = currencyCode;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateConfiguration(
            String name,
            SplitAllocationType allocationType,
            Long fixedAmountMinor,
            Integer percentageBps,
            short priority,
            SplitRuleStatus status) {
        this.name = name;
        this.allocationType = allocationType;
        this.fixedAmountMinor = fixedAmountMinor;
        this.percentageBps = percentageBps;
        this.priority = priority;
        if (status != null) {
            this.status = status;
        }
        this.updatedAt = Instant.now();
    }

    public void updateStatus(SplitRuleStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public void softDelete() {
        Instant now = Instant.now();
        this.deletedAt = now;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public SplitDestinationType getDestinationType() {
        return destinationType;
    }

    public UUID getDestinationId() {
        return destinationId;
    }

    public SplitAllocationType getAllocationType() {
        return allocationType;
    }

    public Long getFixedAmountMinor() {
        return fixedAmountMinor;
    }

    public Integer getPercentageBps() {
        return percentageBps;
    }

    public Short getPriority() {
        return priority;
    }

    public SplitRuleStatus getStatus() {
        return status;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }
}
