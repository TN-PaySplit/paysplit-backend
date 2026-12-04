package com.paysplit.kyc.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public final class OnboardingDtos {

    private OnboardingDtos() {}

    public record UpdateProfileRequest(
            @NotBlank(message = "Country code is required")
            @Pattern(regexp = "^[A-Za-z]{2}$", message = "Country code must be 2 ISO letters")
            String countryCode,
            @NotBlank(message = "Phone number is required")
            @Pattern(
                    regexp = "^\\+?[0-9\\s-]{7,20}$",
                    message = "Enter a valid mobile phone number")
            String phoneNumber,
            @Size(max = 3)
            String currencyCode,
            @Size(max = 64)
            String timezone) {}

    public record VerifyIdentityRequest(
            @NotBlank(message = "Region code is required")
            @Size(max = 16)
            String regionCode,
            @NotBlank(message = "Identity type is required")
            @Pattern(
                    regexp = "^(BVN|NIN|PASSPORT|DRIVERS_LICENSE)$",
                    message = "Identity type must be BVN, NIN, PASSPORT, or DRIVERS_LICENSE")
            String idType,
            @NotBlank(message = "Identity number is required")
            @Size(min = 5, max = 64, message = "Identity number length is invalid")
            String idValue) {}

    public record SubmitLivenessRequest(
            @NotBlank(message = "Liveness capture image is required")
            String selfieBase64) {}

    public record KycSummaryResponse(
            UUID verificationId,
            String kycStatus,
            String regionCode,
            String providerName,
            String idType,
            String idMasked,
            boolean livenessPassed,
            String message,
            String failureReason,
            Instant verifiedAt,
            Instant updatedAt) {}

    public record SalaryAccountSummary(
            UUID id,
            String bankName,
            String accountNumber,
            String accountName,
            String currencyCode,
            String status,
            String employerName,
            Long expectedSalaryMinor,
            Integer expectedSalaryDay,
            LocalDate nextExpectedPayday,
            String expectedPaydayDisclaimer,
            Instant provisionedAt) {}

    public record OnboardingStatusResponse(
            boolean profileCompleted,
            boolean identitySubmitted,
            boolean livenessPassed,
            boolean kycApproved,
            boolean salaryAccountProvisioned,
            boolean salaryScheduleConfigured,
            String nextStep,
            String kycStatus,
            String countryCode,
            String currencyCode,
            String phoneNumber,
            KycSummaryResponse latestKyc,
            SalaryAccountSummary salaryAccount) {}

    public record LivenessCompletionResponse(
            KycSummaryResponse kyc, SalaryAccountSummary salaryAccount) {}
}
