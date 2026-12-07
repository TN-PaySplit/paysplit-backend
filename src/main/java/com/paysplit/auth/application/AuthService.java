package com.paysplit.auth.application;

import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.api.AuthDtos.AuthSessionResponse;
import com.paysplit.auth.api.AuthDtos.ForgotPasswordRequest;
import com.paysplit.auth.api.AuthDtos.LoginRequest;
import com.paysplit.auth.api.AuthDtos.MessageResponse;
import com.paysplit.auth.api.AuthDtos.RefreshRequest;
import com.paysplit.auth.api.AuthDtos.RegisterRequest;
import com.paysplit.auth.api.AuthDtos.RegisterResponse;
import com.paysplit.auth.api.AuthDtos.ResendVerificationRequest;
import com.paysplit.auth.api.AuthDtos.ResetPasswordRequest;
import com.paysplit.auth.api.AuthDtos.UserProfileResponse;
import com.paysplit.auth.api.AuthDtos.VerifyEmailRequest;
import com.paysplit.auth.domain.EmailVerificationTokenEntity;
import com.paysplit.auth.domain.EmailVerificationTokenRepository;
import com.paysplit.auth.domain.PasswordResetTokenEntity;
import com.paysplit.auth.domain.PasswordResetTokenRepository;
import com.paysplit.auth.domain.RefreshTokenEntity;
import com.paysplit.auth.domain.RefreshTokenRepository;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.security.JwtProperties;
import com.paysplit.common.security.JwtService;
import com.paysplit.common.security.RateLimitService;
import com.paysplit.common.web.ApiException;
import com.paysplit.notification.application.PaySplitEmailTemplates;
import com.paysplit.notification.domain.EmailProvider;
import com.paysplit.notification.domain.EmailProvider.EmailMessage;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private static final Logger LOG = LoggerFactory.getLogger(AuthService.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Duration OTP_TTL = Duration.ofMinutes(15L);
    private static final int MAX_OTP_ATTEMPTS = 5;

    private final UserRepository userRepository;
    private final EmailVerificationTokenRepository emailTokenRepository;
    private final PasswordResetTokenRepository passwordResetRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final RateLimitService rateLimitService;
    private final AuditLogService auditLogService;
    private final EmailProvider emailProvider;
    private String frontendUrl = "https://my-paysplit.vercel.app";

    public AuthService(
            UserRepository userRepository,
            EmailVerificationTokenRepository emailTokenRepository,
            PasswordResetTokenRepository passwordResetRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            JwtProperties jwtProperties,
            RateLimitService rateLimitService,
            AuditLogService auditLogService,
            EmailProvider emailProvider) {
        this.userRepository = userRepository;
        this.emailTokenRepository = emailTokenRepository;
        this.passwordResetRepository = passwordResetRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
        this.rateLimitService = rateLimitService;
        this.auditLogService = auditLogService;
        this.emailProvider = emailProvider;
    }

    @Autowired(required = false)
    public void setFrontendUrl(
            @Value("${paysplit.frontend-url:https://my-paysplit.vercel.app}") String frontendUrl) {
        this.frontendUrl = PaySplitEmailTemplates.normalizeAppUrl(frontendUrl);
    }

    @Transactional
    public RegisterResponse registerCustomer(
            RegisterRequest request, String ipAddress, String userAgent) {
        String email = normalizeEmail(request.email());
        rateLimitService.checkOrThrow("register:" + ipAddress, 10, Duration.ofMinutes(5L));

        if (!request.password().equals(request.confirmPassword())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "Password and confirm password do not match");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_EXISTS",
                    "An account with this email address already exists");
        }

        UserEntity user = new UserEntity(
                email,
                passwordEncoder.encode(request.password()),
                request.firstName().trim(),
                request.lastName().trim(),
                UserRole.CUSTOMER,
                false);
        user = userRepository.save(user);

        String otp = issueEmailVerificationToken(user);
        sendVerificationEmail(user, otp);

        auditLogService.record(
                user.getId(),
                user.getRole().name(),
                "USER_REGISTERED",
                "USER",
                user.getId().toString(),
                Map.of("email", email),
                ipAddress,
                userAgent);

        return new RegisterResponse(
                user.getId(),
                user.getEmail(),
                false,
                "Account created. Please verify your email with the 6-digit code sent to you.");
    }

    @Transactional
    public AuthSessionResponse verifyEmail(
            VerifyEmailRequest request, String ipAddress, String userAgent) {
        String email = normalizeEmail(request.email());
        rateLimitService.checkOrThrow("verify:" + email, 10, Duration.ofMinutes(5L));

        UserEntity user = userRepository.findByEmailIgnoreCase(email)
                .filter(u -> u.getRole() == UserRole.CUSTOMER && u.isActive())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_OR_EXPIRED_CODE",
                        "Verification code is invalid or has expired"));

        if (user.isEmailVerified()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "EMAIL_ALREADY_VERIFIED",
                    "Email address is already verified. Please sign in.");
        }

        EmailVerificationTokenEntity token = emailTokenRepository
                .findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_OR_EXPIRED_CODE",
                        "Verification code is invalid or has expired"));

        Instant now = Instant.now();
        if (token.getExpiresAt().isBefore(now) || token.getAttempts() >= MAX_OTP_ATTEMPTS) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_OR_EXPIRED_CODE",
                    "Verification code has expired or exceeded attempts. Please request a new code.");
        }

        String submittedHash = sha256Hex(request.code().trim());
        if (!constantTimeEquals(token.getCodeHash(), submittedHash)) {
            token.incrementAttempts();
            emailTokenRepository.save(token);
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_OR_EXPIRED_CODE",
                    "Verification code is invalid or has expired");
        }

        token.markUsed();
        emailTokenRepository.save(token);
        user.markEmailVerified();
        userRepository.save(user);

        auditLogService.record(
                user.getId(),
                user.getRole().name(),
                "EMAIL_VERIFIED",
                "USER",
                user.getId().toString(),
                Map.of(),
                ipAddress,
                userAgent);

        return createSession(user, false, ipAddress, userAgent);
    }

    @Transactional
    public MessageResponse resendVerification(
            ResendVerificationRequest request, String ipAddress, String userAgent) {
        String email = normalizeEmail(request.email());
        rateLimitService.checkOrThrow("resend:" + email, 3, Duration.ofMinutes(2L));

        userRepository.findByEmailIgnoreCase(email)
                .filter(u -> u.getRole() == UserRole.CUSTOMER && u.isActive() && !u.isEmailVerified())
                .ifPresent(user -> {
                    String otp = issueEmailVerificationToken(user);
                    sendVerificationEmail(user, otp);
                    auditLogService.record(
                            user.getId(),
                            user.getRole().name(),
                            "EMAIL_VERIFICATION_RESENT",
                            "USER",
                            user.getId().toString(),
                            Map.of(),
                            ipAddress,
                            userAgent);
                });

        return new MessageResponse(
                "If an unverified account exists for this email, a new verification code has been sent.");
    }

    @Transactional
    public AuthSessionResponse login(
            LoginRequest request, UserRole expectedRole, String ipAddress, String userAgent) {
        String email = normalizeEmail(request.email());
        rateLimitService.checkOrThrow(
                "login:" + expectedRole.name() + ":" + email, 10, Duration.ofMinutes(5L));

        UserEntity user = userRepository.findByEmailIgnoreCase(email).orElse(null);
        if (user == null
                || !user.isActive()
                || user.getRole() != expectedRole
                || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_CREDENTIALS",
                    "Invalid email address or password");
        }

        if (expectedRole == UserRole.CUSTOMER && !user.isEmailVerified()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "EMAIL_NOT_VERIFIED",
                    "Please verify your email address before signing in");
        }

        String action = expectedRole == UserRole.ADMIN ? "ADMIN_LOGIN_SUCCESS" : "LOGIN_SUCCESS";
        auditLogService.record(
                user.getId(),
                user.getRole().name(),
                action,
                "USER",
                user.getId().toString(),
                Map.of("rememberMe", request.isRememberMe()),
                ipAddress,
                userAgent);

        return createSession(user, request.isRememberMe(), ipAddress, userAgent);
    }

    @Transactional
    public AuthSessionResponse refresh(
            RefreshRequest request, UserRole expectedRole, String ipAddress, String userAgent) {
        String incomingHash = sha256Hex(request.refreshToken());
        RefreshTokenEntity existing = refreshTokenRepository.findByTokenHash(incomingHash)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "INVALID_REFRESH_TOKEN",
                        "Session has expired. Please sign in again."));

        if (existing.getRevokedAt() != null) {
            LOG.warn("Refresh token reuse detected familyId={}", existing.getFamilyId());
            refreshTokenRepository.revokeFamily(existing.getFamilyId(), Instant.now());
            auditLogService.record(
                    existing.getUserId(),
                    expectedRole.name(),
                    "TOKEN_REFRESH_REUSE_DETECTED",
                    "REFRESH_TOKEN",
                    existing.getFamilyId().toString(),
                    Map.of(),
                    ipAddress,
                    userAgent);
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_REFRESH_TOKEN",
                    "Session is no longer valid. Please sign in again.");
        }

        if (existing.getExpiresAt().isBefore(Instant.now())) {
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_REFRESH_TOKEN",
                    "Session has expired. Please sign in again.");
        }

        UserEntity user = userRepository.findById(existing.getUserId())
                .filter(u -> u.isActive() && u.getRole() == expectedRole)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNAUTHORIZED,
                        "INVALID_REFRESH_TOKEN",
                        "Session is no longer valid. Please sign in again."));

        String rawNextRefresh = generateOpaqueToken();
        long refreshDays = jwtProperties.refreshTokenTtlDays();
        RefreshTokenEntity nextToken = new RefreshTokenEntity(
                user.getId(),
                existing.getFamilyId(),
                sha256Hex(rawNextRefresh),
                Instant.now().plus(refreshDays, ChronoUnit.DAYS),
                ipAddress,
                userAgent);
        nextToken = refreshTokenRepository.save(nextToken);
        existing.revoke(nextToken.getId());
        refreshTokenRepository.save(existing);

        String accessToken = jwtService.issueAccessToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name(),
                user.isEmailVerified(),
                user.getKycStatus().name());

        return new AuthSessionResponse(
                accessToken,
                rawNextRefresh,
                jwtService.accessTokenTtlSeconds(),
                refreshDays * 86_400L,
                UserProfileResponse.from(user));
    }

    @Transactional
    public MessageResponse logout(
            String refreshToken, UserRole expectedRole, String ipAddress, String userAgent) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenRepository.findByTokenHash(sha256Hex(refreshToken))
                    .ifPresent(token -> {
                        if (token.getRevokedAt() == null) {
                            token.revoke(null);
                            refreshTokenRepository.save(token);
                        }
                        auditLogService.record(
                                token.getUserId(),
                                expectedRole.name(),
                                "LOGOUT",
                                "REFRESH_TOKEN",
                                token.getId().toString(),
                                Map.of(),
                                ipAddress,
                                userAgent);
                    });
        }
        return new MessageResponse("Signed out successfully.");
    }

    @Transactional
    public MessageResponse forgotPassword(
            ForgotPasswordRequest request, UserRole expectedRole, String ipAddress, String userAgent) {
        String email = normalizeEmail(request.email());
        rateLimitService.checkOrThrow(
                "forgot:" + expectedRole.name() + ":" + email, 5, Duration.ofMinutes(5L));

        userRepository.findByEmailIgnoreCase(email)
                .filter(u -> u.isActive() && u.getRole() == expectedRole)
                .ifPresent(user -> {
                    Instant now = Instant.now();
                    passwordResetRepository.invalidateActiveTokensForUser(user.getId(), now);
                    String otp = generateSixDigitOtp();
                    passwordResetRepository.save(new PasswordResetTokenEntity(
                            user.getId(), sha256Hex(otp), now.plus(OTP_TTL)));

                    String appUrl = PaySplitEmailTemplates.normalizeAppUrl(frontendUrl);
                    String firstName = firstNameOrFallback(user);
                    emailProvider.send(new EmailMessage(
                            user.getEmail(),
                            "Reset your PaySplit password",
                            PaySplitEmailTemplates.passwordReset(firstName, otp, 15, appUrl),
                            "Your PaySplit password reset code is " + otp + ". It expires in 15 minutes.",
                            Map.of("category", "password_reset", "devOtp", otp),
                            Map.of(
                                    "firstName", firstName,
                                    "otp", otp,
                                    "expiresMinutes", 15,
                                    "appUrl", appUrl)));

                    auditLogService.record(
                            user.getId(),
                            user.getRole().name(),
                            "PASSWORD_RESET_REQUESTED",
                            "USER",
                            user.getId().toString(),
                            Map.of(),
                            ipAddress,
                            userAgent);
                });

        return new MessageResponse(
                "If an account exists for this email, a 6-digit password reset code has been sent.");
    }

    @Transactional
    public MessageResponse resetPassword(
            ResetPasswordRequest request, UserRole expectedRole, String ipAddress, String userAgent) {
        String email = normalizeEmail(request.email());
        rateLimitService.checkOrThrow(
                "reset:" + expectedRole.name() + ":" + email, 10, Duration.ofMinutes(5L));

        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "PASSWORD_MISMATCH",
                    "New password and confirm password do not match");
        }

        UserEntity user = userRepository.findByEmailIgnoreCase(email)
                .filter(u -> u.isActive() && u.getRole() == expectedRole)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_OR_EXPIRED_CODE",
                        "Password reset code is invalid or has expired"));

        PasswordResetTokenEntity token = passwordResetRepository
                .findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(user.getId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_OR_EXPIRED_CODE",
                        "Password reset code is invalid or has expired"));

        Instant now = Instant.now();
        if (token.getExpiresAt().isBefore(now) || token.getAttempts() >= MAX_OTP_ATTEMPTS) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_OR_EXPIRED_CODE",
                    "Password reset code has expired or exceeded attempts. Please request a new code.");
        }

        if (!constantTimeEquals(token.getCodeHash(), sha256Hex(request.code().trim()))) {
            token.incrementAttempts();
            passwordResetRepository.save(token);
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_OR_EXPIRED_CODE",
                    "Password reset code is invalid or has expired");
        }

        token.markUsed();
        passwordResetRepository.save(token);
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        refreshTokenRepository.revokeAllForUser(user.getId(), now);

        auditLogService.record(
                user.getId(),
                user.getRole().name(),
                "PASSWORD_RESET_COMPLETED",
                "USER",
                user.getId().toString(),
                Map.of(),
                ipAddress,
                userAgent);

        return new MessageResponse("Password reset successful. Please sign in with your new password.");
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId, UserRole expectedRole) {
        UserEntity user = userRepository.findById(userId)
                .filter(u -> u.isActive() && u.getRole() == expectedRole)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User account not found"));
        return UserProfileResponse.from(user);
    }

    private AuthSessionResponse createSession(
            UserEntity user, boolean rememberMe, String ipAddress, String userAgent) {
        long refreshDays = rememberMe
                ? jwtProperties.rememberMeTtlDays()
                : jwtProperties.refreshTokenTtlDays();
        String rawRefresh = generateOpaqueToken();
        RefreshTokenEntity refreshEntity = new RefreshTokenEntity(
                user.getId(),
                UUID.randomUUID(),
                sha256Hex(rawRefresh),
                Instant.now().plus(refreshDays, ChronoUnit.DAYS),
                ipAddress,
                userAgent);
        refreshTokenRepository.save(refreshEntity);

        String accessToken = jwtService.issueAccessToken(
                user.getId(),
                user.getEmail(),
                user.getRole().name(),
                user.isEmailVerified(),
                user.getKycStatus().name());

        return new AuthSessionResponse(
                accessToken,
                rawRefresh,
                jwtService.accessTokenTtlSeconds(),
                refreshDays * 86_400L,
                UserProfileResponse.from(user));
    }

    private String issueEmailVerificationToken(UserEntity user) {
        Instant now = Instant.now();
        emailTokenRepository.invalidateActiveTokensForUser(user.getId(), now);
        String otp = generateSixDigitOtp();
        emailTokenRepository.save(
                new EmailVerificationTokenEntity(user.getId(), sha256Hex(otp), now.plus(OTP_TTL)));
        return otp;
    }

    private void sendVerificationEmail(UserEntity user, String otp) {
        String appUrl = PaySplitEmailTemplates.normalizeAppUrl(frontendUrl);
        String firstName = firstNameOrFallback(user);
        emailProvider.send(new EmailMessage(
                user.getEmail(),
                "Verify your PaySplit email address",
                PaySplitEmailTemplates.emailVerification(firstName, otp, 15, appUrl),
                "Welcome to PaySplit! Your 6-digit verification code is " + otp + ". It expires in 15 minutes.",
                Map.of("category", "email_verification", "devOtp", otp),
                Map.of(
                        "firstName", firstName,
                        "otp", otp,
                        "expiresMinutes", 15,
                        "appUrl", appUrl)));
    }

    private static String firstNameOrFallback(UserEntity user) {
        if (user == null || user.getFirstName() == null || user.getFirstName().isBlank()) {
            return "there";
        }
        return user.getFirstName().trim();
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }

    private static String generateSixDigitOtp() {
        int code = SECURE_RANDOM.nextInt(1_000_000);
        return String.format("%06d", code);
    }

    private static String generateOpaqueToken() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8),
                b.getBytes(StandardCharsets.UTF_8));
    }
}
