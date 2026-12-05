package com.paysplit.admin.api;

import com.paysplit.admin.api.AdminDtos.AdminAuditLogPageResponse;
import com.paysplit.admin.api.AdminDtos.AdminKycReviewRequest;
import com.paysplit.admin.api.AdminDtos.AdminOverviewResponse;
import com.paysplit.admin.api.AdminDtos.AdminSystemStatusResponse;
import com.paysplit.admin.api.AdminDtos.AdminTestPayInDto;
import com.paysplit.admin.api.AdminDtos.AdminTestPayInPageResponse;
import com.paysplit.admin.api.AdminDtos.AdminTransactionsPageResponse;
import com.paysplit.admin.api.AdminDtos.AdminUserDetailResponse;
import com.paysplit.admin.api.AdminDtos.AdminUsersPageResponse;
import com.paysplit.admin.api.AdminDtos.SimulateSalaryPayInRequest;
import com.paysplit.admin.api.AdminDtos.UpdateUserStatusRequest;
import com.paysplit.admin.application.AdminOperationsService;
import com.paysplit.auth.api.AuthDtos.MessageResponse;
import com.paysplit.auth.api.ProfileSettingsDtos.ChangePasswordRequest;
import com.paysplit.auth.api.ProfileSettingsDtos.ProfileSettingsResponse;
import com.paysplit.auth.api.ProfileSettingsDtos.UpdateProfileSettingsRequest;
import com.paysplit.auth.application.ProfileSettingsService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminOperationsController {

    private final AdminOperationsService adminOperationsService;
    private final ProfileSettingsService profileSettingsService;

    public AdminOperationsController(
            AdminOperationsService adminOperationsService,
            ProfileSettingsService profileSettingsService) {
        this.adminOperationsService = adminOperationsService;
        this.profileSettingsService = profileSettingsService;
    }

    @GetMapping("/overview")
    public AdminOverviewResponse getOverview() {
        return adminOperationsService.getOverview();
    }

    @GetMapping("/users")
    public AdminUsersPageResponse listUsers(
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "kycStatus", required = false) String kycStatus,
            @RequestParam(name = "accountStatus", required = false) String accountStatus,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size) {
        return adminOperationsService.listUsers(search, kycStatus, accountStatus, page, size);
    }

    @GetMapping("/users/{userId}")
    public AdminUserDetailResponse getUserDetail(@PathVariable UUID userId) {
        return adminOperationsService.getUserDetail(userId);
    }

    @PatchMapping("/users/{userId}/status")
    public AdminUserDetailResponse updateUserStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateUserStatusRequest request,
            HttpServletRequest httpRequest) {
        return adminOperationsService.updateUserStatus(
                UUID.fromString(jwt.getSubject()),
                userId,
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/users/{userId}/kyc-review")
    public AdminUserDetailResponse reviewUserKyc(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID userId,
            @Valid @RequestBody AdminKycReviewRequest request,
            HttpServletRequest httpRequest) {
        return adminOperationsService.reviewUserKyc(
                UUID.fromString(jwt.getSubject()),
                userId,
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @GetMapping("/pay-ins")
    public AdminTestPayInPageResponse listTestPayIns(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size) {
        return adminOperationsService.listTestPayIns(page, size);
    }

    @PostMapping("/pay-ins")
    public AdminTestPayInDto simulateSalaryPayIn(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SimulateSalaryPayInRequest request,
            HttpServletRequest httpRequest) {
        return adminOperationsService.simulateSalaryPayIn(
                UUID.fromString(jwt.getSubject()),
                idempotencyKey,
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @GetMapping("/transactions")
    public AdminTransactionsPageResponse listGlobalTransactions(
            @RequestParam(name = "type", required = false) String type,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "15") int size) {
        return adminOperationsService.listGlobalTransactions(type, status, search, page, size);
    }

    @GetMapping("/audit-logs")
    public AdminAuditLogPageResponse listAuditLogs(
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "15") int size) {
        return adminOperationsService.listAuditLogs(search, page, size);
    }

    @GetMapping("/system-status")
    public AdminSystemStatusResponse getSystemStatus() {
        return adminOperationsService.getSystemStatus();
    }

    @PatchMapping("/settings/profile")
    public ProfileSettingsResponse updateAdminProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateProfileSettingsRequest request,
            HttpServletRequest httpRequest) {
        return profileSettingsService.updateProfile(
                UUID.fromString(jwt.getSubject()),
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/settings/change-password")
    public MessageResponse changeAdminPassword(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody ChangePasswordRequest request,
            HttpServletRequest httpRequest) {
        return profileSettingsService.changePassword(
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
