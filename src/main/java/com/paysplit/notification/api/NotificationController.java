package com.paysplit.notification.api;

import com.paysplit.notification.api.NotificationDtos.NotificationItemDto;
import com.paysplit.notification.api.NotificationDtos.NotificationListResponse;
import com.paysplit.notification.api.NotificationDtos.NotificationPreferenceDto;
import com.paysplit.notification.api.NotificationDtos.UpdateNotificationPreferencesRequest;
import com.paysplit.notification.application.NotificationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    public NotificationListResponse listNotifications(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "limit", defaultValue = "20") int limit) {
        return notificationService.listNotifications(UUID.fromString(jwt.getSubject()), limit);
    }

    @PostMapping("/{notificationId}/read")
    public NotificationItemDto markRead(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID notificationId) {
        return notificationService.markRead(UUID.fromString(jwt.getSubject()), notificationId);
    }

    @PostMapping("/read-all")
    public Map<String, Object> markAllRead(@AuthenticationPrincipal Jwt jwt) {
        return notificationService.markAllRead(UUID.fromString(jwt.getSubject()));
    }

    @GetMapping("/preferences")
    public NotificationPreferenceDto getPreferences(@AuthenticationPrincipal Jwt jwt) {
        return notificationService.getPreferences(UUID.fromString(jwt.getSubject()));
    }

    @PatchMapping("/preferences")
    public NotificationPreferenceDto updatePreferences(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateNotificationPreferencesRequest request,
            HttpServletRequest httpRequest) {
        return notificationService.updatePreferences(
                UUID.fromString(jwt.getSubject()),
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
