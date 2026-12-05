package com.paysplit.transfer.application;

import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.audit.AuditLogService;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.application.LedgerService.LedgerEntryLine;
import com.paysplit.ledger.application.LedgerService.PostTransactionCommand;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.ledger.domain.LedgerDirection;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionType;
import com.paysplit.notification.application.NotificationService;
import com.paysplit.split.domain.SalaryDepositRepository;
import com.paysplit.split.domain.SplitExecutionEntity;
import com.paysplit.split.domain.SplitExecutionItemEntity;
import com.paysplit.split.domain.SplitExecutionItemRepository;
import com.paysplit.split.domain.SplitExecutionItemStatus;
import com.paysplit.split.domain.SplitExecutionRepository;
import com.paysplit.split.domain.SplitExecutionStatus;
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransferSettlementService {

    private final ExternalTransferRepository externalTransferRepository;
    private final SplitExecutionItemRepository splitExecutionItemRepository;
    private final SplitExecutionRepository splitExecutionRepository;
    private final SalaryDepositRepository salaryDepositRepository;
    private final SalaryAccountRepository salaryAccountRepository;
    private final LedgerService ledgerService;
    private final AuditLogService auditLogService;
    private NotificationService notificationService;

    public TransferSettlementService(
            ExternalTransferRepository externalTransferRepository,
            SplitExecutionItemRepository splitExecutionItemRepository,
            SplitExecutionRepository splitExecutionRepository,
            SalaryDepositRepository salaryDepositRepository,
            SalaryAccountRepository salaryAccountRepository,
            LedgerService ledgerService,
            AuditLogService auditLogService) {
        this.externalTransferRepository = externalTransferRepository;
        this.splitExecutionItemRepository = splitExecutionItemRepository;
        this.splitExecutionRepository = splitExecutionRepository;
        this.salaryDepositRepository = salaryDepositRepository;
        this.salaryAccountRepository = salaryAccountRepository;
        this.ledgerService = ledgerService;
        this.auditLogService = auditLogService;
    }

    @Autowired(required = false)
    public void setNotificationService(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Transactional
    public void recordPendingOrRetrying(
            UUID transferId, String providerReference, TransferStatus status, String message) {
        ExternalTransferEntity transfer = externalTransferRepository.findByIdForUpdate(transferId)
                .orElse(null);
        if (transfer == null || isTerminal(transfer.getStatus())) {
            return;
        }
        transfer.markAttempted(status, providerReference, message);
        externalTransferRepository.save(transfer);

        splitExecutionItemRepository.findById(transfer.getExecutionItemId()).ifPresent(item -> {
            SplitExecutionItemStatus itemStatus = status == TransferStatus.RETRYING
                    ? SplitExecutionItemStatus.RETRYING
                    : SplitExecutionItemStatus.PENDING_TRANSFER;
            item.markTransferInFlight(itemStatus, message);
            splitExecutionItemRepository.save(item);
        });
    }

    @Transactional
    public void touchChecked(UUID transferId) {
        externalTransferRepository.findByIdForUpdate(transferId).ifPresent(transfer -> {
            transfer.touchChecked();
            externalTransferRepository.save(transfer);
        });
    }

    @Transactional
    public void settleTransferSuccess(
            String idempotencyReference, String providerReference, String gatewayMessage) {
        Optional<ExternalTransferEntity> transferOpt = findAndLockByRef(
                idempotencyReference, providerReference);
        if (transferOpt.isEmpty()) {
            return;
        }
        ExternalTransferEntity transfer = transferOpt.get();
        if (isTerminal(transfer.getStatus())) {
            return;
        }

        LedgerAccountEntity pendingAccount = ledgerService.getOrCreateUserPendingPayoutAccount(
                transfer.getUserId(), transfer.getCurrencyCode());
        LedgerAccountEntity payoutClearing = ledgerService.getOrCreateSystemAccount(
                LedgerAccountType.PAYOUT_CLEARING, transfer.getCurrencyCode(), true);

        String settleKey = "split-settle:" + transfer.getId();
        LedgerTransactionEntity settleTx = ledgerService.postBalancedTransaction(
                new PostTransactionCommand(
                        settleKey,
                        LedgerTransactionType.SPLIT_PAYOUT_SETTLED,
                        "External payout settled to " + transfer.getAccountNameSnapshot(),
                        transfer.getCurrencyCode(),
                        Map.of(
                                "transferId", transfer.getId().toString(),
                                "executionId", transfer.getExecutionId().toString(),
                                "beneficiaryId", transfer.getBeneficiaryId().toString(),
                                "providerReference",
                                providerReference != null ? providerReference : transfer.getIdempotencyKey()),
                        List.of(
                                new LedgerEntryLine(
                                        pendingAccount.getId(),
                                        LedgerDirection.DEBIT,
                                        transfer.getAmountMinor()),
                                new LedgerEntryLine(
                                        payoutClearing.getId(),
                                        LedgerDirection.CREDIT,
                                        transfer.getAmountMinor()))));

        transfer.markSettled(providerReference, gatewayMessage, settleTx.getId());
        externalTransferRepository.save(transfer);

        splitExecutionItemRepository.findById(transfer.getExecutionItemId()).ifPresent(item -> {
            item.markSettled(settleTx.getId());
            splitExecutionItemRepository.save(item);
        });

        recomputeExecutionStatus(transfer.getExecutionId());

        auditLogService.record(
                transfer.getUserId(),
                "SYSTEM",
                "EXTERNAL_TRANSFER_SETTLED",
                "EXTERNAL_TRANSFER",
                transfer.getId().toString(),
                Map.of(
                        "executionId", transfer.getExecutionId().toString(),
                        "amountMinor", transfer.getAmountMinor(),
                        "providerReference",
                        transfer.getProviderReference() != null ? transfer.getProviderReference() : ""),
                null,
                "PaystackTransferSettlement");
    }

    @Transactional
    public void reverseTransferFailure(
            String idempotencyReference,
            String providerReference,
            TransferStatus terminalStatus,
            String reason) {
        Optional<ExternalTransferEntity> transferOpt = findAndLockByRef(
                idempotencyReference, providerReference);
        if (transferOpt.isEmpty()) {
            return;
        }
        ExternalTransferEntity transfer = transferOpt.get();
        if (isTerminal(transfer.getStatus())) {
            return;
        }

        SalaryAccountEntity salaryAccount = salaryAccountRepository.findByUserId(transfer.getUserId())
                .orElse(null);
        if (salaryAccount == null) {
            return;
        }

        LedgerAccountEntity pendingAccount = ledgerService.getOrCreateUserPendingPayoutAccount(
                transfer.getUserId(), transfer.getCurrencyCode());
        LedgerAccountEntity userSalaryLedger = ledgerService.getOrCreateUserSalaryAccount(
                transfer.getUserId(), salaryAccount.getId(), transfer.getCurrencyCode());

        String reversalKey = "split-reverse:" + transfer.getId();
        LedgerTransactionEntity reversalTx = ledgerService.postBalancedTransaction(
                new PostTransactionCommand(
                        reversalKey,
                        LedgerTransactionType.SPLIT_PAYOUT_REVERSED,
                        "Reversed failed payout for " + transfer.getAccountNameSnapshot(),
                        transfer.getCurrencyCode(),
                        Map.of(
                                "transferId", transfer.getId().toString(),
                                "executionId", transfer.getExecutionId().toString(),
                                "beneficiaryId", transfer.getBeneficiaryId().toString(),
                                "reason", reason != null ? reason : "Transfer failed"),
                        List.of(
                                new LedgerEntryLine(
                                        pendingAccount.getId(),
                                        LedgerDirection.DEBIT,
                                        transfer.getAmountMinor()),
                                new LedgerEntryLine(
                                        userSalaryLedger.getId(),
                                        LedgerDirection.CREDIT,
                                        transfer.getAmountMinor()))));

        TransferStatus safeTerminal = terminalStatus == TransferStatus.REVERSED
                ? TransferStatus.REVERSED
                : TransferStatus.FAILED;
        transfer.markReversed(safeTerminal, providerReference, reason, reversalTx.getId());
        externalTransferRepository.save(transfer);

        splitExecutionItemRepository.findById(transfer.getExecutionItemId()).ifPresent(item -> {
            SplitExecutionItemStatus itemTerminal = safeTerminal == TransferStatus.REVERSED
                    ? SplitExecutionItemStatus.REVERSED
                    : SplitExecutionItemStatus.FAILED;
            item.markReversedOrFailed(itemTerminal, reason, reversalTx.getId());
            splitExecutionItemRepository.save(item);
        });

        splitExecutionRepository.findById(transfer.getExecutionId()).ifPresent(execution -> {
            salaryDepositRepository.findByIdForUpdate(execution.getSalaryDepositId()).ifPresent(deposit -> {
                deposit.restoreUnallocatedAmount(transfer.getAmountMinor());
                salaryDepositRepository.save(deposit);
            });
        });

        recomputeExecutionStatus(transfer.getExecutionId());

        auditLogService.record(
                transfer.getUserId(),
                "SYSTEM",
                "EXTERNAL_TRANSFER_REVERSED",
                "EXTERNAL_TRANSFER",
                transfer.getId().toString(),
                Map.of(
                        "executionId", transfer.getExecutionId().toString(),
                        "amountMinor", transfer.getAmountMinor(),
                        "status", safeTerminal.name(),
                        "reason", reason != null ? reason : "Transfer failed"),
                null,
                "PaystackTransferReversal");

        if (notificationService != null) {
            String formatted = String.format(
                    "₦%,d.%02d",
                    transfer.getAmountMinor() / 100L,
                    Math.abs(transfer.getAmountMinor() % 100L));
            notificationService.createInAppNotification(
                    transfer.getUserId(),
                    "TRANSFER_FAILED",
                    "Beneficiary payout reversed",
                    "Transfer of "
                            + formatted
                            + " to "
                            + transfer.getAccountNameSnapshot()
                            + " was returned to your Salary Account.",
                    "/split-history?execution=" + transfer.getExecutionId(),
                    Map.of("transferId", transfer.getId().toString()));
        }
    }

    @Transactional
    public SplitExecutionEntity recomputeExecutionStatus(UUID executionId) {
        SplitExecutionEntity execution = splitExecutionRepository.findById(executionId).orElse(null);
        if (execution == null) {
            return null;
        }
        List<SplitExecutionItemEntity> items = splitExecutionItemRepository
                .findAllByExecutionIdOrderByPrioritySnapshotAscCreatedAtAsc(executionId);

        long effectiveAllocated = 0L;
        int completedCount = 0;
        int inFlightCount = 0;
        int failedOrSkippedCount = 0;

        for (SplitExecutionItemEntity item : items) {
            switch (item.getStatus()) {
                case COMPLETED -> {
                    completedCount += 1;
                    effectiveAllocated += item.getAllocatedAmountMinor();
                }
                case PENDING_TRANSFER, RETRYING -> {
                    inFlightCount += 1;
                    effectiveAllocated += item.getAllocatedAmountMinor();
                }
                case SKIPPED_INSUFFICIENT_FUNDS, FAILED, REVERSED -> failedOrSkippedCount += 1;
                default -> failedOrSkippedCount += 1;
            }
        }

        long remainder = Math.max(0L, execution.getAvailableBeforeMinor() - effectiveAllocated);
        SplitExecutionStatus nextStatus;
        String failureReason = null;
        if (inFlightCount > 0) {
            nextStatus = SplitExecutionStatus.IN_PROGRESS;
        } else if (completedCount > 0 && failedOrSkippedCount == 0) {
            nextStatus = SplitExecutionStatus.COMPLETED;
        } else if (completedCount > 0) {
            nextStatus = SplitExecutionStatus.PARTIALLY_COMPLETED;
        } else {
            nextStatus = SplitExecutionStatus.FAILED;
            failureReason = "One or more split transfers failed or were skipped";
        }

        execution.updateTotalsAndStatus(
                effectiveAllocated,
                remainder,
                nextStatus,
                failureReason,
                inFlightCount == 0 ? java.time.Instant.now() : null);
        return splitExecutionRepository.save(execution);
    }

    private Optional<ExternalTransferEntity> findAndLockByRef(
            String idempotencyReference, String providerReference) {
        if (idempotencyReference != null && !idempotencyReference.isBlank()) {
            Optional<ExternalTransferEntity> byIdem = externalTransferRepository
                    .findByIdempotencyKeyForUpdate(idempotencyReference.trim());
            if (byIdem.isPresent()) {
                return byIdem;
            }
        }
        if (providerReference != null && !providerReference.isBlank()) {
            return externalTransferRepository.findByProviderReferenceForUpdate(providerReference.trim());
        }
        return Optional.empty();
    }

    private static boolean isTerminal(TransferStatus status) {
        return status == TransferStatus.SUCCESS
                || status == TransferStatus.FAILED
                || status == TransferStatus.REVERSED;
    }
}
