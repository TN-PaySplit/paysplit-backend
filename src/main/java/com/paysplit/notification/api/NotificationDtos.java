package com.paysplit.notification.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class NotificationDtos {

    private NotificationDtos() {}

    public record NotificationItemDto(
            UUID id,
            String type,
            String title,
            String message,
            String actionUrl,
            boolean read,
            Instant readAt,
            Instant createdAt) {}

    public record NotificationListResponse(
            long unreadCount, List<NotificationItemDto> items) {}

    public record NotificationPreferenceDto(
            boolean emailSalaryReceived,
            boolean emailSplitCompleted,
            boolean emailTransferFailed,
            boolean emailPaydayReminder,
            boolean emailMonthlySummary,
            boolean inAppEnabled,
            Instant updatedAt) {}

    public record UpdateNotificationPreferencesRequest(
            boolean emailSalaryReceived,
            boolean emailSplitCompleted,
            boolean emailTransferFailed,
            boolean emailPaydayReminder,
            boolean emailMonthlySummary,
            boolean inAppEnabled) {}
}
