package com.paysplit.transfer.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
@Table(name = "webhook_events")
public class WebhookEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 32)
    private String provider;

    @Column(name = "provider_event_id", nullable = false, length = 160)
    private String providerEventId;

    @Column(name = "event_type", nullable = false, length = 80)
    private String eventType;

    @Column(name = "payload_hash", nullable = false, length = 64)
    private String payloadHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "raw_payload", nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> rawPayload;

    @Column(nullable = false, length = 24)
    private String status;

    @Column(name = "error_message", length = 255)
    private String errorMessage;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    protected WebhookEventEntity() {}

    public WebhookEventEntity(
            String provider,
            String providerEventId,
            String eventType,
            String payloadHash,
            Map<String, Object> rawPayload,
            String status) {
        Instant now = Instant.now();
        this.provider = provider;
        this.providerEventId = providerEventId;
        this.eventType = eventType;
        this.payloadHash = payloadHash;
        this.rawPayload = rawPayload == null ? Map.of() : rawPayload;
        this.status = status;
        this.receivedAt = now;
        this.processedAt = "PROCESSED".equals(status) || "IGNORED".equals(status) ? now : null;
    }

    public void markProcessed(String status, String errorMessage) {
        this.status = status;
        this.errorMessage = errorMessage;
        this.processedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getProvider() {
        return provider;
    }

    public String getProviderEventId() {
        return providerEventId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayloadHash() {
        return payloadHash;
    }

    public Map<String, Object> getRawPayload() {
        return rawPayload;
    }

    public String getStatus() {
        return status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
