package com.paysplit.dashboard.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.dashboard.api.DashboardDtos.DashboardSummaryResponse;
import com.paysplit.destination.api.DestinationDtos.WalletSummaryResponse;
import com.paysplit.destination.application.WalletService;
import com.paysplit.destination.domain.WalletCategory;
import com.paysplit.kyc.domain.VerificationStatus;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.notification.api.NotificationDtos.NotificationListResponse;
import com.paysplit.notification.application.NotificationService;
import com.paysplit.notification.domain.NotificationPreferenceEntity;
import com.paysplit.notification.domain.NotificationPreferenceRepository;
import com.paysplit.notification.domain.NotificationRepository;
import com.paysplit.split.domain.SalaryDepositRepository;
import com.paysplit.split.domain.SplitAllocationType;
import com.paysplit.split.domain.SplitDestinationType;
import com.paysplit.split.domain.SplitRuleEntity;
import com.paysplit.split.domain.SplitRuleRepository;
import com.paysplit.split.domain.SplitRuleStatus;
import com.paysplit.transaction.api.TransactionDtos.TransactionPageResponse;
import com.paysplit.transaction.application.TransactionService;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DashboardAndNotificationServiceTest {

    @Test
    void dashboardComputesKpisAndPartitionBreakdownAccurately() throws Exception {
        UUID userId = UUID.randomUUID();
        UserRepository userRepository = mock(UserRepository.class);
        SalaryAccountRepository salaryAccountRepository = mock(SalaryAccountRepository.class);
        SalaryDepositRepository salaryDepositRepository = mock(SalaryDepositRepository.class);
        SplitRuleRepository splitRuleRepository = mock(SplitRuleRepository.class);
        LedgerAccountRepository ledgerAccountRepository = mock(LedgerAccountRepository.class);
        LedgerService ledgerService = mock(LedgerService.class);
        WalletService walletService = mock(WalletService.class);
        TransactionService transactionService = mock(TransactionService.class);
        NotificationService notificationService = mock(NotificationService.class);

        DashboardService dashboardService = new DashboardService(
                userRepository,
                salaryAccountRepository,
                salaryDepositRepository,
                splitRuleRepository,
                ledgerAccountRepository,
                ledgerService,
                walletService,
                transactionService,
                notificationService);

        UserEntity user = new UserEntity(
                "paul@paysplit.ng", "h", "Paul", "Adeyemi", UserRole.CUSTOMER, true);
        user.updateKycStatus(VerificationStatus.APPROVED);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        SalaryAccountEntity salaryAccount = new SalaryAccountEntity(
                userId,
                "PAYSTACK",
                "CUS_1",
                "DVA_1",
                "Wema Bank",
                "9012345678",
                "PaySplit / Paul",
                "NGN",
                SalaryAccountStatus.ACTIVE);
        salaryAccount.updateSchedule("Talent Nation", 850_000_00L, (short) 28);
        setId(salaryAccount, UUID.randomUUID());
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.of(salaryAccount));

        UUID salaryLedgerId = UUID.randomUUID();
        LedgerAccountEntity salaryLedger = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_SALARY, salaryAccount.getId(), "NGN", false);
        setId(salaryLedger, salaryLedgerId);
        when(ledgerAccountRepository.findByUserIdAndAccountTypeAndCurrencyCode(
                userId, LedgerAccountType.USER_SALARY, "NGN"))
                .thenReturn(Optional.of(salaryLedger));
        when(ledgerService.deriveBalanceMinor(salaryLedgerId)).thenReturn(630_000_00L);
        when(ledgerAccountRepository.findByUserIdAndAccountTypeAndCurrencyCode(
                userId, LedgerAccountType.USER_PENDING_PAYOUT, "NGN"))
                .thenReturn(Optional.empty());
        when(salaryDepositRepository.sumUnallocatedMinorByUserId(userId)).thenReturn(630_000_00L);
        when(salaryDepositRepository.findTopByUserIdOrderByReceivedAtDesc(userId))
                .thenReturn(Optional.empty());

        when(walletService.listWallets(userId)).thenReturn(List.of(
                new WalletSummaryResponse(
                        UUID.randomUUID(),
                        "Emergency Buffer",
                        WalletCategory.EMERGENCY,
                        "#2689D4",
                        "NGN",
                        170_000_00L,
                        500_000_00L,
                        34,
                        Instant.now())));

        SplitRuleEntity walletRule = new SplitRuleEntity(
                userId,
                "Emergency 20%",
                SplitDestinationType.WALLET,
                UUID.randomUUID(),
                SplitAllocationType.PERCENTAGE,
                null,
                2000,
                (short) 1,
                SplitRuleStatus.ACTIVE,
                "NGN");
        SplitRuleEntity benRule = new SplitRuleEntity(
                userId,
                "Mom 50k",
                SplitDestinationType.BENEFICIARY,
                UUID.randomUUID(),
                SplitAllocationType.FIXED,
                50_000_00L,
                null,
                (short) 2,
                SplitRuleStatus.ACTIVE,
                "NGN");
        when(splitRuleRepository
                .findAllByUserIdAndStatusAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
                        userId, SplitRuleStatus.ACTIVE))
                .thenReturn(List.of(walletRule, benRule));

        when(transactionService.loadFilteredTransactions(
                eq(userId), eq("ALL"), eq("ALL"), any(), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of());
        when(transactionService.listTransactions(userId, "ALL", "ALL", null, null, null, 0, 6))
                .thenReturn(new TransactionPageResponse(List.of(), 0, 6, 0L, 0, 0L, 0L, 0L));
        when(notificationService.listNotifications(userId, 5))
                .thenReturn(new NotificationListResponse(0L, List.of()));

        DashboardSummaryResponse summary = dashboardService.getSummary(userId, 6);

        assertThat(summary.salaryAccountBalanceMinor()).isEqualTo(630_000_00L);
        assertThat(summary.totalInWalletsMinor()).isEqualTo(170_000_00L);
        assertThat(summary.targetWalletCount()).isEqualTo(1);
        assertThat(summary.projectedWalletAllocationMinor()).isEqualTo(170_000_00L);
        assertThat(summary.projectedBeneficiaryAllocationMinor()).isEqualTo(50_000_00L);
        assertThat(summary.projectedSplitAllocationMinor()).isEqualTo(220_000_00L);
        assertThat(summary.projectedRemainderMinor()).isEqualTo(630_000_00L);
        assertThat(summary.fundStatus()).isEqualTo("AVAILABLE");
        assertThat(summary.monthlyCashFlow()).hasSize(6);
    }

    @Test
    void notificationServiceRespectsInAppPreferenceToggle() {
        UUID userId = UUID.randomUUID();
        NotificationRepository notifRepo = mock(NotificationRepository.class);
        NotificationPreferenceRepository prefRepo = mock(NotificationPreferenceRepository.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        NotificationService service =
                new NotificationService(notifRepo, prefRepo, auditLogService);

        NotificationPreferenceEntity disabledPrefs = new NotificationPreferenceEntity(userId);
        disabledPrefs.update(true, true, true, true, true, false);
        when(prefRepo.findById(userId)).thenReturn(Optional.of(disabledPrefs));

        service.createInAppNotification(
                userId, "SALARY_RECEIVED", "Salary", "Msg", "/transactions", Map.of());

        verify(notifRepo, never()).save(any());
    }

    private static void setId(Object entity, UUID id) throws Exception {
        Field field = entity.getClass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(entity, id);
    }
}
