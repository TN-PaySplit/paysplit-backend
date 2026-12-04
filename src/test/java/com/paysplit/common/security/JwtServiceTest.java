package com.paysplit.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

class JwtServiceTest {

    @Test
    void issuesAndDecodesAccessTokenClaimsAccurately() {
        JwtProperties props = new JwtProperties(
                "0123456789abcdef0123456789abcdef",
                "paysplit-api",
                15L,
                7L,
                30L);
        JwtService jwtService = new JwtService(props);

        UUID userId = UUID.randomUUID();
        String token = jwtService.issueAccessToken(
                userId, "ada@paysplit.ng", "CUSTOMER", true, "NOT_STARTED");

        Jwt decoded = jwtService.getDecoder().decode(token);
        assertThat(decoded.getSubject()).isEqualTo(userId.toString());
        assertThat(decoded.getClaimAsString("email")).isEqualTo("ada@paysplit.ng");
        assertThat(decoded.getClaimAsString("role")).isEqualTo("CUSTOMER");
        assertThat(decoded.getClaimAsBoolean("emailVerified")).isTrue();
        assertThat(decoded.getClaimAsString("kycStatus")).isEqualTo("NOT_STARTED");
    }

    @Test
    void rejectsShortSecrets() {
        JwtProperties shortProps = new JwtProperties("too-short", "paysplit-api", 15L, 7L, 30L);
        assertThatThrownBy(() -> new JwtService(shortProps))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
