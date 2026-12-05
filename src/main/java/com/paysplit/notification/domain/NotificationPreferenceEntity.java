package com.paysplit.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification_preferences")
public class NotificationPreferenceEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "email_salary_received", nullable = false)
    private boolean emailSalaryReceived;

    @Column(name = "email_split_completed", nullable = false)
    private boolean emailSplitCompleted;

    @Column(name = "email_transfer_failed", nullable = false)
    private boolean emailTransferFailed;

    @Column(name = "email_payday_reminder", nullable = false)
    private boolean emailPaydayReminder;

    @Column(name = "email_monthly_summary", nullable = false)
    private boolean emailMonthlySummary;

    @Column(name = "in_app_enabled", nullable = false)
    private boolean inAppEnabled;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected NotificationPreferenceEntity() {}

    public NotificationPreferenceEntity(UUID userId) {
        this.userId = userId;
        this.emailSalaryReceived = true;
        this.emailSplitCompleted = true;
        this.emailTransferFailed = true;
        this.emailPaydayReminder = true;
        this.emailMonthlySummary = true;
        this.inAppEnabled = true;
        this.updatedAt = Instant.now();
    }

    public void update(
            boolean emailSalaryReceived,
            boolean emailSplitCompleted,
            boolean emailTransferFailed,
            boolean emailPaydayReminder,
            boolean emailMonthlySummary,
            boolean inAppEnabled) {
        this.emailSalaryReceived = emailSalaryReceived;
        this.emailSplitCompleted = emailSplitCompleted;
        this.emailTransferFailed = emailTransferFailed;
        this.emailPaydayReminder = emailPaydayReminder;
        this.emailMonthlySummary = emailMonthlySummary;
        this.inAppEnabled = inAppEnabled;
        this.updatedAt = Instant.now();
    }

    public UUID getUserId() {
        return userId;
    }

    public boolean isEmailSalaryReceived() {
        return emailSalaryReceived;
    }

    public boolean isEmailSplitCompleted() {
        return emailSplitCompleted;
    }

    public boolean isEmailTransferFailed() {
        return emailTransferFailed;
    }

    public boolean isEmailPaydayReminder() {
        return emailPaydayReminder;
    }

    public boolean isEmailMonthlySummary() {
        return emailMonthlySummary;
    }

    public boolean isInAppEnabled() {
        return inAppEnabled;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
