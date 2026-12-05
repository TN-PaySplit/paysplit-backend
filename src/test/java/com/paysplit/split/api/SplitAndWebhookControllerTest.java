package com.paysplit.split.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paysplit.account.domain.PaymentProvider;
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
import com.paysplit.integration.paystack.PaystackPaymentAdapter;
import com.paysplit.integration.paystack.PaystackProperties;
import com.paysplit.kyc.domain.VerificationStatus;
import com.paysplit.split.api.SplitDtos.SplitRulesOverviewResponse;
import com.paysplit.split.application.SalaryDepositService;
import com.paysplit.split.application.SplitExecutionService;
import com.paysplit.split.application.SplitRuleService;
import com.paysplit.transfer.api.PaystackWebhookController;
import com.paysplit.transfer.application.PaystackWebhookService;
import com.paysplit.transfer.application.TransferSettlementService;
import com.paysplit.transfer.domain.WebhookEventEntity;
import com.paysplit.transfer.domain.WebhookEventRepository;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
import tools.jackson.databind.json.JsonMapper;

@WebMvcTest({
    SplitRuleController.class,
    SplitExecutionController.class,
    PaystackWebhookController.class
})
@ActiveProfiles("test")
@EnableConfigurationProperties(JwtProperties.class)
@Import({
    SecurityConfig.class,
    JwtService.class,
    GlobalExceptionHandler.class,
    OnboardingGuardInterceptor.class,
    WebMvcConfig.class,
    SplitAndWebhookControllerTest.MockConfig.class
})
class SplitAndWebhookControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private UserRepository userRepository;
    @Autowired private SalaryAccountRepository salaryAccountRepository;
    @Autowired private SplitRuleService splitRuleService;
    @Autowired private WebhookEventRepository webhookEventRepository;

    @Test
    void splitRulesRequiresApprovedKyc() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity unverified = new UserEntity(
                "ada@paysplit.ng", "hash", "Ada", "Okafor", UserRole.CUSTOMER, true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(unverified));

        String token = jwtService.issueAccessToken(
                userId, "ada@paysplit.ng", UserRole.CUSTOMER.name(), true, "NOT_STARTED");

        mockMvc.perform(get("/api/v1/split-rules")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("KYC_NOT_APPROVED"));
    }

    @Test
    void verifiedUserCanFetchSplitRulesOverview() throws Exception {
        UUID userId = UUID.randomUUID();
        UserEntity verified = new UserEntity(
                "ada@paysplit.ng", "hash", "Ada", "Okafor", UserRole.CUSTOMER, true);
        verified.updateKycStatus(VerificationStatus.APPROVED);
        when(userRepository.findById(userId)).thenReturn(Optional.of(verified));
        when(salaryAccountRepository.existsByUserIdAndStatus(userId, SalaryAccountStatus.ACTIVE))
                .thenReturn(true);
        when(splitRuleService.getRulesOverview(eq(userId), any(), any()))
                .thenReturn(new SplitRulesOverviewResponse(
                        "NGN",
                        850_000_00L,
                        "EXPECTED_SALARY",
                        0L,
                        0L,
                        0L,
                        0L,
                        0L,
                        850_000_00L,
                        0,
                        0,
                        0,
                        0,
                        List.of(),
                        List.of()));

        String token = jwtService.issueAccessToken(
                userId, "ada@paysplit.ng", UserRole.CUSTOMER.name(), true, "APPROVED");

        mockMvc.perform(get("/api/v1/split-rules")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.salaryBaselineMinor").value(850_000_00L));
    }

    @Test
    void paystackWebhookRejectsInvalidSignatureAndDeduplicatesValidEvent() throws Exception {
        String body = """
                {"event":"charge.success","data":{"id":9001,"reference":"PSK_REF_9001",\
                "amount":50000000,"currency":"NGN"}}
                """;
        byte[] raw = body.getBytes(StandardCharsets.UTF_8);

        mockMvc.perform(post("/api/v1/webhooks/paystack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-paystack-signature", "bad-signature")
                        .content(raw))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_WEBHOOK_SIGNATURE"));

        String validSig = hmacSha512("local-paystack-webhook-secret", raw);
        when(webhookEventRepository.existsByProviderAndProviderEventId("PAYSTACK", "charge.success:9001"))
                .thenReturn(false)
                .thenReturn(true);
        when(webhookEventRepository.save(any(WebhookEventEntity.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(post("/api/v1/webhooks/paystack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-paystack-signature", validSig)
                        .content(raw))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("processed"));

        mockMvc.perform(post("/api/v1/webhooks/paystack")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("x-paystack-signature", validSig)
                        .content(raw))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("duplicate_ignored"));
    }

    private static String hmacSha512(String secret, byte[] payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return HexFormat.of().formatHex(mac.doFinal(payload));
    }

    @TestConfiguration
    static class MockConfig {
        @Bean
        UserRepository userRepository() {
            return mock(UserRepository.class);
        }

        @Bean
        SalaryAccountRepository salaryAccountRepository() {
            return mock(SalaryAccountRepository.class);
        }

        @Bean
        SplitRuleService splitRuleService() {
            return mock(SplitRuleService.class);
        }

        @Bean
        SplitExecutionService splitExecutionService() {
            return mock(SplitExecutionService.class);
        }

        @Bean
        WebhookEventRepository webhookEventRepository() {
            return mock(WebhookEventRepository.class);
        }

        @Bean
        SalaryDepositService salaryDepositService() {
            return mock(SalaryDepositService.class);
        }

        @Bean
        TransferSettlementService transferSettlementService() {
            return mock(TransferSettlementService.class);
        }

        @Bean
        PaymentProvider paymentProvider() {
            return new PaystackPaymentAdapter(
                    new PaystackProperties("https://api.paystack.co", "", "wema-bank"));
        }

        @Bean
        PaystackWebhookService paystackWebhookService(
                PaymentProvider paymentProvider,
                WebhookEventRepository webhookEventRepository,
                SalaryAccountRepository salaryAccountRepository,
                SalaryDepositService salaryDepositService,
                SplitExecutionService splitExecutionService,
                TransferSettlementService transferSettlementService,
                JsonMapper jsonMapper) {
            return new PaystackWebhookService(
                    paymentProvider,
                    webhookEventRepository,
                    salaryAccountRepository,
                    salaryDepositService,
                    splitExecutionService,
                    transferSettlementService,
                    jsonMapper);
        }
    }
}
