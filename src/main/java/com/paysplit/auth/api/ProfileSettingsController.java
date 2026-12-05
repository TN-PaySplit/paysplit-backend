package com.paysplit.auth.api;

import com.paysplit.auth.api.AuthDtos.MessageResponse;
import com.paysplit.auth.api.ProfileSettingsDtos.ChangePasswordRequest;
import com.paysplit.auth.api.ProfileSettingsDtos.ProfileSettingsResponse;
import com.paysplit.auth.api.ProfileSettingsDtos.UpdateProfileSettingsRequest;
import com.paysplit.auth.application.ProfileSettingsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/profile")
public class ProfileSettingsController {

    private final ProfileSettingsService profileSettingsService;

    public ProfileSettingsController(ProfileSettingsService profileSettingsService) {
        this.profileSettingsService = profileSettingsService;
    }

    @GetMapping
    public ProfileSettingsResponse getProfile(@AuthenticationPrincipal Jwt jwt) {
        return profileSettingsService.getProfile(UUID.fromString(jwt.getSubject()));
    }

    @PatchMapping
    public ProfileSettingsResponse updateProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateProfileSettingsRequest request,
            HttpServletRequest httpRequest) {
        return profileSettingsService.updateProfile(
                UUID.fromString(jwt.getSubject()),
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/change-password")
    public MessageResponse changePassword(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest httpRequest) {
        return profileSettingsService.changePassword(
                UUID.fromString(jwt.getSubject()),
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @GetMapping("/export")
    public ResponseEntity<Map<String, Object>> exportData(
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest httpRequest) {
        Map<String, Object> data = profileSettingsService.exportUserData(
                UUID.fromString(jwt.getSubject()),
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"paysplit-user-data.json\"")
                .body(data);
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
