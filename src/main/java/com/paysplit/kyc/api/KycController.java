package com.paysplit.kyc.api;

import com.paysplit.auth.api.AuthDtos.MessageResponse;
import com.paysplit.kyc.api.OnboardingDtos.KycSummaryResponse;
import com.paysplit.kyc.api.OnboardingDtos.LivenessCompletionResponse;
import com.paysplit.kyc.api.OnboardingDtos.SubmitLivenessRequest;
import com.paysplit.kyc.api.OnboardingDtos.VerifyIdentityRequest;
import com.paysplit.kyc.application.KycService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class KycController {

    private final KycService kycService;

    public KycController(KycService kycService) {
        this.kycService = kycService;
    }

    @GetMapping("/api/v1/kyc/status")
    public KycSummaryResponse getStatus(@AuthenticationPrincipal Jwt jwt) {
        return kycService.getKycStatus(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/api/v1/kyc/verify-identity")
    public KycSummaryResponse verifyIdentity(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody VerifyIdentityRequest request,
            HttpServletRequest httpRequest) {
        return kycService.verifyIdentity(
                UUID.fromString(jwt.getSubject()),
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/api/v1/kyc/liveness")
    public LivenessCompletionResponse submitLiveness(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody SubmitLivenessRequest request,
            HttpServletRequest httpRequest) {
        return kycService.submitLiveness(
                UUID.fromString(jwt.getSubject()),
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/api/v1/webhooks/dojah")
    public MessageResponse dojahWebhook(
            @RequestBody byte[] rawPayload,
            @RequestHeader(value = "x-dojah-signature", required = false) String signature) {
        kycService.handleDojahWebhook(rawPayload, signature);
        return new MessageResponse("Dojah webhook processed");
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
