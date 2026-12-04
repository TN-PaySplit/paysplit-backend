package com.paysplit.account.api;

import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class SalaryAccountDtos {

    private SalaryAccountDtos() {}

    public record SalaryAccountViewResponse(
            boolean provisioned,
            String kycStatus,
            SalaryAccountSummary account) {}

    public record UpdateSalaryScheduleRequest(
            @NotBlank(message = "Employer name is required")
            @Size(max = 150, message = "Employer name is too long")
            String employerName,
            @NotNull(message = "Expected monthly salary is required")
            @Min(value = 100L, message = "Expected monthly salary must be at least ₦1.00")
            Long expectedSalaryMinor,
            @NotNull(message = "Expected payday is required")
            @Min(value = 1, message = "Payday must be between day 1 and day 31")
            @Max(value = 31, message = "Payday must be between day 1 and day 31")
            Integer expectedSalaryDay) {}
}
