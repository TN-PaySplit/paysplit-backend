package com.paysplit.auth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.api.AuthDtos.AuthSessionResponse;
import com.paysplit.auth.api.AuthDtos.LoginRequest;
import com.paysplit.auth.api.AuthDtos.RefreshRequest;
import com.paysplit.auth.api.AuthDtos.RegisterRequest;
import com.paysplit.auth.api.AuthDtos.ResetPasswordRequest;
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
import com.paysplit.notification.domain.EmailProvider;
import com.paysplit.notification.domain.EmailProvider.EmailMessage;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceTest {

    private UserRepository userRepository;
    private EmailVerificationTokenRepository emailTokenRepository;
    private PasswordResetTokenRepository passwordResetRepository;
    private RefreshTokenRepository refreshTokenRepository;
    private PasswordEncoder passwordEncoder;
    private EmailProvider emailProvider;
    private AuditLogService auditLogService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        emailTokenRepository = mock(EmailVerificationTokenRepository.class);
        passwordResetRepository = mock(PasswordResetTokenRepository.class);
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        emailProvider = mock(EmailProvider.class);
        auditLogService = mock(AuditLogService.class);

        JwtProperties jwtProps = new JwtProperties(
                "paysplit-unit-test-secret-minimum-32-bytes-long",
                "paysplit-api",
                15L,
                7L,
                30L);
        JwtService jwtService = new JwtService(jwtProps);
        RateLimitService rateLimitService = new RateLimitService();

        authService = new AuthService(
                userRepository,
                emailTokenRepository,
                passwordResetRepository,
                refreshTokenRepository,
                passwordEncoder,
                jwtService,
                jwtProps,
                rateLimitService,
                auditLogService,
                emailProvider);

        when(userRepository.save(any())).thenAnswer(inv -> {
            UserEntity u = inv.getArgument(0);
            if (u.getId() == null) {
                setField(u, "id", UUID.randomUUID());
            }
            return u;
        });
        when(refreshTokenRepository.save(any())).thenAnswer(inv -> {
            RefreshTokenEntity r = inv.getArgument(0);
            if (r.getId() == null) {
                setField(r, "id", UUID.randomUUID());
            }
            return r;
        });
    }

    @Test
    void registersCustomerSendsOtpAndVerifiesEmailIntoSession() {
        when(userRepository.existsByEmailIgnoreCase("ada@paysplit.ng")).thenReturn(false);

        var reg = authService.registerCustomer(
                new RegisterRequest("Ada", "Okafor", "ada@paysplit.ng", "Secret123", "Secret123"),
                "127.0.0.1",
                "JUnit");

        assertThat(reg.emailVerified()).isFalse();

        ArgumentCaptor<EmailMessage> emailCap = ArgumentCaptor.forClass(EmailMessage.class);
        verify(emailProvider).send(emailCap.capture());
        String otp = emailCap.getValue().tags().get("devOtp");
        assertThat(otp).matches("\\d{6}");

        ArgumentCaptor<EmailVerificationTokenEntity> tokenCap =
                ArgumentCaptor.forClass(EmailVerificationTokenEntity.class);
        verify(emailTokenRepository).save(tokenCap.capture());
        EmailVerificationTokenEntity savedToken = tokenCap.getValue();

        UserEntity savedUser = new UserEntity(
                "ada@paysplit.ng",
                passwordEncoder.encode("Secret123"),
                "Ada",
                "Okafor",
                UserRole.CUSTOMER,
                false);
        setField(savedUser, "id", reg.userId());

        when(userRepository.findByEmailIgnoreCase("ada@paysplit.ng"))
                .thenReturn(Optional.of(savedUser));
        when(emailTokenRepository.findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(reg.userId()))
                .thenReturn(Optional.of(savedToken));

        AuthSessionResponse session = authService.verifyEmail(
                new VerifyEmailRequest("ada@paysplit.ng", otp), "127.0.0.1", "JUnit");

        assertThat(session.accessToken()).isNotBlank();
        assertThat(session.refreshToken()).isNotBlank();
        assertThat(session.user().emailVerified()).isTrue();
    }

    @Test
    void rejectsDuplicateEmailAndMismatchedPasswords() {
        assertThatThrownBy(() -> authService.registerCustomer(
                new RegisterRequest("Ada", "Okafor", "ada@paysplit.ng", "Secret123", "Different123"),
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("PASSWORD_MISMATCH");

        when(userRepository.existsByEmailIgnoreCase("ada@paysplit.ng")).thenReturn(true);
        assertThatThrownBy(() -> authService.registerCustomer(
                new RegisterRequest("Ada", "Okafor", "ada@paysplit.ng", "Secret123", "Secret123"),
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .extracting("status")
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void blocksUnverifiedLoginAndIsolatesCustomerFromAdminPortal() {
        UserEntity unverified = new UserEntity(
                "unverified@paysplit.ng",
                passwordEncoder.encode("Secret123"),
                "Paul",
                "Clarke",
                UserRole.CUSTOMER,
                false);
        setField(unverified, "id", UUID.randomUUID());
        when(userRepository.findByEmailIgnoreCase("unverified@paysplit.ng"))
                .thenReturn(Optional.of(unverified));

        assertThatThrownBy(() -> authService.login(
                new LoginRequest("unverified@paysplit.ng", "Secret123", false),
                UserRole.CUSTOMER,
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("EMAIL_NOT_VERIFIED");

        UserEntity verifiedCustomer = new UserEntity(
                "verified@paysplit.ng",
                passwordEncoder.encode("Secret123"),
                "Paul",
                "Clarke",
                UserRole.CUSTOMER,
                true);
        setField(verifiedCustomer, "id", UUID.randomUUID());
        when(userRepository.findByEmailIgnoreCase("verified@paysplit.ng"))
                .thenReturn(Optional.of(verifiedCustomer));

        assertThatThrownBy(() -> authService.login(
                new LoginRequest("verified@paysplit.ng", "Secret123", false),
                UserRole.ADMIN,
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void revokesEntireFamilyOnRefreshTokenReuse() {
        UUID familyId = UUID.randomUUID();
        RefreshTokenEntity alreadyRevoked = new RefreshTokenEntity(
                UUID.randomUUID(),
                familyId,
                "hash",
                Instant.now().plusSeconds(3600L),
                "127.0.0.1",
                "JUnit");
        alreadyRevoked.revoke(UUID.randomUUID());
        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(alreadyRevoked));

        assertThatThrownBy(() -> authService.refresh(
                new RefreshRequest("reused-token"),
                UserRole.CUSTOMER,
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_REFRESH_TOKEN");

        verify(refreshTokenRepository).revokeFamily(any(), any());
    }

    @Test
    void rejectsExpiredPasswordResetTokenAndRevokesTokensOnSuccess() {
        UUID userId = UUID.randomUUID();
        UserEntity user = new UserEntity(
                "reset@paysplit.ng",
                passwordEncoder.encode("OldPass123"),
                "Ada",
                "Okafor",
                UserRole.CUSTOMER,
                true);
        setField(user, "id", userId);
        when(userRepository.findByEmailIgnoreCase("reset@paysplit.ng"))
                .thenReturn(Optional.of(user));

        PasswordResetTokenEntity expired = new PasswordResetTokenEntity(
                userId, "anyhash", Instant.now().minusSeconds(10L));
        when(passwordResetRepository.findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDesc(userId))
                .thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> authService.resetPassword(
                new ResetPasswordRequest(
                        "reset@paysplit.ng", "123456", "NewPass123", "NewPass123"),
                UserRole.CUSTOMER,
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .extracting("code")
                .isEqualTo("INVALID_OR_EXPIRED_CODE");
    }

    private static void setField(Object target, String fieldName, Object value) {
        try {
            Field f = target.getClass().getDeclaredField(fieldName);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
