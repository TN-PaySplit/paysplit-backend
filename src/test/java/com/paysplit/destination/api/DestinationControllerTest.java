package com.paysplit.destination.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.config.WebMvcConfig;
import com.paysplit.common.security.JwtProperties;
import com.paysplit.common.security.JwtService;
import com.paysplit.common.security.OnboardingGuardInterceptor;
import com.paysplit.common.security.SecurityConfig;
import com.paysplit.common.web.GlobalExceptionHandler;
import com.paysplit.destination.api.DestinationDtos.BankDto;
import com.paysplit.destination.api.DestinationDtos.BeneficiaryResponse;
import com.paysplit.destination.api.DestinationDtos.ResolveBankAccountResponse;
import com.paysplit.destination.api.DestinationDtos.WalletSummaryResponse;
import com.paysplit.destination.application.BankDirectoryService;
import com.paysplit.destination.application.BeneficiaryService;
import com.paysplit.destination.application.WalletService;
import com.paysplit.destination.domain.BeneficiaryStatus;
import com.paysplit.destination.domain.WalletCategory;
import com.paysplit.kyc.domain.VerificationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({WalletController.class, BeneficiaryController.class, BankDirectoryController.class})
@ActiveProfiles("test")
@EnableConfigurationProperties(JwtProperties.class)
@Import({
    SecurityConfig.class,
    JwtService.class,
    GlobalExceptionHandler.class,
    OnboardingGuardInterceptor.class,
    WebMvcConfig.class,
    DestinationControllerTest.MockConfig.class
})
class DestinationControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private SalaryAccountRepository salaryAccountRepository;
    @Autowired private WalletService walletService;
    @Autowired private BeneficiaryService beneficiaryService;
    @Autowired private BankDirectoryService bankDirectoryService;

    @Test
    void walletsRejectsUnverifiedUserWithKycNotApproved() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity unverified = new UserEntity(
                "ada@paysplit.ng", "hash", "Ada", "Okafor", UserRole.CUSTOMER, true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(unverified));

        String token = jwtService.issueAccessToken(
                userId, "ada@paysplit.ng", UserRole.CUSTOMER.name(), true, "NOT_STARTED");

        mockMvc.perform(get("/api/v1/wallets")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("KYC_NOT_APPROVED"));
    }

    @Test
    void verifiedUserCanCreateWalletResolveAccountAndAddBeneficiary() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity verified = new UserEntity(
                "ada@paysplit.ng", "hash", "Ada", "Okafor", UserRole.CUSTOMER, true);
        verified.updateKycStatus(VerificationStatus.APPROVED);
        when(userRepository.findById(userId)).thenReturn(Optional.of(verified));
        when(salaryAccountRepository.existsByUserIdAndStatus(userId, SalaryAccountStatus.ACTIVE))
                .thenReturn(true);

        UUID walletId = UUID.randomUUID();
        when(walletService.createWallet(eq(userId), any(), any(), any()))
                .thenReturn(new WalletSummaryResponse(
                        walletId,
                        "Emergency Fund",
                        WalletCategory.EMERGENCY,
                        "#2689D4",
                        "NGN",
                        0L,
                        150_000_00L,
                        0,
                        Instant.now()));

        when(bankDirectoryService.listBanks("NG"))
                .thenReturn(List.of(new BankDto("058", "GTBank", "gtbank")));
        when(bankDirectoryService.resolveBankAccount("058", "0123456789"))
                .thenReturn(new ResolveBankAccountResponse(
                        "058", "GTBank", "0123456789", "CHIDERA EZE"));

        UUID benId = UUID.randomUUID();
        when(beneficiaryService.createBeneficiary(eq(userId), any(), any(), any()))
                .thenReturn(new BeneficiaryResponse(
                        benId,
                        "058",
                        "GTBank",
                        "******6789",
                        "0123456789",
                        "CHIDERA EZE",
                        "Rent",
                        "Flat share",
                        BeneficiaryStatus.ACTIVE,
                        Instant.now()));

        String token = jwtService.issueAccessToken(
                userId, "ada@paysplit.ng", UserRole.CUSTOMER.name(), true, "APPROVED");

        mockMvc.perform(post("/api/v1/wallets")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Emergency Fund",
                                  "category": "EMERGENCY",
                                  "accentColor": "#2689D4",
                                  "targetAmountMinor": 15000000
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Emergency Fund"));

        mockMvc.perform(post("/api/v1/banks/resolve")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bankCode": "058",
                                  "accountNumber": "0123456789"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountName").value("CHIDERA EZE"));

        mockMvc.perform(post("/api/v1/beneficiaries")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "bankCode": "058",
                                  "accountNumber": "0123456789",
                                  "category": "Rent",
                                  "narration": "Flat share"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.maskedAccountNumber").value("******6789"));
    }

    @TestConfiguration
    static class MockConfig {
        @Bean
        WalletService walletService() {
            return mock(WalletService.class);
        }

        @Bean
        BeneficiaryService beneficiaryService() {
            return mock(BeneficiaryService.class);
        }

        @Bean
        BankDirectoryService bankDirectoryService() {
            return mock(BankDirectoryService.class);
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
