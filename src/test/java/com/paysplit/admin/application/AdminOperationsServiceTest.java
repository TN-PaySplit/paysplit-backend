package com.paysplit.admin.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.account.application.SalaryAccountService;
import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.admin.api.AdminDtos.AdminKycReviewRequest;
import com.paysplit.admin.api.AdminDtos.AdminOverviewResponse;
import com.paysplit.admin.api.AdminDtos.AdminSystemStatusResponse;
import com.paysplit.admin.api.AdminDtos.AdminTestPayInDto;
import com.paysplit.admin.api.AdminDtos.SimulateSalaryPayInRequest;
import com.paysplit.admin.api.AdminDtos.UpdateUserStatusRequest;
import com.paysplit.admin.domain.AdminTestPayInEntity;
import com.paysplit.admin.domain.AdminTestPayInRepository;
import com.paysplit.audit.AuditLogRepository;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.RefreshTokenRepository;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.config.AppProperties;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.integration.dojah.DojahProperties;
import com.paysplit.integration.paystack.PaystackProperties;
import com.paysplit.integration.resend.ResendProperties;
import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import com.paysplit.kyc.domain.KycVerificationEntity;
import com.paysplit.kyc.domain.KycVerificationRepository;
import com.paysplit.kyc.domain.VerificationStatus;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerEntryRepository;
import com.paysplit.ledger.domain.LedgerTransactionRepository;
import com.paysplit.notification.application.NotificationService;
import com.paysplit.split.application.SalaryDepositService;
import com.paysplit.split.application.SplitExecutionService;
import com.paysplit.split.domain.SalaryDepositEntity;
import com.paysplit.split.domain.SalaryDepositRepository;
import com.paysplit.split.domain.SplitExecutionEntity;
import com.paysplit.split.domain.SplitExecutionRepository;
import com.paysplit.split.domain.SplitExecutionStatus;
import com.paysplit.split.domain.SplitExecutionTrigger;
import com.paysplit.split.domain.SplitRuleRepository;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import com.paysplit.transfer.domain.WebhookEventRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class AdminOperationsServiceTest {

    private UserRepository userRepository;
    private RefreshTokenRepository refreshTokenRepository;
    private KycVerificationRepository kycRepository;
    private SalaryAccountRepository salaryAccountRepository;
    private SalaryAccountService salaryAccountService;
    private WalletRepository walletRepository;
    private BeneficiaryRepository beneficiaryRepository;
    private SplitRuleRepository splitRuleRepository;
    private SalaryDepositRepository salaryDepositRepository;
    private SplitExecutionRepository splitExecutionRepository;
    private SalaryDepositService salaryDepositService;
    private SplitExecutionService splitExecutionService;
    private LedgerAccountRepository ledgerAccountRepository;
    private LedgerTransactionRepository ledgerTransactionRepository;
    private LedgerEntryRepository ledgerEntryRepository;
    private LedgerService ledgerService;
    private ExternalTransferRepository externalTransferRepository;
    private WebhookEventRepository webhookEventRepository;
    private AdminTestPayInRepository adminTestPayInRepository;
    private AuditLogRepository auditLogRepository;
    private AuditLogService auditLogService;
    private NotificationService notificationService;
    private AdminOperationsService service;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        kycRepository = mock(KycVerificationRepository.class);
        salaryAccountRepository = mock(SalaryAccountRepository.class);
        salaryAccountService = mock(SalaryAccountService.class);
        walletRepository = mock(WalletRepository.class);
        beneficiaryRepository = mock(BeneficiaryRepository.class);
        splitRuleRepository = mock(SplitRuleRepository.class);
        salaryDepositRepository = mock(SalaryDepositRepository.class);
        splitExecutionRepository = mock(SplitExecutionRepository.class);
        salaryDepositService = mock(SalaryDepositService.class);
        splitExecutionService = mock(SplitExecutionService.class);
        ledgerAccountRepository = mock(LedgerAccountRepository.class);
        ledgerTransactionRepository = mock(LedgerTransactionRepository.class);
        ledgerEntryRepository = mock(LedgerEntryRepository.class);
        ledgerService = mock(LedgerService.class);
        externalTransferRepository = mock(ExternalTransferRepository.class);
        webhookEventRepository = mock(WebhookEventRepository.class);
        adminTestPayInRepository = mock(AdminTestPayInRepository.class);
        auditLogRepository = mock(AuditLogRepository.class);
        auditLogService = mock(AuditLogService.class);
        notificationService = mock(NotificationService.class);

        service = new AdminOperationsService(
                userRepository,
                refreshTokenRepository,
                kycRepository,
                salaryAccountRepository,
                salaryAccountService,
                walletRepository,
                beneficiaryRepository,
                splitRuleRepository,
                salaryDepositRepository,
                splitExecutionRepository,
                salaryDepositService,
                splitExecutionService,
                ledgerAccountRepository,
                ledgerTransactionRepository,
                ledgerEntryRepository,
                ledgerService,
                externalTransferRepository,
                webhookEventRepository,
                adminTestPayInRepository,
                auditLogRepository,
                auditLogService,
                new PaystackProperties("https://api.paystack.co", "sk_test_secret", "wema-bank"),
                new DojahProperties("https://sandbox.dojah.io", "", "", "wh"),
                new ResendProperties("https://api.resend.com", "re_test_key", "PaySplit <no-reply@test>"),
                new AppProperties(List.of("http://localhost:3000"), "http://localhost:3000", "NGN", "Africa/Lagos"));
        service.setNotificationService(notificationService);
    }

    @Test
    void overviewComputesCustomerKpisAndVerificationRate() throws Exception {
        UserEntity customer = new UserEntity(
                "ada@paysplit.ng", "hash", "Ada", "Okafor", UserRole.CUSTOMER, true);
        customer.updateKycStatus(VerificationStatus.APPROVED);
        UUID customerId = UUID.randomUUID();
        setId(customer, customerId);

        when(userRepository.countByRole(UserRole.CUSTOMER)).thenReturn(8L);
        when(userRepository.countByRoleAndKycStatus(UserRole.CUSTOMER, VerificationStatus.APPROVED))
                .thenReturn(5L);
        when(userRepository.countByRoleAndKycStatusIn(eq(UserRole.CUSTOMER), any()))
                .thenReturn(1L);
        when(salaryDepositRepository.sumAllAmountMinor()).thenReturn(55_612_500_00L);
        when(salaryDepositRepository.countDistinctUsersWithDeposits()).thenReturn(7L);
        when(externalTransferRepository.countByStatusIn(any())).thenReturn(0L);
        when(webhookEventRepository.countByStatus("FAILED")).thenReturn(0L);
        when(userRepository.findAllByRoleOrderByCreatedAtDesc(UserRole.CUSTOMER))
                .thenReturn(List.of(customer));
        when(salaryAccountRepository.findAll()).thenReturn(List.of());
        when(salaryDepositRepository.findAllByOrderByReceivedAtDesc()).thenReturn(List.of());

        AdminOverviewResponse overview = service.getOverview();

        assertThat(overview.totalUsers()).isEqualTo(8L);
        assertThat(overview.verifiedUsers()).isEqualTo(5L);
        assertThat(overview.verificationRatePercent()).isEqualTo(63);
        assertThat(overview.pendingVerificationUsers()).isEqualTo(1L);
        assertThat(overview.totalSalaryPaidMinor()).isEqualTo(55_612_500_00L);
        assertThat(overview.paidUsersCount()).isEqualTo(7L);
        assertThat(overview.recentUsers()).hasSize(1);
    }

    @Test
    void suspendUserRevokesRefreshTokensAndRecordsAuditLog() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity customer = new UserEntity(
                "paul@paysplit.ng", "hash", "Paul", "Ade", UserRole.CUSTOMER, true);
        setId(customer, userId);

        when(userRepository.findById(userId)).thenReturn(Optional.of(customer));
        when(kycRepository.findTopByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(walletRepository.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId))
                .thenReturn(List.of());
        when(beneficiaryRepository.findAllByUserIdAndStatusNotOrderByCreatedAtDesc(eq(userId), any()))
                .thenReturn(List.of());
        when(splitRuleRepository.findAllByUserIdAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(userId))
                .thenReturn(List.of());
        when(salaryDepositRepository.findAllByUserIdOrderByReceivedAtDesc(userId)).thenReturn(List.of());
        when(splitExecutionRepository.findAllByUserIdOrderByCreatedAtDesc(eq(userId), any()))
                .thenReturn(new PageImpl<>(List.of()));

        var detail = service.updateUserStatus(
                adminId,
                userId,
                new UpdateUserStatusRequest(false, "Compliance hold"),
                "127.0.0.1",
                "Playwright");

        assertThat(detail.active()).isFalse();
        verify(refreshTokenRepository).revokeAllForUser(eq(userId), any(Instant.class));
        verify(auditLogService).record(
                eq(adminId),
                eq("ADMIN"),
                eq("ADMIN_USER_SUSPENDED"),
                eq("USER"),
                eq(userId.toString()),
                any(),
                eq("127.0.0.1"),
                eq("Playwright"));
    }

    @Test
    void approveKycProvisionsSalaryAccountAndSendsNotification() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UserEntity customer = new UserEntity(
                "chidi@paysplit.ng", "hash", "Chidi", "Obi", UserRole.CUSTOMER, true);
        customer.updateProfile("NG", "+2348012345678", "NGN", "Africa/Lagos");
        customer.updateKycStatus(VerificationStatus.PENDING_REVIEW);
        setId(customer, userId);

        KycVerificationEntity kyc = new KycVerificationEntity(
                userId, "NG", "DOJAH", "BVN", "*******8901", "hash", "ref-1",
                VerificationStatus.PENDING_REVIEW, null);
        setId(kyc, UUID.randomUUID());

        when(userRepository.findById(userId)).thenReturn(Optional.of(customer));
        when(kycRepository.findTopByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(kyc));
        when(salaryAccountService.provisionForVerifiedUser(eq(userId), any(), any()))
                .thenReturn(new SalaryAccountSummary(
                        UUID.randomUUID(), "PAYSTACK", "Wema Bank", "9011223344",
                        "PaySplit / Chidi", "NGN", "ACTIVE", null, null, null, null, null));
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.empty());
        when(walletRepository.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId))
                .thenReturn(List.of());
        when(beneficiaryRepository.findAllByUserIdAndStatusNotOrderByCreatedAtDesc(eq(userId), any()))
                .thenReturn(List.of());
        when(splitRuleRepository.findAllByUserIdAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(userId))
                .thenReturn(List.of());
        when(salaryDepositRepository.findAllByUserIdOrderByReceivedAtDesc(userId)).thenReturn(List.of());
        when(splitExecutionRepository.findAllByUserIdOrderByCreatedAtDesc(eq(userId), any()))
                .thenReturn(new PageImpl<>(List.of()));

        var detail = service.reviewUserKyc(
                adminId, userId, new AdminKycReviewRequest("APPROVE", "Verified docs"), "127.0.0.1", "UI");

        assertThat(detail.kycStatus()).isEqualTo("APPROVED");
        verify(salaryAccountService).provisionForVerifiedUser(userId, "127.0.0.1", "UI");
        verify(notificationService).createInAppNotification(
                eq(userId), eq("KYC_APPROVED"), any(), any(), eq("/dashboard"), any());
    }

    @Test
    void simulatePayInCreditsDepositTriggersSplitAndReplaysIdempotently() throws Exception {
        UUID adminId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID depositId = UUID.randomUUID();
        UUID execId = UUID.randomUUID();

        UserEntity admin = new UserEntity("admin@paysplit.ng", "h", "Marcus", "Admin", UserRole.ADMIN, true);
        setId(admin, adminId);
        UserEntity target = new UserEntity("paul@paysplit.ng", "h", "Paul", "Ade", UserRole.CUSTOMER, true);
        target.updateKycStatus(VerificationStatus.APPROVED);
        setId(target, userId);

        SalaryAccountEntity salaryAccount = new SalaryAccountEntity(
                userId, "PAYSTACK", "CUS_1", "DVA_1", "Wema Bank", "9012345678",
                "PaySplit / Paul", "NGN", SalaryAccountStatus.ACTIVE);
        setId(salaryAccount, accountId);

        SalaryDepositEntity deposit = new SalaryDepositEntity(
                userId, accountId, "ADMIN_SIMULATION", "ADM-SIM-1234", "Talent Nation",
                500_000_00L, "NGN", UUID.randomUUID(), Instant.now());
        setId(deposit, depositId);

        SplitExecutionEntity execution = new SplitExecutionEntity(
                userId, depositId, SplitExecutionTrigger.AUTOMATIC_PAYIN, "auto-split:" + depositId,
                500_000_00L, 500_000_00L, "NGN");
        execution.updateTotalsAndStatus(500_000_00L, 0L, SplitExecutionStatus.COMPLETED, null, Instant.now());
        setId(execution, execId);

        AdminTestPayInEntity savedRecord = new AdminTestPayInEntity(
                adminId, userId, accountId, depositId, execId, "admin-payin:idem-1",
                "ADM-SIM-1234", "Talent Nation", 500_000_00L, "NGN", true, "COMPLETED", "March payroll");
        setId(savedRecord, UUID.randomUUID());

        when(adminTestPayInRepository.findByIdempotencyKey("admin-payin:idem-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(savedRecord));
        when(userRepository.findById(userId)).thenReturn(Optional.of(target));
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(userRepository.findAll()).thenReturn(List.of(admin, target));
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.of(salaryAccount));
        when(salaryDepositService.recordConfirmedDeposit(
                eq(userId), eq(accountId), eq("ADMIN_SIMULATION"), any(), eq("Talent Nation"),
                eq(500_000_00L), eq("NGN"), any())).thenReturn(deposit);
        when(splitExecutionService.executeAutomaticSplitForDeposit(depositId))
                .thenReturn(Optional.of(execId));
        when(splitExecutionRepository.findById(execId)).thenReturn(Optional.of(execution));
        when(adminTestPayInRepository.save(any(AdminTestPayInEntity.class))).thenReturn(savedRecord);

        SimulateSalaryPayInRequest req = new SimulateSalaryPayInRequest(
                userId, 500_000_00L, "Talent Nation", true, "March payroll");

        AdminTestPayInDto first = service.simulateSalaryPayIn(adminId, "idem-1", req, "127.0.0.1", "UI");
        AdminTestPayInDto replay = service.simulateSalaryPayIn(adminId, "idem-1", req, "127.0.0.1", "UI");

        assertThat(first.status()).isEqualTo("COMPLETED");
        assertThat(first.splitExecutionId()).isEqualTo(execId);
        assertThat(replay.id()).isEqualTo(first.id());
        verify(salaryDepositService, times(1)).recordConfirmedDeposit(
                any(), any(), any(), any(), any(), eq(500_000_00L), any(), any());
    }

    @Test
    void systemStatusReportsBooleanReadinessWithoutLeakingSecrets() {
        when(webhookEventRepository.count()).thenReturn(4L);
        when(webhookEventRepository.countByStatus("FAILED")).thenReturn(1L);
        when(externalTransferRepository.countByStatusIn(any())).thenReturn(0L);
        when(webhookEventRepository.findAllByOrderByReceivedAtDesc(any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        AdminSystemStatusResponse status = service.getSystemStatus();

        assertThat(status.paystackConfigured()).isTrue();
        assertThat(status.dojahConfigured()).isFalse();
        assertThat(status.resendConfigured()).isTrue();
        assertThat(status.totalWebhooks()).isEqualTo(4L);
        assertThat(status.failedWebhooks()).isEqualTo(1L);
        verify(externalTransferRepository, times(2)).countByStatusIn(any());
        verify(auditLogRepository, never()).deleteAll();
    }

    private static void setId(Object target, UUID id) throws Exception {
        Field field = target.getClass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(target, id);
    }
}
