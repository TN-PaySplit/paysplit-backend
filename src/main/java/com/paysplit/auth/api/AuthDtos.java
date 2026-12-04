package com.paysplit.auth.api;

import com.paysplit.auth.domain.UserEntity;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class AuthDtos {

    private static final String PASSWORD_REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$";
    private static final String PASSWORD_MESSAGE =
            "Password must include at least one uppercase letter, one lowercase letter, and one digit";

    private AuthDtos() {}

    public record RegisterRequest(
            @NotBlank(message = "First name is required")
            @Size(max = 100, message = "First name is too long")
            String firstName,
            @NotBlank(message = "Last name is required")
            @Size(max = 100, message = "Last name is too long")
            String lastName,
            @NotBlank(message = "Email address is required")
            @Email(message = "Enter a valid email address")
            @Size(max = 255)
            String email,
            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 128, message = "Password must be between 8 and 128 characters")
            @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE)
            String password,
            @NotBlank(message = "Confirm password is required")
            String confirmPassword) {}

    public record RegisterResponse(
            UUID userId, String email, boolean emailVerified, String message) {}

    public record VerifyEmailRequest(
            @NotBlank(message = "Email address is required")
            @Email(message = "Enter a valid email address")
            String email,
            @NotBlank(message = "Verification code is required")
            @Pattern(regexp = "^\\d{6}$", message = "Verification code must be 6 digits")
            String code) {}

    public record ResendVerificationRequest(
            @NotBlank(message = "Email address is required")
            @Email(message = "Enter a valid email address")
            String email) {}

    public record LoginRequest(
            @NotBlank(message = "Email address is required")
            @Email(message = "Enter a valid email address")
            String email,
            @NotBlank(message = "Password is required")
            String password,
            Boolean rememberMe) {

        public boolean isRememberMe() {
            return Boolean.TRUE.equals(rememberMe);
        }
    }

    public record RefreshRequest(
            @NotBlank(message = "Refresh token is required") String refreshToken) {}

    public record LogoutRequest(String refreshToken) {}

    public record ForgotPasswordRequest(
            @NotBlank(message = "Email address is required")
            @Email(message = "Enter a valid email address")
            String email) {}

    public record ResetPasswordRequest(
            @NotBlank(message = "Email address is required")
            @Email(message = "Enter a valid email address")
            String email,
            @NotBlank(message = "Reset code is required")
            @Pattern(regexp = "^\\d{6}$", message = "Reset code must be 6 digits")
            String code,
            @NotBlank(message = "New password is required")
            @Size(min = 8, max = 128, message = "Password must be between 8 and 128 characters")
            @Pattern(regexp = PASSWORD_REGEX, message = PASSWORD_MESSAGE)
            String newPassword,
            @NotBlank(message = "Confirm password is required")
            String confirmPassword) {}

    public record UserProfileResponse(
            UUID id,
            String firstName,
            String lastName,
            String email,
            String phoneNumber,
            String countryCode,
            String currencyCode,
            String timezone,
            String role,
            boolean emailVerified,
            String kycStatus,
            Instant createdAt) {

        public static UserProfileResponse from(UserEntity user) {
            return new UserProfileResponse(
                    user.getId(),
                    user.getFirstName(),
                    user.getLastName(),
                    user.getEmail(),
                    user.getPhoneNumber(),
                    user.getCountryCode(),
                    user.getCurrencyCode(),
                    user.getTimezone(),
                    user.getRole().name(),
                    user.isEmailVerified(),
                    user.getKycStatus().name(),
                    user.getCreatedAt());
        }
    }

    public record AuthSessionResponse(
            String accessToken,
            String refreshToken,
            long accessExpiresInSeconds,
            long refreshExpiresInSeconds,
            UserProfileResponse user) {}

    public record MessageResponse(String message) {}
}
