package com.paysplit.split.application;

import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.audit.AuditLogService;
import com.paysplit.common.security.MaskingUtils;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.domain.BeneficiaryEntity;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.BeneficiaryStatus;
import com.paysplit.destination.domain.WalletEntity;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.application.LedgerService.LedgerEntryLine;
import com.paysplit.ledger.application.LedgerService.PostTransactionCommand;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerDirection;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionType;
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
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SplitPhaseATransactionService {

    private final SalaryDepositRepository salaryDepositRepository;
    private final SalaryAccountRepository salaryAccountRepository;
    private final SplitRuleRepository splitRuleRepository;
    private final SplitExecutionRepository splitExecutionRepository;
    private final SplitExecutionItemRepository splitExecutionItemRepository;
    private final WalletRepository walletRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerService ledgerService;
    private final ExternalTransferRepository externalTransferRepository;
    private final AuditLogService auditLogService;

    public SplitPhaseATransactionService(
            SalaryDepositRepository salaryDepositRepository,
            SalaryAccountRepository salaryAccountRepository,
            SplitRuleRepository splitRuleRepository,
            SplitExecutionRepository splitExecutionRepository,
            SplitExecutionItemRepository splitExecutionItemRepository,
            WalletRepository walletRepository,
            BeneficiaryRepository beneficiaryRepository,
            LedgerAccountRepository ledgerAccountRepository,
            LedgerService ledgerService,
            ExternalTransferRepository externalTransferRepository,
            AuditLogService auditLogService) {
        this.salaryDepositRepository = salaryDepositRepository;
        this.salaryAccountRepository = salaryAccountRepository;
        this.splitRuleRepository = splitRuleRepository;
        this.splitExecutionRepository = splitExecutionRepository;
        this.splitExecutionItemRepository = splitExecutionItemRepository;
        this.walletRepository = walletRepository;
        this.beneficiaryRepository = beneficiaryRepository;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerService = ledgerService;
        this.externalTransferRepository = externalTransferRepository;
        this.auditLogService = auditLogService;
    }

    public record PhaseAResult(UUID executionId, boolean hasPendingTransfers) {}

    @Transactional
    public Optional<PhaseAResult> executePhaseA(
            UUID userId,
            UUID salaryDepositId,
            SplitExecutionTrigger trigger,
            String scopedIdempotencyKey,
            String ipAddress,
            String userAgent) {
        Optional<SplitExecutionEntity> existing =
                splitExecutionRepository.findByIdempotencyKey(scopedIdempotencyKey);
        if (existing.isPresent()) {
            SplitExecutionEntity exec = existing.get();
            boolean pending = exec.getStatus() == SplitExecutionStatus.PENDING
                    || exec.getStatus() == SplitExecutionStatus.IN_PROGRESS;
            return Optional.of(new PhaseAResult(exec.getId(), pending));
        }

        SalaryDepositEntity deposit = lockTargetDeposit(userId, salaryDepositId, trigger);
        if (deposit == null) {
            return Optional.empty();
        }

        List<SplitRuleEntity> activeRules = splitRuleRepository
                .findAllByUserIdAndStatusAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
                        userId, SplitRuleStatus.ACTIVE);
        if (activeRules.isEmpty()) {
            if (trigger == SplitExecutionTrigger.MANUAL_RUN_NOW) {
                throw new ApiException(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "NO_ACTIVE_SPLIT_RULES",
                        "Create or resume at least one active split rule before running a split");
            }
            return Optional.empty();
        }

        SalaryAccountEntity salaryAccount = salaryAccountRepository.findByUserId(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.FORBIDDEN,
                        "SALARY_ACCOUNT_NOT_ACTIVE",
                        "An active salary collection account is required"));

        String currency = deposit.getCurrencyCode();
        LedgerAccountEntity userSalaryLedger = ledgerService.getOrCreateUserSalaryAccount(
                userId, salaryAccount.getId(), currency);
        LedgerAccountEntity userPendingPayoutLedger =
                ledgerService.getOrCreateUserPendingPayoutAccount(userId, currency);

        Map<UUID, WalletEntity> walletsById = walletRepository
                .findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId)
                .stream()
                .collect(Collectors.toMap(WalletEntity::getId, Function.identity()));

        Map<UUID, BeneficiaryEntity> beneficiariesById = beneficiaryRepository
                .findAllByUserIdAndStatusNotOrderByCreatedAtDesc(userId, BeneficiaryStatus.DELETED)
                .stream()
                .collect(Collectors.toMap(BeneficiaryEntity::getId, Function.identity()));

        Set<UUID> lockAccountIds = new LinkedHashSet<>();
        lockAccountIds.add(userSalaryLedger.getId());
        lockAccountIds.add(userPendingPayoutLedger.getId());
        for (SplitRuleEntity rule : activeRules) {
            if (rule.getDestinationType() == SplitDestinationType.WALLET) {
                WalletEntity w = walletsById.get(rule.getDestinationId());
                if (w != null) {
                    lockAccountIds.add(w.getLedgerAccountId());
                }
            }
        }
        List<UUID> sortedLockIds = lockAccountIds.stream()
                .sorted(Comparator.comparing(UUID::toString))
                .toList();
        ledgerAccountRepository.findAllByIdInOrderByIdForUpdate(sortedLockIds);

        long salaryLedgerBalance = ledgerService.deriveBalanceMinor(userSalaryLedger.getId());
        long splittableAvailable = Math.min(deposit.getUnallocatedAmountMinor(), salaryLedgerBalance);
        if (splittableAvailable <= 0L) {
            if (trigger == SplitExecutionTrigger.MANUAL_RUN_NOW) {
                throw new ApiException(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "NO_UNALLOCATED_SALARY",
                        "No unallocated salary deposit funds are available to split");
            }
            return Optional.empty();
        }

        SplitExecutionEntity execution = splitExecutionRepository.saveAndFlush(
                new SplitExecutionEntity(
                        userId,
                        deposit.getId(),
                        trigger,
                        scopedIdempotencyKey,
                        deposit.getAmountMinor(),
                        splittableAvailable,
                        currency));

        long remaining = splittableAvailable;
        long totalAllocated = 0L;
        int completedCount = 0;
        int pendingCount = 0;
        int skippedCount = 0;
        int failedCount = 0;
        List<SplitExecutionItemEntity> itemsToAudit = new ArrayList<>();

        for (SplitRuleEntity rule : activeRules) {
            long requestedMinor = SplitRuleService.computeRuleAmount(
                    rule, deposit.getAmountMinor(), currency);
            long allocationValue = rule.getAllocationType() == SplitAllocationType.FIXED
                    ? (rule.getFixedAmountMinor() != null ? rule.getFixedAmountMinor() : 0L)
                    : (rule.getPercentageBps() != null ? rule.getPercentageBps().longValue() : 0L);

            if (rule.getDestinationType() == SplitDestinationType.WALLET) {
                WalletEntity wallet = walletsById.get(rule.getDestinationId());
                if (wallet == null) {
                    failedCount += 1;
                    itemsToAudit.add(splitExecutionItemRepository.save(new SplitExecutionItemEntity(
                            execution.getId(),
                            rule.getId(),
                            rule.getName(),
                            SplitDestinationType.WALLET,
                            rule.getDestinationId(),
                            "Archived Wallet",
                            "Wallet",
                            rule.getAllocationType(),
                            allocationValue,
                            rule.getPriority(),
                            requestedMinor,
                            0L,
                            remaining,
                            currency,
                            SplitExecutionItemStatus.FAILED,
                            "Target wallet is archived or unavailable",
                            null)));
                    continue;
                }

                String subtitle = wallet.getCategory().name() + " Wallet";
                if (requestedMinor > remaining) {
                    skippedCount += 1;
                    itemsToAudit.add(splitExecutionItemRepository.save(new SplitExecutionItemEntity(
                            execution.getId(),
                            rule.getId(),
                            rule.getName(),
                            SplitDestinationType.WALLET,
                            wallet.getId(),
                            wallet.getName(),
                            subtitle,
                            rule.getAllocationType(),
                            allocationValue,
                            rule.getPriority(),
                            requestedMinor,
                            0L,
                            remaining,
                            currency,
                            SplitExecutionItemStatus.SKIPPED_INSUFFICIENT_FUNDS,
                            "Insufficient remaining salary funds for full rule allocation",
                            null)));
                    continue;
                }

                String ledgerIdemKey = "split-alloc:" + execution.getId() + ":rule:" + rule.getId();
                LedgerTransactionEntity allocTx = ledgerService.postBalancedTransaction(
                        new PostTransactionCommand(
                                ledgerIdemKey,
                                LedgerTransactionType.SPLIT_ALLOCATION,
                                "Split allocation to " + wallet.getName() + " (" + rule.getName() + ")",
                                currency,
                                Map.of(
                                        "executionId", execution.getId().toString(),
                                        "ruleId", rule.getId().toString(),
                                        "walletId", wallet.getId().toString(),
                                        "walletName", wallet.getName(),
                                        "userId", userId.toString()),
                                List.of(
                                        new LedgerEntryLine(
                                                userSalaryLedger.getId(),
                                                LedgerDirection.DEBIT,
                                                requestedMinor),
                                        new LedgerEntryLine(
                                                wallet.getLedgerAccountId(),
                                                LedgerDirection.CREDIT,
                                                requestedMinor))));

                remaining -= requestedMinor;
                totalAllocated += requestedMinor;
                completedCount += 1;

                itemsToAudit.add(splitExecutionItemRepository.save(new SplitExecutionItemEntity(
                        execution.getId(),
                        rule.getId(),
                        rule.getName(),
                        SplitDestinationType.WALLET,
                        wallet.getId(),
                        wallet.getName(),
                        subtitle,
                        rule.getAllocationType(),
                        allocationValue,
                        rule.getPriority(),
                        requestedMinor,
                        requestedMinor,
                        remaining + requestedMinor,
                        currency,
                        SplitExecutionItemStatus.COMPLETED,
                        null,
                        allocTx.getId())));
            } else {
                BeneficiaryEntity beneficiary = beneficiariesById.get(rule.getDestinationId());
                if (beneficiary == null || beneficiary.getStatus() != BeneficiaryStatus.ACTIVE) {
                    failedCount += 1;
                    String destName = beneficiary != null ? beneficiary.getAccountName() : "Removed Beneficiary";
                    String destSub = beneficiary != null
                            ? beneficiary.getBankName() + " • "
                                    + MaskingUtils.maskIdentifier(beneficiary.getAccountNumber())
                            : "Beneficiary";
                    itemsToAudit.add(splitExecutionItemRepository.save(new SplitExecutionItemEntity(
                            execution.getId(),
                            rule.getId(),
                            rule.getName(),
                            SplitDestinationType.BENEFICIARY,
                            rule.getDestinationId(),
                            destName,
                            destSub,
                            rule.getAllocationType(),
                            allocationValue,
                            rule.getPriority(),
                            requestedMinor,
                            0L,
                            remaining,
                            currency,
                            SplitExecutionItemStatus.FAILED,
                            "Beneficiary is paused or unavailable",
                            null)));
                    continue;
                }

                String subtitle = beneficiary.getBankName()
                        + " • "
                        + MaskingUtils.maskIdentifier(beneficiary.getAccountNumber());

                if (requestedMinor > remaining) {
                    skippedCount += 1;
                    itemsToAudit.add(splitExecutionItemRepository.save(new SplitExecutionItemEntity(
                            execution.getId(),
                            rule.getId(),
                            rule.getName(),
                            SplitDestinationType.BENEFICIARY,
                            beneficiary.getId(),
                            beneficiary.getAccountName(),
                            subtitle,
                            rule.getAllocationType(),
                            allocationValue,
                            rule.getPriority(),
                            requestedMinor,
                            0L,
                            remaining,
                            currency,
                            SplitExecutionItemStatus.SKIPPED_INSUFFICIENT_FUNDS,
                            "Insufficient remaining salary funds for full rule allocation",
                            null)));
                    continue;
                }

                String holdIdemKey = "split-hold:" + execution.getId() + ":rule:" + rule.getId();
                LedgerTransactionEntity holdTx = ledgerService.postBalancedTransaction(
                        new PostTransactionCommand(
                                holdIdemKey,
                                LedgerTransactionType.SPLIT_PAYOUT_HOLD,
                                "Payout reservation for " + beneficiary.getAccountName()
                                        + " (" + rule.getName() + ")",
                                currency,
                                Map.of(
                                        "executionId", execution.getId().toString(),
                                        "ruleId", rule.getId().toString(),
                                        "beneficiaryId", beneficiary.getId().toString(),
                                        "beneficiaryName", beneficiary.getAccountName(),
                                        "userId", userId.toString()),
                                List.of(
                                        new LedgerEntryLine(
                                                userSalaryLedger.getId(),
                                                LedgerDirection.DEBIT,
                                                requestedMinor),
                                        new LedgerEntryLine(
                                                userPendingPayoutLedger.getId(),
                                                LedgerDirection.CREDIT,
                                                requestedMinor))));

                remaining -= requestedMinor;
                totalAllocated += requestedMinor;
                pendingCount += 1;

                SplitExecutionItemEntity savedItem = splitExecutionItemRepository.saveAndFlush(
                        new SplitExecutionItemEntity(
                                execution.getId(),
                                rule.getId(),
                                rule.getName(),
                                SplitDestinationType.BENEFICIARY,
                                beneficiary.getId(),
                                beneficiary.getAccountName(),
                                subtitle,
                                rule.getAllocationType(),
                                allocationValue,
                                rule.getPriority(),
                                requestedMinor,
                                requestedMinor,
                                remaining + requestedMinor,
                                currency,
                                SplitExecutionItemStatus.PENDING_TRANSFER,
                                null,
                                holdTx.getId()));
                itemsToAudit.add(savedItem);

                String transferIdemKey = "split-" + execution.getId() + "-item-" + savedItem.getId();
                String narration = (beneficiary.getNarration() != null && !beneficiary.getNarration().isBlank())
                        ? beneficiary.getNarration()
                        : "PaySplit: " + rule.getName();

                externalTransferRepository.save(new ExternalTransferEntity(
                        userId,
                        execution.getId(),
                        savedItem.getId(),
                        beneficiary.getId(),
                        transferIdemKey,
                        "PAYSTACK",
                        beneficiary.getBankCode(),
                        beneficiary.getBankName(),
                        beneficiary.getAccountNumber(),
                        beneficiary.getAccountName(),
                        narration,
                        requestedMinor,
                        currency,
                        holdTx.getId()));
            }
        }

        deposit.allocateAmount(totalAllocated);
        salaryDepositRepository.save(deposit);

        SplitExecutionStatus initialStatus;
        Instant completedAt = null;
        String failureReason = null;
        if (pendingCount > 0) {
            initialStatus = SplitExecutionStatus.IN_PROGRESS;
        } else if (completedCount > 0 && skippedCount == 0 && failedCount == 0) {
            initialStatus = SplitExecutionStatus.COMPLETED;
            completedAt = Instant.now();
        } else if (completedCount > 0) {
            initialStatus = SplitExecutionStatus.PARTIALLY_COMPLETED;
            completedAt = Instant.now();
        } else {
            initialStatus = SplitExecutionStatus.FAILED;
            completedAt = Instant.now();
            failureReason = "No rules could be allocated from available salary balance";
        }

        execution.updateTotalsAndStatus(
                totalAllocated, remaining, initialStatus, failureReason, completedAt);
        splitExecutionRepository.save(execution);

        auditLogService.record(
                userId,
                trigger == SplitExecutionTrigger.MANUAL_RUN_NOW ? "CUSTOMER" : "SYSTEM",
                "SPLIT_EXECUTION_PHASE_A_COMMITTED",
                "SPLIT_EXECUTION",
                execution.getId().toString(),
                Map.of(
                        "trigger", trigger.name(),
                        "baseSalaryMinor", deposit.getAmountMinor(),
                        "totalAllocatedMinor", totalAllocated,
                        "remainderMinor", remaining,
                        "itemCount", itemsToAudit.size(),
                        "pendingTransfers", pendingCount),
                ipAddress,
                userAgent);

        return Optional.of(new PhaseAResult(execution.getId(), pendingCount > 0));
    }

    private SalaryDepositEntity lockTargetDeposit(
            UUID userId, UUID salaryDepositId, SplitExecutionTrigger trigger) {
        if (salaryDepositId != null) {
            SalaryDepositEntity deposit = salaryDepositRepository.findByIdForUpdate(salaryDepositId)
                    .filter(d -> d.getUserId().equals(userId))
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND,
                            "SALARY_DEPOSIT_NOT_FOUND",
                            "Salary deposit not found"));
            if (deposit.getUnallocatedAmountMinor() <= 0L) {
                if (trigger == SplitExecutionTrigger.MANUAL_RUN_NOW) {
                    throw new ApiException(
                            HttpStatus.UNPROCESSABLE_CONTENT,
                            "NO_UNALLOCATED_SALARY",
                            "Selected salary deposit has already been fully allocated");
                }
                return null;
            }
            return deposit;
        }

        List<SalaryDepositEntity> unallocated =
                salaryDepositRepository.findUnallocatedByUserIdForUpdate(userId);
        if (unallocated.isEmpty()) {
            if (trigger == SplitExecutionTrigger.MANUAL_RUN_NOW) {
                throw new ApiException(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "NO_UNALLOCATED_SALARY",
                        "No unallocated salary deposit funds are available to split");
            }
            return null;
        }
        return unallocated.getFirst();
    }
}
