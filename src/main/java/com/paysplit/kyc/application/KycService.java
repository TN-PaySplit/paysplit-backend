package com.paysplit.kyc.application;

import com.paysplit.account.application.SalaryAccountService;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.common.security.MaskingUtils;
import com.paysplit.common.web.ApiException;
import com.paysplit.kyc.api.OnboardingDtos.KycSummaryResponse;
import com.paysplit.kyc.api.OnboardingDtos.LivenessCompletionResponse;
import com.paysplit.kyc.api.OnboardingDtos.OnboardingStatusResponse;
import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import com.paysplit.kyc.api.OnboardingDtos.SubmitLivenessRequest;
import com.paysplit.kyc.api.OnboardingDtos.UpdateProfileRequest;
import com.paysplit.kyc.api.OnboardingDtos.VerifyIdentityRequest;
import com.paysplit.kyc.domain.KycVerificationEntity;
import com.paysplit.kyc.domain.KycVerificationRepository;
import com.paysplit.kyc.domain.VerificationProvider;
import com.paysplit.kyc.domain.VerificationProvider.StartVerificationRequest;
import com.paysplit.kyc.domain.VerificationProvider.VerificationResult;
import com.paysplit.kyc.domain.VerificationStatus;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
public class KycService {

    private final UserRepository userRepository;
    private final KycVerificationRepository kycRepository;
    private final RegionRouter regionRouter;
    private final SalaryAccountService salaryAccountService;
    private final AuditLogService auditLogService;
    private final JsonMapper jsonMapper;

    public KycService(
            UserRepository userRepository,
            KycVerificationRepository kycRepository,
            RegionRouter regionRouter,
            SalaryAccountService salaryAccountService,
            AuditLogService auditLogService,
            JsonMapper jsonMapper) {
        this.userRepository = userRepository;
        this.kycRepository = kycRepository;
        this.regionRouter = regionRouter;
        this.salaryAccountService = salaryAccountService;
        this.auditLogService = auditLogService;
        this.jsonMapper = jsonMapper;
    }

    @Transactional
    public OnboardingStatusResponse updateProfile(
            UUID userId,
            UpdateProfileRequest request,
            String ipAddress,
            String userAgent) {
        UserEntity user = findUserOrThrow(userId);
        String country = request.countryCode().trim().toUpperCase(Locale.ROOT);
        String phone = normalizePhone(request.phoneNumber());
        String currency = resolveCurrency(country, request.currencyCode());
        String timezone = resolveTimezone(country, request.timezone());

        user.updateProfile(country, phone, currency, timezone);
        userRepository.save(user);

        auditLogService.record(
                user.getId(),
                user.getRole().name(),
                "PROFILE_UPDATED",
                "USER",
                user.getId().toString(),
                Map.of("countryCode", country, "currencyCode", currency),
                ipAddress,
                userAgent);

        return buildOnboardingStatus(user);
    }

    @Transactional(readOnly = true)
    public OnboardingStatusResponse getOnboardingStatus(UUID userId) {
        UserEntity user = findUserOrThrow(userId);
        return buildOnboardingStatus(user);
    }

    @Transactional(readOnly = true)
    public KycSummaryResponse getKycStatus(UUID userId) {
        UserEntity user = findUserOrThrow(userId);
        return kycRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId())
                .map(entity -> toKycSummary(entity, user.getKycStatus(), null))
                .orElse(new KycSummaryResponse(
                        null,
                        user.getKycStatus().name(),
                        user.getCountryCode(),
                        null,
                        null,
                        null,
                        false,
                        "Identity verification has not started yet.",
                        null,
                        null,
                        null));
    }

    @Transactional(noRollbackFor = ApiException.class)
    public KycSummaryResponse verifyIdentity(
            UUID userId,
            VerifyIdentityRequest request,
            String ipAddress,
            String userAgent) {
        UserEntity user = findUserOrThrow(userId);
        if (user.getKycStatus() == VerificationStatus.APPROVED) {
            return getKycStatus(userId);
        }

        String regionCode = request.regionCode().trim().toUpperCase(Locale.ROOT);
        String idType = request.idType().trim().toUpperCase(Locale.ROOT);
        String rawId = request.idValue().trim();

        if ("NG".equals(regionCode) && ("BVN".equals(idType) || "NIN".equals(idType))
                && !rawId.matches("^\\d{11}$")) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_IDENTITY_FORMAT",
                    idType + " must be exactly 11 digits");
        }

        VerificationProvider provider = regionRouter.resolveForCountryOrRegion(regionCode);
        String providerName = "NG".equals(provider.regionCode()) ? "DOJAH" : "INTERNATIONAL";
        String maskedId = MaskingUtils.maskIdentifier(rawId);
        String idHash = sha256Hex(rawId);

        VerificationResult result = provider.startVerification(new StartVerificationRequest(
                user.getId().toString(),
                regionCode,
                idType,
                rawId,
                user.getFirstName(),
                user.getLastName(),
                null,
                null));

        VerificationStatus status = result.status();
        String failureReason = status == VerificationStatus.REJECTED ? result.message() : null;

        KycVerificationEntity entity = new KycVerificationEntity(
                user.getId(),
                regionCode,
                providerName,
                idType,
                maskedId,
                idHash,
                result.providerReference(),
                status,
                failureReason);
        entity = kycRepository.save(entity);

        user.updateKycStatus(status);
        userRepository.save(user);

        auditLogService.record(
                user.getId(),
                user.getRole().name(),
                "KYC_IDENTITY_SUBMITTED",
                "KYC_VERIFICATION",
                entity.getId().toString(),
                Map.of(
                        "regionCode", regionCode,
                        "provider", providerName,
                        "idType", idType,
                        "idMasked", maskedId,
                        "status", status.name()),
                ipAddress,
                userAgent);

        if (status == VerificationStatus.REJECTED) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "KYC_VERIFICATION_REJECTED",
                    result.message());
        }

        return toKycSummary(entity, status, result.message());
    }

    @Transactional(noRollbackFor = ApiException.class)
    public LivenessCompletionResponse submitLiveness(
            UUID userId,
            SubmitLivenessRequest request,
            String ipAddress,
            String userAgent) {
        UserEntity user = findUserOrThrow(userId);
        KycVerificationEntity latest = kycRepository.findTopByUserIdOrderByCreatedAtDesc(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "KYC_IDENTITY_REQUIRED",
                        "Submit your government identity details before biometric liveness"));

        if (latest.getStatus() == VerificationStatus.REJECTED) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "KYC_RESTART_REQUIRED",
                    "Previous verification failed. Re-submit valid identity details first.");
        }

        if (latest.getStatus() == VerificationStatus.APPROVED) {
            SalaryAccountSummary account =
                    salaryAccountService.provisionForVerifiedUser(userId, ipAddress, userAgent);
            return new LivenessCompletionResponse(
                    toKycSummary(latest, VerificationStatus.APPROVED, "Identity already approved."),
                    account);
        }

        VerificationProvider provider = regionRouter.resolveForCountryOrRegion(latest.getRegionCode());
        VerificationResult result = provider.startVerification(new StartVerificationRequest(
                user.getId().toString(),
                latest.getRegionCode(),
                latest.getIdType(),
                "NG".equals(latest.getRegionCode()) ? "00000000001" : "INTL_LIVENESS_DOC",
                user.getFirstName(),
                user.getLastName(),
                null,
                request.selfieBase64()));

        boolean passed = result.status() == VerificationStatus.APPROVED;
        String failureReason = result.status() == VerificationStatus.REJECTED ? result.message() : null;
        latest.updateLivenessOutcome(result.status(), passed, result.providerReference(), failureReason);
        latest = kycRepository.save(latest);

        user.updateKycStatus(result.status());
        userRepository.save(user);

        auditLogService.record(
                user.getId(),
                user.getRole().name(),
                passed ? "KYC_APPROVED" : "KYC_LIVENESS_UPDATED",
                "KYC_VERIFICATION",
                latest.getId().toString(),
                Map.of("status", result.status().name(), "livenessPassed", passed),
                ipAddress,
                userAgent);

        if (result.status() == VerificationStatus.REJECTED) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "KYC_LIVENESS_FAILED",
                    result.message());
        }

        SalaryAccountSummary accountSummary = null;
        if (passed) {
            accountSummary =
                    salaryAccountService.provisionForVerifiedUser(userId, ipAddress, userAgent);
        }

        return new LivenessCompletionResponse(
                toKycSummary(latest, result.status(), result.message()), accountSummary);
    }

    @Transactional
    public void handleDojahWebhook(byte[] rawPayload, String signatureHeader) {
        VerificationProvider provider = regionRouter.resolveForCountryOrRegion("NG");
        if (!provider.verifyWebhookSignature(rawPayload, signatureHeader)) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_SIGNATURE", "Invalid Dojah signature");
        }

        JsonNode root = jsonMapper.readTree(rawPayload);
        String reference = root.path("reference_id").asString("");
        if (reference.isBlank()) {
            reference = root.path("reference").asString("");
        }
        String statusText = root.path("status").asString("").toUpperCase(Locale.ROOT);
        if (reference.isBlank()) {
            return;
        }

        KycVerificationEntity entity = kycRepository.findByProviderReference(reference).orElse(null);
        if (entity == null) {
            return;
        }

        VerificationStatus nextStatus = switch (statusText) {
            case "COMPLETED", "APPROVED", "SUCCESS" -> VerificationStatus.APPROVED;
            case "FAILED", "REJECTED" -> VerificationStatus.REJECTED;
            default -> VerificationStatus.PENDING_REVIEW;
        };
        entity.applyWebhookStatus(
                nextStatus, nextStatus == VerificationStatus.REJECTED ? "Rejected via Dojah webhook" : null);
        kycRepository.save(entity);

        UserEntity user = findUserOrThrow(entity.getUserId());
        user.updateKycStatus(nextStatus);
        userRepository.save(user);

        if (nextStatus == VerificationStatus.APPROVED) {
            salaryAccountService.provisionForVerifiedUser(user.getId(), "webhook", "dojah");
        }
    }

    private OnboardingStatusResponse buildOnboardingStatus(UserEntity user) {
        KycVerificationEntity latest =
                kycRepository.findTopByUserIdOrderByCreatedAtDesc(user.getId()).orElse(null);
        SalaryAccountSummary salaryAccount =
                salaryAccountService.findSummary(user.getId(), user.getTimezone());

        boolean profileCompleted = user.getCountryCode() != null && !user.getCountryCode().isBlank()
                && user.getPhoneNumber() != null && !user.getPhoneNumber().isBlank();
        boolean identitySubmitted = latest != null
                && latest.getStatus() != VerificationStatus.REJECTED;
        boolean livenessPassed = latest != null && latest.isLivenessPassed();
        boolean kycApproved = user.getKycStatus() == VerificationStatus.APPROVED;
        boolean salaryProvisioned = salaryAccount != null;
        boolean salaryConfigured = salaryAccount != null
                && salaryAccount.expectedSalaryMinor() != null
                && salaryAccount.expectedSalaryDay() != null;

        String nextStep;
        if (!profileCompleted) {
            nextStep = "PROFILE";
        } else if (!identitySubmitted || user.getKycStatus() == VerificationStatus.NOT_STARTED
                || user.getKycStatus() == VerificationStatus.REJECTED) {
            nextStep = "KYC";
        } else if (!livenessPassed && !kycApproved) {
            nextStep = "LIVENESS";
        } else if (!salaryConfigured) {
            nextStep = "SALARY_CONFIG";
        } else {
            nextStep = "COMPLETE";
        }

        KycSummaryResponse kycSummary = latest != null
                ? toKycSummary(latest, user.getKycStatus(), null)
                : null;

        return new OnboardingStatusResponse(
                profileCompleted,
                identitySubmitted,
                livenessPassed,
                kycApproved,
                salaryProvisioned,
                salaryConfigured,
                nextStep,
                user.getKycStatus().name(),
                user.getCountryCode(),
                user.getCurrencyCode(),
                user.getPhoneNumber(),
                kycSummary,
                salaryAccount);
    }

    private UserEntity findUserOrThrow(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User account not found"));
    }

    private static KycSummaryResponse toKycSummary(
            KycVerificationEntity entity, VerificationStatus userStatus, String message) {
        return new KycSummaryResponse(
                entity.getId(),
                userStatus.name(),
                entity.getRegionCode(),
                entity.getProviderName(),
                entity.getIdType(),
                entity.getIdMasked(),
                entity.isLivenessPassed(),
                message != null ? message : "Verification status: " + entity.getStatus().name(),
                entity.getFailureReason(),
                entity.getVerifiedAt(),
                entity.getCreatedAt());
    }

    private static String normalizePhone(String raw) {
        String compact = raw.replaceAll("[\\s-]+", "");
        if (compact.startsWith("+")) {
            return compact;
        }
        return "+" + compact;
    }

    private static String resolveCurrency(String countryCode, String requestedCurrency) {
        if (requestedCurrency != null && !requestedCurrency.isBlank()) {
            return requestedCurrency.trim().toUpperCase(Locale.ROOT);
        }
        return switch (countryCode) {
            case "NG" -> "NGN";
            case "GB" -> "GBP";
            case "GH" -> "GHS";
            case "KE" -> "KES";
            default -> "USD";
        };
    }

    private static String resolveTimezone(String countryCode, String requestedTimezone) {
        if (requestedTimezone != null && !requestedTimezone.isBlank()) {
            return requestedTimezone.trim();
        }
        return switch (countryCode) {
            case "NG" -> "Africa/Lagos";
            case "GB" -> "Europe/London";
            case "GH" -> "Africa/Accra";
            case "KE" -> "Africa/Nairobi";
            default -> "UTC";
        };
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
