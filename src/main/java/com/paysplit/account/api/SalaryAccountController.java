package com.paysplit.account.api;

import com.paysplit.account.api.SalaryAccountDtos.SalaryAccountViewResponse;
import com.paysplit.account.api.SalaryAccountDtos.UpdateSalaryScheduleRequest;
import com.paysplit.account.application.SalaryAccountService;
import com.paysplit.common.security.RequiresActiveSalaryAccount;
import com.paysplit.common.security.RequiresKycApproved;
import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/salary-account")
public class SalaryAccountController {

    private final SalaryAccountService salaryAccountService;

    public SalaryAccountController(SalaryAccountService salaryAccountService) {
        this.salaryAccountService = salaryAccountService;
    }

    @GetMapping
    public SalaryAccountViewResponse getSalaryAccount(@AuthenticationPrincipal Jwt jwt) {
        return salaryAccountService.getSalaryAccount(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/provision")
    @RequiresKycApproved
    public SalaryAccountSummary provision(
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest httpRequest) {
        return salaryAccountService.provisionForVerifiedUser(
                UUID.fromString(jwt.getSubject()),
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PutMapping("/schedule")
    @RequiresKycApproved
    @RequiresActiveSalaryAccount
    public SalaryAccountViewResponse updateSchedule(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateSalaryScheduleRequest request,
            HttpServletRequest httpRequest) {
        return salaryAccountService.updateSchedule(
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
