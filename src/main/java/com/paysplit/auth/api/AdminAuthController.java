package com.paysplit.auth.api;

import com.paysplit.auth.api.AuthDtos.AuthSessionResponse;
import com.paysplit.auth.api.AuthDtos.ForgotPasswordRequest;
import com.paysplit.auth.api.AuthDtos.LoginRequest;
import com.paysplit.auth.api.AuthDtos.LogoutRequest;
import com.paysplit.auth.api.AuthDtos.MessageResponse;
import com.paysplit.auth.api.AuthDtos.RefreshRequest;
import com.paysplit.auth.api.AuthDtos.ResetPasswordRequest;
import com.paysplit.auth.api.AuthDtos.UserProfileResponse;
import com.paysplit.auth.application.AuthService;
import com.paysplit.auth.domain.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminAuthController {

    private final AuthService authService;

    public AdminAuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/auth/login")
    public AuthSessionResponse login(
            @Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return authService.login(
                request,
                UserRole.ADMIN,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/auth/refresh")
    public AuthSessionResponse refresh(
            @Valid @RequestBody RefreshRequest request, HttpServletRequest httpRequest) {
        return authService.refresh(
                request,
                UserRole.ADMIN,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/auth/logout")
    public MessageResponse logout(
            @RequestBody(required = false) LogoutRequest request, HttpServletRequest httpRequest) {
        String token = request != null ? request.refreshToken() : null;
        return authService.logout(
                token,
                UserRole.ADMIN,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/auth/forgot-password")
    public MessageResponse forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest request, HttpServletRequest httpRequest) {
        return authService.forgotPassword(
                request,
                UserRole.ADMIN,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/auth/reset-password")
    public MessageResponse resetPassword(
            @Valid @RequestBody ResetPasswordRequest request, HttpServletRequest httpRequest) {
        return authService.resetPassword(
                request,
                UserRole.ADMIN,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @GetMapping("/me")
    public UserProfileResponse me(@AuthenticationPrincipal Jwt jwt) {
        return authService.getProfile(UUID.fromString(jwt.getSubject()), UserRole.ADMIN);
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
