package com.paysplit.kyc.api;

import com.paysplit.kyc.api.OnboardingDtos.OnboardingStatusResponse;
import com.paysplit.kyc.api.OnboardingDtos.UpdateProfileRequest;
import com.paysplit.kyc.application.KycService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/onboarding")
public class OnboardingController {

    private final KycService kycService;

    public OnboardingController(KycService kycService) {
        this.kycService = kycService;
    }

    @GetMapping("/status")
    public OnboardingStatusResponse getStatus(@AuthenticationPrincipal Jwt jwt) {
        return kycService.getOnboardingStatus(UUID.fromString(jwt.getSubject()));
    }

    @PutMapping("/profile")
    public OnboardingStatusResponse updateProfile(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateProfileRequest request,
            HttpServletRequest httpRequest) {
        return kycService.updateProfile(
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
