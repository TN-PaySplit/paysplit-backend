package com.paysplit.transaction.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.auth.api.ProfileSettingsController;
import com.paysplit.auth.api.ProfileSettingsDtos.ProfileSettingsResponse;
import com.paysplit.auth.application.ProfileSettingsService;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.config.WebMvcConfig;
import com.paysplit.common.security.JwtProperties;
import com.paysplit.common.security.JwtService;
import com.paysplit.common.security.OnboardingGuardInterceptor;
import com.paysplit.common.security.SecurityConfig;
import com.paysplit.common.web.GlobalExceptionHandler;
import com.paysplit.dashboard.api.DashboardController;
import com.paysplit.dashboard.api.DashboardDtos.DashboardSummaryResponse;
import com.paysplit.dashboard.application.DashboardService;
import com.paysplit.notification.api.NotificationController;
import com.paysplit.notification.api.NotificationDtos.NotificationListResponse;
import com.paysplit.notification.application.NotificationService;
import com.paysplit.transaction.api.TransactionDtos.TransactionPageResponse;
import com.paysplit.transaction.application.TransactionService;
import java.nio.charset.StandardCharsets;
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

@WebMvcTest({
    DashboardController.class,
    TransactionController.class,
    NotificationController.class,
    ProfileSettingsController.class
})
@ActiveProfiles("test")
@EnableConfigurationProperties(JwtProperties.class)
@Import({
    SecurityConfig.class,
    JwtService.class,
    GlobalExceptionHandler.class,
    OnboardingGuardInterceptor.class,
    WebMvcConfig.class,
    DashboardTransactionsSettingsControllerTest.MockConfig.class
})
class DashboardTransactionsSettingsControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtService jwtService;
    @Autowired private DashboardService dashboardService;
    @Autowired private TransactionService transactionService;
    @Autowired private NotificationService notificationService;
    @Autowired private ProfileSettingsService profileSettingsService;

    @Test
    void customerCanFetchDashboardTransactionsExportsNotificationsAndProfile() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = jwtService.issueAccessToken(
                userId, "paul@paysplit.ng", UserRole.CUSTOMER.name(), true, "APPROVED");

        when(dashboardService.getSummary(userId, 6))
                .thenReturn(new DashboardSummaryResponse(
                        "NGN",
                        "APPROVED",
                        true,
                        null,
                        850_000_00L,
                        850_000_00L,
                        0L,
                        0L,
                        0,
                        0,
                        850_000_00L,
                        0L,
                        0L,
                        0L,
                        850_000_00L,
                        0,
                        0,
                        "AVAILABLE",
                        false,
                        850_000_00L,
                        null,
                        List.of(),
                        List.of(),
                        List.of(),
                        1L,
                        List.of()));

        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.salaryAccountBalanceMinor").value(850_000_00L));

        when(transactionService.listTransactions(
                eq(userId), any(), any(), any(), any(), any(), eq(0), eq(10)))
                .thenReturn(new TransactionPageResponse(List.of(), 0, 10, 0L, 0, 0L, 0L, 0L));

        mockMvc.perform(get("/api/v1/transactions")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        when(transactionService.generateStatementCsv(eq(userId), any(), any(), any()))
                .thenReturn("Reference,Date\r\n".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(get("/api/v1/transactions/statement.csv")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv; charset=UTF-8"))
                .andExpect(content().string("Reference,Date\r\n"));

        when(notificationService.listNotifications(userId, 20))
                .thenReturn(new NotificationListResponse(0L, List.of()));

        mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));

        when(profileSettingsService.updateProfile(eq(userId), any(), any(), any()))
                .thenReturn(new ProfileSettingsResponse(
                        userId,
                        "paul@paysplit.ng",
                        "Paul",
                        "Adeyemi",
                        "+2348034567890",
                        "NG",
                        "NGN",
                        "Africa/Lagos",
                        "APPROVED",
                        true,
                        null,
                        Instant.now()));

        mockMvc.perform(patch("/api/v1/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"Paul","lastName":"Adeyemi","phoneNumber":"+2348034567890",\
                                "timezone":"Africa/Lagos"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.firstName").value("Paul"));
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
        DashboardService dashboardService() {
            return mock(DashboardService.class);
        }

        @Bean
        TransactionService transactionService() {
            return mock(TransactionService.class);
        }

        @Bean
        NotificationService notificationService() {
            return mock(NotificationService.class);
        }

        @Bean
        ProfileSettingsService profileSettingsService() {
            return mock(ProfileSettingsService.class);
        }
    }
}
