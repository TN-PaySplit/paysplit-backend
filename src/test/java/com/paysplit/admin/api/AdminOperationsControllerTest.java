package com.paysplit.admin.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.admin.api.AdminDtos.AdminAuditLogPageResponse;
import com.paysplit.admin.api.AdminDtos.AdminOverviewResponse;
import com.paysplit.admin.api.AdminDtos.AdminSystemStatusResponse;
import com.paysplit.admin.api.AdminDtos.AdminTestPayInDto;
import com.paysplit.admin.api.AdminDtos.AdminTransactionsPageResponse;
import com.paysplit.admin.api.AdminDtos.AdminUsersPageResponse;
import com.paysplit.admin.application.AdminOperationsService;
import com.paysplit.auth.application.ProfileSettingsService;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.config.WebMvcConfig;
import com.paysplit.common.security.JwtProperties;
import com.paysplit.common.security.JwtService;
import com.paysplit.common.security.OnboardingGuardInterceptor;
import com.paysplit.common.security.SecurityConfig;
import com.paysplit.common.web.GlobalExceptionHandler;
import java.time.Instant;
import java.util.List;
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

@WebMvcTest(AdminOperationsController.class)
@ActiveProfiles("test")
@EnableConfigurationProperties(JwtProperties.class)
@Import({
    SecurityConfig.class,
    JwtService.class,
    GlobalExceptionHandler.class,
    OnboardingGuardInterceptor.class,
    WebMvcConfig.class,
    AdminOperationsControllerTest.MockConfig.class
})
class AdminOperationsControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private AdminOperationsService adminOperationsService;

    @Test
    void adminCanAccessOverviewUsersTransactionsAuditSystemStatusAndSimulatePayIn()
            throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID targetUserId = UUID.randomUUID();
        String adminToken = jwtService.issueAccessToken(
                adminId, "admin@paysplit.ng", UserRole.ADMIN.name(), true, "NOT_STARTED");

        when(adminOperationsService.getOverview())
                .thenReturn(new AdminOverviewResponse(
                        8L, 5L, 63, 1L, 55_612_500_00L, 7L, 0L, 0L, List.of(), List.of()));
        when(adminOperationsService.listUsers(null, null, null, 0, 10))
                .thenReturn(new AdminUsersPageResponse(List.of(), 0, 10, 0L, 0));
        when(adminOperationsService.listGlobalTransactions(null, null, null, 0, 15))
                .thenReturn(new AdminTransactionsPageResponse(List.of(), 0, 15, 0L, 0));
        when(adminOperationsService.listAuditLogs(null, 0, 15))
                .thenReturn(new AdminAuditLogPageResponse(List.of(), 0, 15, 0L, 0));
        when(adminOperationsService.getSystemStatus())
                .thenReturn(new AdminSystemStatusResponse(
                        true, false, true, "NGN", "Africa/Lagos", 2L, 0L, 0L, 0L, List.of()));
        when(adminOperationsService.simulateSalaryPayIn(
                eq(adminId), eq("idem-payin-1"), any(), any(), any()))
                .thenReturn(new AdminTestPayInDto(
                        UUID.randomUUID(),
                        adminId,
                        "admin@paysplit.ng",
                        targetUserId,
                        "Paul Adeyemi",
                        "paul@paysplit.ng",
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "admin-payin:idem-payin-1",
                        "ADM-SIM-1010",
                        "Talent Nation",
                        500_000_00L,
                        "NGN",
                        true,
                        "COMPLETED",
                        "Test payroll",
                        Instant.now()));

        mockMvc.perform(get("/api/v1/admin/overview")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalUsers").value(8))
                .andExpect(jsonPath("$.verifiedUsers").value(5));

        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/transactions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/audit-logs")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/admin/system-status")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paystackConfigured").value(true));

        mockMvc.perform(post("/api/v1/admin/pay-ins")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Idempotency-Key", "idem-payin-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + targetUserId + "\",\"amountMinor\":50000000}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void customerIsForbiddenFromAdminEndpoints() throws Exception {
        UUID customerId = UUID.randomUUID();
        String customerToken = jwtService.issueAccessToken(
                customerId, "paul@paysplit.ng", UserRole.CUSTOMER.name(), true, "APPROVED");

        mockMvc.perform(get("/api/v1/admin/overview")
                        .header("Authorization", "Bearer " + customerToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @TestConfiguration
    static class MockConfig {
        @Bean
        AdminOperationsService adminOperationsService() {
            return mock(AdminOperationsService.class);
        }

        @Bean
        ProfileSettingsService profileSettingsService() {
            return mock(ProfileSettingsService.class);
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
