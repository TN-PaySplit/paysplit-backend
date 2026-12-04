package com.paysplit.kyc.api;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paysplit.account.api.SalaryAccountController;
import com.paysplit.account.api.SalaryAccountDtos.SalaryAccountViewResponse;
import com.paysplit.account.application.SalaryAccountService;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.config.WebMvcConfig;
import com.paysplit.common.security.JwtProperties;
import com.paysplit.common.security.JwtService;
import com.paysplit.common.security.OnboardingGuardInterceptor;
import com.paysplit.common.security.SecurityConfig;
import com.paysplit.common.web.GlobalExceptionHandler;
import com.paysplit.kyc.application.KycService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({OnboardingController.class, KycController.class, SalaryAccountController.class})
@ActiveProfiles("test")
@EnableConfigurationProperties(JwtProperties.class)
@Import({
    SecurityConfig.class,
    JwtService.class,
    GlobalExceptionHandler.class,
    OnboardingGuardInterceptor.class,
    WebMvcConfig.class,
    OnboardingKycControllerTest.MockConfig.class
})
class OnboardingKycControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private SalaryAccountService salaryAccountService;

    @Test
    void provisionRejectsUnverifiedUserWithKycNotApprovedGuard() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity unverified =
                new UserEntity("ada@paysplit.ng", "hash", "Ada", "Okafor", UserRole.CUSTOMER, true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(unverified));

        String token = jwtService.issueAccessToken(
                userId, "ada@paysplit.ng", UserRole.CUSTOMER.name(), true, "NOT_STARTED");

        mockMvc.perform(post("/api/v1/salary-account/provision")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("KYC_NOT_APPROVED"));
    }

    @Test
    void getSalaryAccountWorksForAuthenticatedUser() throws Exception {
        UUID userId = UUID.randomUUID();
        when(salaryAccountService.getSalaryAccount(userId))
                .thenReturn(new SalaryAccountViewResponse(false, "NOT_STARTED", null));

        String token = jwtService.issueAccessToken(
                userId, "ada@paysplit.ng", UserRole.CUSTOMER.name(), true, "NOT_STARTED");

        mockMvc.perform(get("/api/v1/salary-account")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provisioned").value(false))
                .andExpect(jsonPath("$.kycStatus").value("NOT_STARTED"));
    }

    @TestConfiguration
    static class MockConfig {
        @Bean
        KycService kycService() {
            return mock(KycService.class);
        }

        @Bean
        SalaryAccountService salaryAccountService() {
            return mock(SalaryAccountService.class);
        }

        @Bean
        UserRepository userRepository() {
            return mock(UserRepository.class);
        }

        @Bean
        SalaryAccountRepository salaryAccountRepository() {
            return mock(SalaryAccountRepository.class);
        }
    }
}
