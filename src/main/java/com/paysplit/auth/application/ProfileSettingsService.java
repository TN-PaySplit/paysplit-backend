package com.paysplit.auth.application;

import com.paysplit.account.application.SalaryAccountService;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.api.AuthDtos.MessageResponse;
import com.paysplit.auth.api.ProfileSettingsDtos.ChangePasswordRequest;
import com.paysplit.auth.api.ProfileSettingsDtos.ProfileSettingsResponse;
import com.paysplit.auth.api.ProfileSettingsDtos.UpdateProfileSettingsRequest;
import com.paysplit.auth.domain.RefreshTokenRepository;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.common.security.MaskingUtils;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.application.BeneficiaryService;
import com.paysplit.destination.application.WalletService;
import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import com.paysplit.notification.application.NotificationService;
import com.paysplit.split.application.SplitExecutionService;
import com.paysplit.split.application.SplitRuleService;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileSettingsService {

    private final UserRepository userRepository;
    private final SalaryAccountService salaryAccountService;
    private final WalletService walletService;
    private final BeneficiaryService beneficiaryService;
    private final SplitRuleService splitRuleService;
    private final SplitExecutionService splitExecutionService;
    private final NotificationService notificationService;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    public ProfileSettingsService(
            UserRepository userRepository,
            SalaryAccountService salaryAccountService,
            WalletService walletService,
            BeneficiaryService beneficiaryService,
            SplitRuleService splitRuleService,
            SplitExecutionService splitExecutionService,
            NotificationService notificationService,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            AuditLogService auditLogService) {
        this.userRepository = userRepository;
        this.salaryAccountService = salaryAccountService;
        this.walletService = walletService;
        this.beneficiaryService = beneficiaryService;
        this.splitRuleService = splitRuleService;
        this.splitExecutionService = splitExecutionService;
        this.notificationService = notificationService;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public ProfileSettingsResponse getProfile(UUID userId) {
        UserEntity user = findUser(userId);
        SalaryAccountSummary salaryAccount =
                salaryAccountService.findSummary(userId, user.getTimezone());
        return toResponse(user, salaryAccount);
    }

    @Transactional
    public ProfileSettingsResponse updateProfile(
            UUID userId,
            UpdateProfileSettingsRequest request,
            String ipAddress,
            String userAgent) {
        UserEntity user = findUser(userId);
        String zoneStr = request.timezone().trim();
        try {
            ZoneId.of(zoneStr);
        } catch (RuntimeException ex) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_TIMEZONE",
                    "Timezone must be a valid IANA timezone identifier");
        }

        String cleanPhone = request.phoneNumber() == null || request.phoneNumber().isBlank()
                ? null
                : request.phoneNumber().trim();
        user.updateIdentityFields(
                request.firstName().trim(),
                request.lastName().trim(),
                cleanPhone,
                zoneStr);
        user = userRepository.save(user);

        auditLogService.record(
                userId,
                user.getRole().name(),
                "PROFILE_UPDATED",
                "USER",
                userId.toString(),
                Map.of("timezone", zoneStr),
                ipAddress,
                userAgent);

        return toResponse(user, salaryAccountService.findSummary(userId, user.getTimezone()));
    }

    @Transactional
    public MessageResponse changePassword(
            UUID userId,
            ChangePasswordRequest request,
            String ipAddress,
            String userAgent) {
        UserEntity user = findUser(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENT_PASSWORD",
                    "Your current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        refreshTokenRepository.revokeAllForUser(userId, Instant.now());

        auditLogService.record(
                userId,
                user.getRole().name(),
                "PASSWORD_CHANGED",
                "USER",
                userId.toString(),
                Map.of("revokedRefreshTokens", true),
                ipAddress,
                userAgent);

        return new MessageResponse("Password updated successfully.");
    }

    @Transactional(readOnly = true)
    public Map<String, Object> exportUserData(UUID userId, String ipAddress, String userAgent) {
        UserEntity user = findUser(userId);
        SalaryAccountSummary salaryAccount =
                salaryAccountService.findSummary(userId, user.getTimezone());

        Map<String, Object> maskedSalary = null;
        if (salaryAccount != null) {
            maskedSalary = new LinkedHashMap<>();
            maskedSalary.put("bankName", salaryAccount.bankName());
            maskedSalary.put("maskedAccountNumber", MaskingUtils.maskIdentifier(salaryAccount.accountNumber()));
            maskedSalary.put("accountName", salaryAccount.accountName());
            maskedSalary.put("employerName", salaryAccount.employerName());
            maskedSalary.put("expectedSalaryMinor", salaryAccount.expectedSalaryMinor());
            maskedSalary.put("expectedSalaryDay", salaryAccount.expectedSalaryDay());
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("exportedAt", Instant.now().toString());
        payload.put("profile", Map.of(
                "id", user.getId(),
                "email", user.getEmail(),
                "firstName", user.getFirstName(),
                "lastName", user.getLastName(),
                "countryCode", user.getCountryCode() != null ? user.getCountryCode() : "",
                "currencyCode", user.getCurrencyCode(),
                "timezone", user.getTimezone(),
                "kycStatus", user.getKycStatus().name()));
        payload.put("salaryAccount", maskedSalary);
        payload.put("wallets", walletService.listWallets(userId));
        payload.put("beneficiaries", beneficiaryService.listBeneficiaries(userId));
        payload.put("splitRules", splitRuleService.getRulesOverview(userId, "ALL", null).rules());
        payload.put("splitHistory", splitExecutionService.listHistory(userId, "ALL", 0, 50).items());
        payload.put("notifications", notificationService.listNotifications(userId, 50).items());
        payload.put("notificationPreferences", notificationService.getPreferences(userId));

        auditLogService.record(
                userId,
                user.getRole().name(),
                "USER_DATA_EXPORTED",
                "USER",
                userId.toString(),
                Map.of("format", "JSON"),
                ipAddress,
                userAgent);

        return payload;
    }

    private UserEntity findUser(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User account not found"));
    }

    private static ProfileSettingsResponse toResponse(
            UserEntity user, SalaryAccountSummary salaryAccount) {
        return new ProfileSettingsResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getPhoneNumber(),
                user.getCountryCode(),
                user.getCurrencyCode(),
                user.getTimezone(),
                user.getKycStatus().name(),
                user.isEmailVerified(),
                salaryAccount,
                user.getCreatedAt());
    }
}
