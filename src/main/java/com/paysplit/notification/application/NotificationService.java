package com.paysplit.notification.application;

import com.paysplit.audit.AuditLogService;
import com.paysplit.common.web.ApiException;
import com.paysplit.notification.api.NotificationDtos.NotificationItemDto;
import com.paysplit.notification.api.NotificationDtos.NotificationListResponse;
import com.paysplit.notification.api.NotificationDtos.NotificationPreferenceDto;
import com.paysplit.notification.api.NotificationDtos.UpdateNotificationPreferencesRequest;
import com.paysplit.notification.domain.NotificationEntity;
import com.paysplit.notification.domain.NotificationPreferenceEntity;
import com.paysplit.notification.domain.NotificationPreferenceRepository;
import com.paysplit.notification.domain.NotificationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final AuditLogService auditLogService;

    public NotificationService(
            NotificationRepository notificationRepository,
            NotificationPreferenceRepository preferenceRepository,
            AuditLogService auditLogService) {
        this.notificationRepository = notificationRepository;
        this.preferenceRepository = preferenceRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional
    public void createInAppNotification(
            UUID userId,
            String type,
            String title,
            String message,
            String actionUrl,
            Map<String, Object> metadata) {
        boolean enabled = preferenceRepository.findById(userId)
                .map(NotificationPreferenceEntity::isInAppEnabled)
                .orElse(true);
        if (!enabled) {
            return;
        }
        notificationRepository.save(new NotificationEntity(
                userId, type, title, message, actionUrl, metadata));
    }

    @Transactional(readOnly = true)
    public boolean isEmailCategoryEnabled(UUID userId, String category) {
        NotificationPreferenceEntity prefs = preferenceRepository.findById(userId).orElse(null);
        if (prefs == null) {
            return true;
        }
        return switch (category) {
            case "salary-received" -> prefs.isEmailSalaryReceived();
            case "split-summary" -> prefs.isEmailSplitCompleted();
            case "transfer-failed" -> prefs.isEmailTransferFailed();
            case "salary-reminder" -> prefs.isEmailPaydayReminder();
            case "monthly-summary" -> prefs.isEmailMonthlySummary();
            default -> true;
        };
    }

    @Transactional(readOnly = true)
    public NotificationListResponse listNotifications(UUID userId, int limit) {
        int boundedLimit = Math.min(Math.max(limit, 1), 50);
        long unreadCount = notificationRepository.countByUserIdAndReadAtIsNull(userId);
        List<NotificationItemDto> items = notificationRepository
                .findAllByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, boundedLimit))
                .stream()
                .map(NotificationService::toDto)
                .toList();
        return new NotificationListResponse(unreadCount, items);
    }

    @Transactional
    public NotificationItemDto markRead(UUID userId, UUID notificationId) {
        NotificationEntity entity = notificationRepository.findByIdAndUserId(notificationId, userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "NOTIFICATION_NOT_FOUND",
                        "Notification not found"));
        entity.markRead();
        notificationRepository.save(entity);
        return toDto(entity);
    }

    @Transactional
    public Map<String, Object> markAllRead(UUID userId) {
        int updated = notificationRepository.markAllReadByUserId(userId, Instant.now());
        return Map.of("markedRead", updated);
    }

    @Transactional(readOnly = true)
    public NotificationPreferenceDto getPreferences(UUID userId) {
        NotificationPreferenceEntity prefs = preferenceRepository.findById(userId)
                .orElseGet(() -> new NotificationPreferenceEntity(userId));
        return toPreferenceDto(prefs);
    }

    @Transactional
    public NotificationPreferenceDto updatePreferences(
            UUID userId,
            UpdateNotificationPreferencesRequest request,
            String ipAddress,
            String userAgent) {
        NotificationPreferenceEntity prefs = preferenceRepository.findById(userId)
                .orElseGet(() -> new NotificationPreferenceEntity(userId));
        prefs.update(
                request.emailSalaryReceived(),
                request.emailSplitCompleted(),
                request.emailTransferFailed(),
                request.emailPaydayReminder(),
                request.emailMonthlySummary(),
                request.inAppEnabled());
        prefs = preferenceRepository.save(prefs);

        auditLogService.record(
                userId,
                "CUSTOMER",
                "NOTIFICATION_PREFERENCES_UPDATED",
                "NOTIFICATION_PREFERENCES",
                userId.toString(),
                Map.of(
                        "inAppEnabled", prefs.isInAppEnabled(),
                        "emailSplitCompleted", prefs.isEmailSplitCompleted()),
                ipAddress,
                userAgent);

        return toPreferenceDto(prefs);
    }

    public static NotificationItemDto toDto(NotificationEntity entity) {
        return new NotificationItemDto(
                entity.getId(),
                entity.getType(),
                entity.getTitle(),
                entity.getMessage(),
                entity.getActionUrl(),
                entity.getReadAt() != null,
                entity.getReadAt(),
                entity.getCreatedAt());
    }

    private static NotificationPreferenceDto toPreferenceDto(NotificationPreferenceEntity prefs) {
        return new NotificationPreferenceDto(
                prefs.isEmailSalaryReceived(),
                prefs.isEmailSplitCompleted(),
                prefs.isEmailTransferFailed(),
                prefs.isEmailPaydayReminder(),
                prefs.isEmailMonthlySummary(),
                prefs.isInAppEnabled(),
                prefs.getUpdatedAt());
    }
}
