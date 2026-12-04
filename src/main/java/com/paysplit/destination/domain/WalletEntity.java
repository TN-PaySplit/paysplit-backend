package com.paysplit.destination.domain;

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
@Table(name = "wallets")
public class WalletEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private WalletCategory category;

    @Column(name = "accent_color", nullable = false, length = 16)
    private String accentColor;

    @Column(name = "target_amount_minor")
    private Long targetAmountMinor;

    @Column(name = "ledger_account_id", nullable = false, unique = true)
    private UUID ledgerAccountId;

    @Column(nullable = false)
    private boolean archived;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WalletEntity() {}

    public WalletEntity(
            UUID userId,
            String name,
            WalletCategory category,
            String accentColor,
            Long targetAmountMinor,
            UUID ledgerAccountId) {
        this.userId = userId;
        this.name = name;
        this.category = category;
        this.accentColor = accentColor;
        this.targetAmountMinor = targetAmountMinor;
        this.ledgerAccountId = ledgerAccountId;
        this.archived = false;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateDetails(
            String name,
            WalletCategory category,
            String accentColor,
            Long targetAmountMinor) {
        this.name = name;
        this.category = category;
        this.accentColor = accentColor;
        this.targetAmountMinor = targetAmountMinor;
        this.updatedAt = Instant.now();
    }

    public void archive() {
        this.archived = true;
        this.updatedAt = Instant.now();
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

    public WalletCategory getCategory() {
        return category;
    }

    public String getAccentColor() {
        return accentColor;
    }

    public Long getTargetAmountMinor() {
        return targetAmountMinor;
    }

    public UUID getLedgerAccountId() {
        return ledgerAccountId;
    }

    public boolean isArchived() {
        return archived;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
