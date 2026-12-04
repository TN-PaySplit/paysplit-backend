package com.paysplit.kyc.domain;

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
@Table(name = "kyc_verifications")
public class KycVerificationEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "region_code", nullable = false, length = 16)
    private String regionCode;

    @Column(name = "provider_name", nullable = false, length = 32)
    private String providerName;

    @Column(name = "id_type", nullable = false, length = 32)
    private String idType;

    @Column(name = "id_masked", nullable = false, length = 64)
    private String idMasked;

    @Column(name = "id_hash", nullable = false, length = 64)
    private String idHash;

    @Column(name = "provider_reference", length = 128)
    private String providerReference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private VerificationStatus status;

    @Column(name = "liveness_passed", nullable = false)
    private boolean livenessPassed;

    @Column(name = "liveness_reference", length = 128)
    private String livenessReference;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected KycVerificationEntity() {}

    public KycVerificationEntity(
            UUID userId,
            String regionCode,
            String providerName,
            String idType,
            String idMasked,
            String idHash,
            String providerReference,
            VerificationStatus status,
            String failureReason) {
        Instant now = Instant.now();
        this.userId = userId;
        this.regionCode = regionCode;
        this.providerName = providerName;
        this.idType = idType;
        this.idMasked = idMasked;
        this.idHash = idHash;
        this.providerReference = providerReference;
        this.status = status;
        this.livenessPassed = false;
        this.failureReason = failureReason;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getRegionCode() {
        return regionCode;
    }

    public String getProviderName() {
        return providerName;
    }

    public String getIdType() {
        return idType;
    }

    public String getIdMasked() {
        return idMasked;
    }

    public String getIdHash() {
        return idHash;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public VerificationStatus getStatus() {
        return status;
    }

    public boolean isLivenessPassed() {
        return livenessPassed;
    }

    public String getLivenessReference() {
        return livenessReference;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getVerifiedAt() {
        return verifiedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void updateLivenessOutcome(
            VerificationStatus nextStatus,
            boolean passed,
            String livenessReference,
            String failureReason) {
        Instant now = Instant.now();
        this.status = nextStatus;
        this.livenessPassed = passed;
        this.livenessReference = livenessReference;
        this.failureReason = failureReason;
        if (nextStatus == VerificationStatus.APPROVED) {
            this.verifiedAt = now;
        }
        this.updatedAt = now;
    }

    public void applyWebhookStatus(VerificationStatus nextStatus, String failureReason) {
        Instant now = Instant.now();
        this.status = nextStatus;
        this.failureReason = failureReason;
        if (nextStatus == VerificationStatus.APPROVED) {
            this.livenessPassed = true;
            if (this.verifiedAt == null) {
                this.verifiedAt = now;
            }
        }
        this.updatedAt = now;
    }
}
