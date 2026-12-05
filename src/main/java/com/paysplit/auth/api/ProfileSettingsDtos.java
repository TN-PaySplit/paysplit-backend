package com.paysplit.auth.api;

import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class ProfileSettingsDtos {

    private ProfileSettingsDtos() {}

    public record ProfileSettingsResponse(
            UUID id,
            String email,
            String firstName,
            String lastName,
            String phoneNumber,
            String countryCode,
            String currencyCode,
            String timezone,
            String kycStatus,
            boolean emailVerified,
            SalaryAccountSummary salaryAccount,
            Instant createdAt) {}

    public record UpdateProfileSettingsRequest(
            @NotBlank @Size(min = 2, max = 100) String firstName,
            @NotBlank @Size(min = 2, max = 100) String lastName,
            @Size(max = 32) String phoneNumber,
            @NotBlank @Size(max = 64) String timezone) {}

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 128) String newPassword) {}
}
