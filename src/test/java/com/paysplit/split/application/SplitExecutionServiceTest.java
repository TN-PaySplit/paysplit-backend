package com.paysplit.split.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.account.domain.PaymentProvider;
import com.paysplit.account.domain.PaymentProvider.TransferRequest;
import com.paysplit.account.domain.PaymentProvider.TransferResponse;
import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.security.RateLimitService;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.domain.BeneficiaryEntity;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.WalletCategory;
import com.paysplit.destination.domain.WalletEntity;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.application.LedgerService.PostTransactionCommand;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionType;
import com.paysplit.notification.domain.EmailProvider;
import com.paysplit.split.api.SplitDtos.RunNowPreviewResponse;
import com.paysplit.split.api.SplitDtos.SplitExecutionDetailResponse;
import com.paysplit.split.domain.SalaryDepositEntity;
import com.paysplit.split.domain.SalaryDepositRepository;
import com.paysplit.split.domain.SplitAllocationType;
import com.paysplit.split.domain.SplitDestinationType;
import com.paysplit.split.domain.SplitExecutionEntity;
import com.paysplit.split.domain.SplitExecutionItemEntity;
import com.paysplit.split.domain.SplitExecutionItemRepository;
import com.paysplit.split.domain.SplitExecutionItemStatus;
import com.paysplit.split.domain.SplitExecutionRepository;
import com.paysplit.split.domain.SplitExecutionStatus;
import com.paysplit.split.domain.SplitExecutionTrigger;
import com.paysplit.split.domain.SplitRuleEntity;
import com.paysplit.split.domain.SplitRuleRepository;
import com.paysplit.split.domain.SplitRuleStatus;
import com.paysplit.transfer.application.TransferDisbursementService;
import com.paysplit.transfer.application.TransferSettlementService;
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SplitExecutionServiceTest {

    private SalaryDepositRepository salaryDepositRepository;
    private SalaryAccountRepository salaryAccountRepository;
    private SplitRuleRepository splitRuleRepository;
    private SplitExecutionRepository splitExecutionRepository;
    private SplitExecutionItemRepository splitExecutionItemRepository;
    private WalletRepository walletRepository;
    private BeneficiaryRepository beneficiaryRepository;
    private LedgerAccountRepository ledgerAccountRepository;
    private LedgerService ledgerService;
    private ExternalTransferRepository externalTransferRepository;
    private PaymentProvider paymentProvider;
    private UserRepository userRepository;
    private AuditLogService auditLogService;
    private SplitPhaseATransactionService phaseAService;
    private TransferSettlementService settlementService;
    private TransferDisbursementService disbursementService;
    private SplitExecutionService executionService;

    private UUID userId;
    private UUID salaryAccountId;
    private UUID salaryLedgerId;
    private UUID pendingPayoutLedgerId;

    @BeforeEach
    void setUp() throws Exception {
        salaryDepositRepository = mock(SalaryDepositRepository.class);
        salaryAccountRepository = mock(SalaryAccountRepository.class);
        splitRuleRepository = mock(SplitRuleRepository.class);
        splitExecutionRepository = mock(SplitExecutionRepository.class);
        splitExecutionItemRepository = mock(SplitExecutionItemRepository.class);
        walletRepository = mock(WalletRepository.class);
        beneficiaryRepository = mock(BeneficiaryRepository.class);
        ledgerAccountRepository = mock(LedgerAccountRepository.class);
        ledgerService = mock(LedgerService.class);
        externalTransferRepository = mock(ExternalTransferRepository.class);
        paymentProvider = mock(PaymentProvider.class);
        userRepository = mock(UserRepository.class);
        auditLogService = mock(AuditLogService.class);
        EmailProvider emailProvider = mock(EmailProvider.class);

        phaseAService = new SplitPhaseATransactionService(
                salaryDepositRepository,
                salaryAccountRepository,
                splitRuleRepository,
                splitExecutionRepository,
                splitExecutionItemRepository,
                walletRepository,
                beneficiaryRepository,
                ledgerAccountRepository,
                ledgerService,
                externalTransferRepository,
                auditLogService);

        settlementService = new TransferSettlementService(
                externalTransferRepository,
                splitExecutionItemRepository,
                splitExecutionRepository,
                salaryDepositRepository,
                salaryAccountRepository,
                ledgerService,
                auditLogService);

        disbursementService = new TransferDisbursementService(
                externalTransferRepository,
                splitExecutionRepository,
                userRepository,
                paymentProvider,
                settlementService,
                emailProvider);

        executionService = new SplitExecutionService(
                phaseAService,
                disbursementService,
                splitExecutionRepository,
                splitExecutionItemRepository,
                salaryDepositRepository,
                splitRuleRepository,
                walletRepository,
                beneficiaryRepository,
                ledgerAccountRepository,
                ledgerService,
                externalTransferRepository,
                new RateLimitService());

        userId = UUID.randomUUID();
        salaryAccountId = UUID.randomUUID();
        salaryLedgerId = UUID.randomUUID();
        pendingPayoutLedgerId = UUID.randomUUID();

        SalaryAccountEntity salaryAccount = new SalaryAccountEntity(
                userId,
                "PAYSTACK",
                "CUS_1",
                "DVA_1",
                "Wema Bank",
                "9012345678",
                "PaySplit / Ada",
                "NGN",
                SalaryAccountStatus.ACTIVE);
        setId(salaryAccount, salaryAccountId);
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.of(salaryAccount));

        LedgerAccountEntity salaryLedger = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_SALARY, salaryAccountId, "NGN", false);
        setId(salaryLedger, salaryLedgerId);
        when(ledgerService.getOrCreateUserSalaryAccount(userId, salaryAccountId, "NGN"))
                .thenReturn(salaryLedger);
        when(ledgerAccountRepository.findByUserIdAndAccountTypeAndCurrencyCode(
                userId, LedgerAccountType.USER_SALARY, "NGN"))
                .thenReturn(Optional.of(salaryLedger));

        LedgerAccountEntity pendingLedger = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_PENDING_PAYOUT, null, "NGN", false);
        setId(pendingLedger, pendingPayoutLedgerId);
        when(ledgerService.getOrCreateUserPendingPayoutAccount(userId, "NGN"))
                .thenReturn(pendingLedger);

        LedgerAccountEntity clearingLedger = new LedgerAccountEntity(
                null, LedgerAccountType.PAYOUT_CLEARING, null, "NGN", true);
        setId(clearingLedger, UUID.randomUUID());
        when(ledgerService.getOrCreateSystemAccount(
                LedgerAccountType.PAYOUT_CLEARING, "NGN", true))
                .thenReturn(clearingLedger);

        when(userRepository.findById(userId)).thenReturn(Optional.of(
                new UserEntity("ada@paysplit.ng", "h", "Ada", "O", UserRole.CUSTOMER, true)));
    }

    @Test
    void manualRunNowExecutesPriorityOrderUsesOriginalDepositBaseSkipsInsufficientAndSettlesBeneficiary()
            throws Exception {
        // Base deposit = ₦1,000.01 (100_001 kobo) to also assert floor arithmetic on 33.33% (3333 bps)
        long depositAmount = 100_001L;
        UUID depositId = UUID.randomUUID();
        SalaryDepositEntity deposit = new SalaryDepositEntity(
                userId,
                salaryAccountId,
                "PAYSTACK",
                "REF_100001",
                "Talent Nation",
                depositAmount,
                "NGN",
                UUID.randomUUID(),
                Instant.now());
        setId(deposit, depositId);

        UUID wallet1Id = UUID.randomUUID();
        UUID wallet1LedgerId = UUID.randomUUID();
        WalletEntity wallet1 = new WalletEntity(
                userId, "Tax Reserve", WalletCategory.SAVINGS, "#2689D4", null, wallet1LedgerId);
        setId(wallet1, wallet1Id);

        UUID wallet2Id = UUID.randomUUID();
        UUID wallet2LedgerId = UUID.randomUUID();
        WalletEntity wallet2 = new WalletEntity(
                userId, "Big Goal", WalletCategory.INVESTMENT, "#2689D4", null, wallet2LedgerId);
        setId(wallet2, wallet2Id);

        UUID benId = UUID.randomUUID();
        BeneficiaryEntity ben = new BeneficiaryEntity(
                userId, "058", "GTBank", "0123456789", "Funke Adebayo", "FAMILY", "Allowance", null);
        setId(ben, benId);

        // Priority 1: 33.33% (3333 bps) -> floor(100001 * 3333 / 10000) = 33_330 kobo
        SplitRuleEntity rule1 = new SplitRuleEntity(
                userId,
                "Tax 33.33%",
                SplitDestinationType.WALLET,
                wallet1Id,
                SplitAllocationType.PERCENTAGE,
                null,
                3333,
                (short) 1,
                SplitRuleStatus.ACTIVE,
                "NGN");
        setId(rule1, UUID.randomUUID());

        // Priority 2: Fixed 80_000 kobo exceeds remaining (66_671); MUST SKIP without partial fill
        SplitRuleEntity rule2 = new SplitRuleEntity(
                userId,
                "Too Big Goal",
                SplitDestinationType.WALLET,
                wallet2Id,
                SplitAllocationType.FIXED,
                80_000L,
                null,
                (short) 2,
                SplitRuleStatus.ACTIVE,
                "NGN");
        setId(rule2, UUID.randomUUID());

        // Priority 3: Fixed 50_000 kobo to Beneficiary -> fits inside 66_671, leaving 16_671 remainder
        SplitRuleEntity rule3 = new SplitRuleEntity(
                userId,
                "Mom Allowance",
                SplitDestinationType.BENEFICIARY,
                benId,
                SplitAllocationType.FIXED,
                50_000L,
                null,
                (short) 3,
                SplitRuleStatus.ACTIVE,
                "NGN");
        setId(rule3, UUID.randomUUID());

        when(splitExecutionRepository.findByIdempotencyKey("manual-run:" + userId + ":idem-run-1"))
                .thenReturn(Optional.empty());
        when(salaryDepositRepository.findUnallocatedByUserIdForUpdate(userId))
                .thenReturn(List.of(deposit));
        when(salaryDepositRepository.findByIdForUpdate(depositId)).thenReturn(Optional.of(deposit));
        when(splitRuleRepository
                .findAllByUserIdAndStatusAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
                        userId, SplitRuleStatus.ACTIVE))
                .thenReturn(List.of(rule1, rule2, rule3));
        when(walletRepository.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId))
                .thenReturn(List.of(wallet1, wallet2));
        when(beneficiaryRepository.findAllByUserIdAndStatusNotOrderByCreatedAtDesc(
                eq(userId), any()))
                .thenReturn(List.of(ben));
        when(ledgerService.deriveBalanceMinor(salaryLedgerId)).thenReturn(depositAmount);
        when(ledgerService.postBalancedTransaction(any(PostTransactionCommand.class)))
                .thenAnswer(inv -> {
                    PostTransactionCommand cmd = inv.getArgument(0);
                    LedgerTransactionEntity tx = new LedgerTransactionEntity(
                            cmd.idempotencyKey(),
                            cmd.transactionType(),
                            cmd.description(),
                            "TX-" + UUID.randomUUID().toString().substring(0, 6),
                            cmd.metadata());
                    setId(tx, UUID.randomUUID());
                    return tx;
                });

        UUID execId = UUID.randomUUID();
        List<SplitExecutionEntity> savedExecs = new ArrayList<>();
        when(splitExecutionRepository.saveAndFlush(any(SplitExecutionEntity.class))).thenAnswer(inv -> {
            SplitExecutionEntity e = inv.getArgument(0);
            setId(e, execId);
            savedExecs.add(e);
            return e;
        });
        when(splitExecutionRepository.save(any(SplitExecutionEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(splitExecutionRepository.findById(execId)).thenAnswer(inv -> Optional.of(savedExecs.getFirst()));
        when(splitExecutionRepository.findByIdAndUserId(execId, userId))
                .thenAnswer(inv -> Optional.of(savedExecs.getFirst()));

        List<SplitExecutionItemEntity> savedItems = new ArrayList<>();
        when(splitExecutionItemRepository.save(any(SplitExecutionItemEntity.class))).thenAnswer(inv -> {
            SplitExecutionItemEntity item = inv.getArgument(0);
            setIdIfNull(item);
            if (savedItems.stream().noneMatch(x -> x.getId().equals(item.getId()))) {
                savedItems.add(item);
            }
            return item;
        });
        when(splitExecutionItemRepository.saveAndFlush(any(SplitExecutionItemEntity.class)))
                .thenAnswer(inv -> {
                    SplitExecutionItemEntity item = inv.getArgument(0);
                    setIdIfNull(item);
                    if (savedItems.stream().noneMatch(x -> x.getId().equals(item.getId()))) {
                        savedItems.add(item);
                    }
                    return item;
                });
        when(splitExecutionItemRepository
                .findAllByExecutionIdOrderByPrioritySnapshotAscCreatedAtAsc(execId))
                .thenAnswer(inv -> savedItems);
        when(splitExecutionItemRepository.findById(any(UUID.class))).thenAnswer(inv -> {
            UUID target = inv.getArgument(0);
            return savedItems.stream().filter(i -> target.equals(i.getId())).findFirst();
        });

        List<ExternalTransferEntity> savedTransfers = new ArrayList<>();
        when(externalTransferRepository.save(any(ExternalTransferEntity.class))).thenAnswer(inv -> {
            ExternalTransferEntity t = inv.getArgument(0);
            setIdIfNull(t);
            if (savedTransfers.stream().noneMatch(x -> x.getId().equals(t.getId()))) {
                savedTransfers.add(t);
            }
            return t;
        });
        when(externalTransferRepository.findAllByExecutionIdAndStatusOrderByCreatedAtAsc(
                execId, TransferStatus.INITIATED))
                .thenAnswer(inv -> savedTransfers.stream()
                        .filter(t -> t.getStatus() == TransferStatus.INITIATED)
                        .toList());
        when(externalTransferRepository.findAllByExecutionIdOrderByCreatedAtAsc(execId))
                .thenAnswer(inv -> savedTransfers);
        when(externalTransferRepository.findByIdempotencyKeyForUpdate(any(String.class)))
                .thenAnswer(inv -> {
                    String k = inv.getArgument(0);
                    return savedTransfers.stream()
                            .filter(t -> k.equals(t.getIdempotencyKey()))
                            .findFirst();
                });

        when(paymentProvider.initiateTransfer(any(TransferRequest.class)))
                .thenReturn(new TransferResponse("TRF_PS_123", TransferStatus.SUCCESS, "Settled"));

        SplitExecutionDetailResponse detail = executionService.executeManualRunNow(
                userId, null, "idem-run-1", "127.0.0.1", "JUnit");

        assertThat(detail.baseSalaryMinor()).isEqualTo(100_001L);
        assertThat(detail.totalAllocatedMinor()).isEqualTo(83_330L);
        assertThat(detail.remainderMinor()).isEqualTo(16_671L);
        assertThat(detail.status()).isEqualTo(SplitExecutionStatus.PARTIALLY_COMPLETED);
        assertThat(deposit.getUnallocatedAmountMinor()).isEqualTo(16_671L);

        assertThat(detail.items()).hasSize(3);
        assertThat(detail.items().get(0).allocatedAmountMinor()).isEqualTo(33_330L);
        assertThat(detail.items().get(0).status()).isEqualTo(SplitExecutionItemStatus.COMPLETED);
        assertThat(detail.items().get(1).status())
                .isEqualTo(SplitExecutionItemStatus.SKIPPED_INSUFFICIENT_FUNDS);
        assertThat(detail.items().get(1).allocatedAmountMinor()).isZero();
        assertThat(detail.items().get(2).status()).isEqualTo(SplitExecutionItemStatus.COMPLETED);
        assertThat(detail.items().get(2).allocatedAmountMinor()).isEqualTo(50_000L);
        assertThat(detail.items().get(2).destinationSubtitle()).contains("****6789");

        // Confirm ledger lock ordering was invoked and settlement tx posted
        verify(ledgerAccountRepository).findAllByIdInOrderByIdForUpdate(anyList());
        ArgumentCaptor<PostTransactionCommand> txCaptor =
                ArgumentCaptor.forClass(PostTransactionCommand.class);
        verify(ledgerService, org.mockito.Mockito.times(3))
                .postBalancedTransaction(txCaptor.capture());
        assertThat(txCaptor.getAllValues())
                .extracting(PostTransactionCommand::transactionType)
                .containsExactly(
                        LedgerTransactionType.SPLIT_ALLOCATION,
                        LedgerTransactionType.SPLIT_PAYOUT_HOLD,
                        LedgerTransactionType.SPLIT_PAYOUT_SETTLED);
    }

    @Test
    void walletToSalaryReturnedFundsAreExcludedFromPreviewAndRunNow() {
        when(ledgerService.deriveBalanceMinor(salaryLedgerId)).thenReturn(75_000_00L);
        when(salaryDepositRepository.sumUnallocatedMinorByUserId(userId)).thenReturn(0L);
        when(salaryDepositRepository
                .findAllByUserIdAndUnallocatedAmountMinorGreaterThanOrderByReceivedAtAsc(
                        userId, 0L))
                .thenReturn(List.of());
        when(salaryDepositRepository.findUnallocatedByUserIdForUpdate(userId))
                .thenReturn(List.of());

        RunNowPreviewResponse preview = executionService.previewRunNow(userId);
        assertThat(preview.canRunNow()).isFalse();
        assertThat(preview.totalSalaryBalanceMinor()).isEqualTo(75_000_00L);
        assertThat(preview.returnedWalletFundsExcludedMinor()).isEqualTo(75_000_00L);
        assertThat(preview.blockedReason()).contains("Funds moved back from wallets are not re-split");

        assertThatThrownBy(() -> executionService.executeManualRunNow(
                userId, null, "idem-returned-only", "127.0.0.1", "JUnit"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("NO_UNALLOCATED_SALARY"));
        verify(ledgerService, never()).postBalancedTransaction(any());
    }

    @Test
    void failedExternalTransferPostsCompensatingReversalAndRestoresDepositUnallocated() throws Exception {
        UUID depositId = UUID.randomUUID();
        SalaryDepositEntity deposit = new SalaryDepositEntity(
                userId,
                salaryAccountId,
                "PAYSTACK",
                "REF_REV",
                "Employer",
                100_000L,
                "NGN",
                UUID.randomUUID(),
                Instant.now());
        deposit.allocateAmount(100_000L);
        setId(deposit, depositId);

        UUID execId = UUID.randomUUID();
        SplitExecutionEntity exec = new SplitExecutionEntity(
                userId,
                depositId,
                SplitExecutionTrigger.AUTOMATIC_PAYIN,
                "auto-split:deposit:" + depositId,
                100_000L,
                100_000L,
                "NGN");
        setId(exec, execId);

        UUID itemId = UUID.randomUUID();
        SplitExecutionItemEntity item = new SplitExecutionItemEntity(
                execId,
                UUID.randomUUID(),
                "Mom Allowance",
                SplitDestinationType.BENEFICIARY,
                UUID.randomUUID(),
                "Funke",
                "GTBank • ****6789",
                SplitAllocationType.FIXED,
                100_000L,
                (short) 1,
                100_000L,
                100_000L,
                100_000L,
                "NGN",
                SplitExecutionItemStatus.PENDING_TRANSFER,
                null,
                UUID.randomUUID());
        setId(item, itemId);

        UUID transferId = UUID.randomUUID();
        ExternalTransferEntity transfer = new ExternalTransferEntity(
                userId,
                execId,
                itemId,
                item.getDestinationId(),
                "split-" + execId + "-item-" + itemId,
                "PAYSTACK",
                "058",
                "GTBank",
                "0123456789",
                "Funke",
                "Allowance",
                100_000L,
                "NGN",
                UUID.randomUUID());
        setId(transfer, transferId);

        when(externalTransferRepository.findByIdempotencyKeyForUpdate(transfer.getIdempotencyKey()))
                .thenReturn(Optional.of(transfer));
        when(splitExecutionItemRepository.findById(itemId)).thenReturn(Optional.of(item));
        when(splitExecutionRepository.findById(execId)).thenReturn(Optional.of(exec));
        when(splitExecutionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(salaryDepositRepository.findByIdForUpdate(depositId)).thenReturn(Optional.of(deposit));
        when(splitExecutionItemRepository
                .findAllByExecutionIdOrderByPrioritySnapshotAscCreatedAtAsc(execId))
                .thenReturn(List.of(item));
        when(ledgerService.postBalancedTransaction(any(PostTransactionCommand.class)))
                .thenAnswer(inv -> {
                    LedgerTransactionEntity tx = new LedgerTransactionEntity(
                            "rev-key",
                            LedgerTransactionType.SPLIT_PAYOUT_REVERSED,
                            "Reversed",
                            "TX-REV",
                            Map.of());
                    setId(tx, UUID.randomUUID());
                    return tx;
                });

        settlementService.reverseTransferFailure(
                transfer.getIdempotencyKey(),
                "TRF_FAIL_1",
                TransferStatus.FAILED,
                "Destination bank timeout");

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
        assertThat(item.getStatus()).isEqualTo(SplitExecutionItemStatus.FAILED);
        assertThat(item.getAllocatedAmountMinor()).isZero();
        assertThat(deposit.getUnallocatedAmountMinor()).isEqualTo(100_000L);
        assertThat(exec.getStatus()).isEqualTo(SplitExecutionStatus.FAILED);

        // Out-of-order late success webhook MUST NOT regress terminal FAILED state
        settlementService.settleTransferSuccess(
                transfer.getIdempotencyKey(), "TRF_FAIL_1", "Late success");
        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
    }

    private static void setId(Object entity, UUID id) throws Exception {
        Field field = entity.getClass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(entity, id);
    }

    private static void setIdIfNull(Object entity) throws Exception {
        Field field = entity.getClass().getDeclaredField("id");
        field.setAccessible(true);
        if (field.get(entity) == null) {
            field.set(entity, UUID.randomUUID());
        }
    }
}
