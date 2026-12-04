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
@Table(name = "beneficiaries")
public class BeneficiaryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "bank_code", nullable = false, length = 32)
    private String bankCode;

    @Column(name = "bank_name", nullable = false, length = 120)
    private String bankName;

    @Column(name = "account_number", nullable = false, length = 20)
    private String accountNumber;

    @Column(name = "account_name", nullable = false, length = 200)
    private String accountName;

    @Column(nullable = false, length = 32)
    private String category;

    @Column(length = 120)
    private String narration;

    @Column(name = "provider_recipient_code", length = 128)
    private String providerRecipientCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private BeneficiaryStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected BeneficiaryEntity() {}

    public BeneficiaryEntity(
            UUID userId,
            String bankCode,
            String bankName,
            String accountNumber,
            String accountName,
            String category,
            String narration,
            String providerRecipientCode) {
        this.userId = userId;
        this.bankCode = bankCode;
        this.bankName = bankName;
        this.accountNumber = accountNumber;
        this.accountName = accountName;
        this.category = category;
        this.narration = narration;
        this.providerRecipientCode = providerRecipientCode;
        this.status = BeneficiaryStatus.ACTIVE;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void updateDetails(String category, String narration, BeneficiaryStatus status) {
        if (category != null) {
            this.category = category;
        }
        this.narration = narration;
        if (status != null && status != BeneficiaryStatus.DELETED) {
            this.status = status;
        }
        this.updatedAt = Instant.now();
    }

    public void markDeleted() {
        this.status = BeneficiaryStatus.DELETED;
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getBankCode() {
        return bankCode;
    }

    public String getBankName() {
        return bankName;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public String getAccountName() {
        return accountName;
    }

    public String getCategory() {
        return category;
    }

    public String getNarration() {
        return narration;
    }

    public String getProviderRecipientCode() {
        return providerRecipientCode;
    }

    public BeneficiaryStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
