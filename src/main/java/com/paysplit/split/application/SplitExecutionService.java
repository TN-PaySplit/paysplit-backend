package com.paysplit.split.application;

import com.paysplit.common.security.MaskingUtils;
import com.paysplit.common.security.RateLimitService;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.domain.BeneficiaryEntity;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.BeneficiaryStatus;
import com.paysplit.destination.domain.WalletEntity;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.split.api.SplitDtos.RunNowPreviewItem;
import com.paysplit.split.api.SplitDtos.RunNowPreviewResponse;
import com.paysplit.split.api.SplitDtos.SplitExecutionDetailResponse;
import com.paysplit.split.api.SplitDtos.SplitExecutionItemResponse;
import com.paysplit.split.api.SplitDtos.SplitExecutionSummaryResponse;
import com.paysplit.split.api.SplitDtos.SplitHistoryPageResponse;
import com.paysplit.split.application.SplitPhaseATransactionService.PhaseAResult;
import com.paysplit.split.domain.SalaryDepositEntity;
import com.paysplit.split.domain.SalaryDepositRepository;
import com.paysplit.split.domain.SplitAllocationType;
import com.paysplit.split.domain.SplitDestinationType;
import com.paysplit.split.domain.SplitExecutionEntity;
import com.paysplit.split.domain.SplitExecutionItemEntity;
import com.paysplit.split.domain.SplitExecutionItemRepository;
import com.paysplit.split.domain.SplitExecutionRepository;
import com.paysplit.split.domain.SplitExecutionStatus;
import com.paysplit.split.domain.SplitExecutionTrigger;
import com.paysplit.split.domain.SplitRuleEntity;
import com.paysplit.split.domain.SplitRuleRepository;
import com.paysplit.split.domain.SplitRuleStatus;
import com.paysplit.transfer.application.TransferDisbursementService;
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SplitExecutionService {

    private final SplitPhaseATransactionService phaseATransactionService;
    private final TransferDisbursementService transferDisbursementService;
    private final SplitExecutionRepository splitExecutionRepository;
    private final SplitExecutionItemRepository splitExecutionItemRepository;
    private final SalaryDepositRepository salaryDepositRepository;
    private final SplitRuleRepository splitRuleRepository;
    private final WalletRepository walletRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerService ledgerService;
    private final ExternalTransferRepository externalTransferRepository;
    private final RateLimitService rateLimitService;

    public SplitExecutionService(
            SplitPhaseATransactionService phaseATransactionService,
            TransferDisbursementService transferDisbursementService,
            SplitExecutionRepository splitExecutionRepository,
            SplitExecutionItemRepository splitExecutionItemRepository,
            SalaryDepositRepository salaryDepositRepository,
            SplitRuleRepository splitRuleRepository,
            WalletRepository walletRepository,
            BeneficiaryRepository beneficiaryRepository,
            LedgerAccountRepository ledgerAccountRepository,
            LedgerService ledgerService,
            ExternalTransferRepository externalTransferRepository,
            RateLimitService rateLimitService) {
        this.phaseATransactionService = phaseATransactionService;
        this.transferDisbursementService = transferDisbursementService;
        this.splitExecutionRepository = splitExecutionRepository;
        this.splitExecutionItemRepository = splitExecutionItemRepository;
        this.salaryDepositRepository = salaryDepositRepository;
        this.splitRuleRepository = splitRuleRepository;
        this.walletRepository = walletRepository;
        this.beneficiaryRepository = beneficiaryRepository;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerService = ledgerService;
        this.externalTransferRepository = externalTransferRepository;
        this.rateLimitService = rateLimitService;
    }

    @Transactional(readOnly = true)
    public RunNowPreviewResponse previewRunNow(UUID userId) {
        String currency = "NGN";
        long totalSalaryBalance = ledgerAccountRepository
                .findByUserIdAndAccountTypeAndCurrencyCode(
                        userId, LedgerAccountType.USER_SALARY, currency)
                .map(LedgerAccountEntity::getId)
                .map(ledgerService::deriveBalanceMinor)
                .orElse(0L);

        long totalUnallocated = salaryDepositRepository.sumUnallocatedMinorByUserId(userId);
        long returnedExcluded = Math.max(0L, totalSalaryBalance - totalUnallocated);

        List<SalaryDepositEntity> unallocatedDeposits = salaryDepositRepository
                .findAllByUserIdAndUnallocatedAmountMinorGreaterThanOrderByReceivedAtAsc(userId, 0L);

        if (unallocatedDeposits.isEmpty() || totalSalaryBalance <= 0L) {
            return new RunNowPreviewResponse(
                    null,
                    0L,
                    0L,
                    totalSalaryBalance,
                    returnedExcluded,
                    0L,
                    0L,
                    currency,
                    false,
                    "No confirmed unallocated salary deposit is available. "
                            + "Funds moved back from wallets are not re-split.",
                    List.of());
        }

        SalaryDepositEntity targetDeposit = unallocatedDeposits.getFirst();
        long splittableAvailable = Math.min(targetDeposit.getUnallocatedAmountMinor(), totalSalaryBalance);
        currency = targetDeposit.getCurrencyCode();

        List<SplitRuleEntity> activeRules = splitRuleRepository
                .findAllByUserIdAndStatusAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
                        userId, SplitRuleStatus.ACTIVE);

        if (activeRules.isEmpty()) {
            return new RunNowPreviewResponse(
                    targetDeposit.getId(),
                    targetDeposit.getAmountMinor(),
                    splittableAvailable,
                    totalSalaryBalance,
                    returnedExcluded,
                    0L,
                    splittableAvailable,
                    currency,
                    false,
                    "No active split rules configured. Add or resume at least one rule first.",
                    List.of());
        }

        Map<UUID, WalletEntity> walletsById = walletRepository
                .findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId)
                .stream()
                .collect(Collectors.toMap(WalletEntity::getId, Function.identity()));
        Map<UUID, BeneficiaryEntity> beneficiariesById = beneficiaryRepository
                .findAllByUserIdAndStatusNotOrderByCreatedAtDesc(userId, BeneficiaryStatus.DELETED)
                .stream()
                .collect(Collectors.toMap(BeneficiaryEntity::getId, Function.identity()));

        long remaining = splittableAvailable;
        long totalProjectedAllocated = 0L;
        List<RunNowPreviewItem> previewItems = new ArrayList<>();

        for (SplitRuleEntity rule : activeRules) {
            long requested = SplitRuleService.computeRuleAmount(
                    rule, targetDeposit.getAmountMinor(), currency);
            long allocValue = rule.getAllocationType() == SplitAllocationType.FIXED
                    ? (rule.getFixedAmountMinor() != null ? rule.getFixedAmountMinor() : 0L)
                    : (rule.getPercentageBps() != null ? rule.getPercentageBps().longValue() : 0L);

            String destName;
            String destSubtitle;
            boolean active;
            if (rule.getDestinationType() == SplitDestinationType.WALLET) {
                WalletEntity wallet = walletsById.get(rule.getDestinationId());
                destName = wallet != null ? wallet.getName() : "Archived Wallet";
                destSubtitle = wallet != null ? wallet.getCategory().name() + " Wallet" : "Wallet";
                active = wallet != null;
            } else {
                BeneficiaryEntity b = beneficiariesById.get(rule.getDestinationId());
                destName = b != null ? b.getAccountName() : "Removed Beneficiary";
                destSubtitle = b != null
                        ? b.getBankName() + " • " + MaskingUtils.maskIdentifier(b.getAccountNumber())
                        : "Beneficiary";
                active = b != null && b.getStatus() == BeneficiaryStatus.ACTIVE;
            }

            if (!active) {
                previewItems.add(new RunNowPreviewItem(
                        rule.getId(),
                        rule.getName(),
                        rule.getDestinationType(),
                        rule.getDestinationId(),
                        destName,
                        destSubtitle,
                        rule.getAllocationType(),
                        allocValue,
                        rule.getPriority().intValue(),
                        requested,
                        0L,
                        "WILL_FAIL_INACTIVE_DESTINATION",
                        "Destination is paused, archived, or removed"));
                continue;
            }

            if (requested > remaining) {
                previewItems.add(new RunNowPreviewItem(
                        rule.getId(),
                        rule.getName(),
                        rule.getDestinationType(),
                        rule.getDestinationId(),
                        destName,
                        destSubtitle,
                        rule.getAllocationType(),
                        allocValue,
                        rule.getPriority().intValue(),
                        requested,
                        0L,
                        "WILL_SKIP_INSUFFICIENT_FUNDS",
                        "Remaining splittable balance is lower than this rule's full amount"));
                continue;
            }

            remaining -= requested;
            totalProjectedAllocated += requested;
            previewItems.add(new RunNowPreviewItem(
                    rule.getId(),
                    rule.getName(),
                    rule.getDestinationType(),
                    rule.getDestinationId(),
                    destName,
                    destSubtitle,
                    rule.getAllocationType(),
                    allocValue,
                    rule.getPriority().intValue(),
                    requested,
                    requested,
                    "WILL_ALLOCATE",
                    null));
        }

        return new RunNowPreviewResponse(
                targetDeposit.getId(),
                targetDeposit.getAmountMinor(),
                splittableAvailable,
                totalSalaryBalance,
                returnedExcluded,
                totalProjectedAllocated,
                remaining,
                currency,
                true,
                null,
                previewItems);
    }

    public SplitExecutionDetailResponse executeManualRunNow(
            UUID userId,
            UUID salaryDepositId,
            String idempotencyKey,
            String ipAddress,
            String userAgent) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "IDEMPOTENCY_KEY_REQUIRED",
                    "Idempotency-Key header is required when executing a manual split");
        }
        rateLimitService.checkOrThrow("split-run-now:" + userId, 10, Duration.ofMinutes(1L));

        String scopedKey = "manual-run:" + userId + ":" + idempotencyKey.trim();
        PhaseAResult phaseA = phaseATransactionService
                .executePhaseA(
                        userId,
                        salaryDepositId,
                        SplitExecutionTrigger.MANUAL_RUN_NOW,
                        scopedKey,
                        ipAddress,
                        userAgent)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "NO_UNALLOCATED_SALARY",
                        "No unallocated salary deposit funds are available to split"));

        if (phaseA.hasPendingTransfers()) {
            transferDisbursementService.dispatchInitiatedTransfers(phaseA.executionId());
        } else {
            transferDisbursementService.notifyExecutionCompleted(phaseA.executionId());
        }

        return getExecutionDetail(userId, phaseA.executionId());
    }

    public Optional<UUID> executeAutomaticSplitForDeposit(UUID depositId) {
        SalaryDepositEntity deposit = salaryDepositRepository.findById(depositId).orElse(null);
        if (deposit == null) {
            return Optional.empty();
        }
        String scopedKey = "auto-split:deposit:" + depositId;
        Optional<PhaseAResult> phaseAOpt = phaseATransactionService.executePhaseA(
                deposit.getUserId(),
                depositId,
                SplitExecutionTrigger.AUTOMATIC_PAYIN,
                scopedKey,
                null,
                "PaystackWebhook");

        if (phaseAOpt.isEmpty()) {
            return Optional.empty();
        }
        PhaseAResult phaseA = phaseAOpt.get();
        if (phaseA.hasPendingTransfers()) {
            transferDisbursementService.dispatchInitiatedTransfers(phaseA.executionId());
        } else {
            transferDisbursementService.notifyExecutionCompleted(phaseA.executionId());
        }
        return Optional.of(phaseA.executionId());
    }

    @Transactional(readOnly = true)
    public SplitHistoryPageResponse listHistory(
            UUID userId, String statusFilter, int page, int size) {
        int boundedPage = Math.max(page, 0);
        int boundedSize = Math.min(Math.max(size, 1), 50);
        PageRequest pageable = PageRequest.of(boundedPage, boundedSize);

        SplitExecutionStatus parsedStatus = parseExecutionStatus(statusFilter);
        Page<SplitExecutionEntity> pageResult = parsedStatus == null
                ? splitExecutionRepository.findAllByUserIdOrderByCreatedAtDesc(userId, pageable)
                : splitExecutionRepository.findAllByUserIdAndStatusOrderByCreatedAtDesc(
                        userId, parsedStatus, pageable);

        List<UUID> executionIds = pageResult.getContent().stream()
                .map(SplitExecutionEntity::getId)
                .toList();
        Map<UUID, List<SplitExecutionItemEntity>> itemsByExecId = new HashMap<>();
        if (!executionIds.isEmpty()) {
            for (SplitExecutionItemEntity item : splitExecutionItemRepository
                    .findAllByExecutionIdInOrderByPrioritySnapshotAscCreatedAtAsc(executionIds)) {
                itemsByExecId.computeIfAbsent(item.getExecutionId(), ignored -> new ArrayList<>())
                        .add(item);
            }
        }

        List<SplitExecutionSummaryResponse> summaries = pageResult.getContent().stream()
                .map(exec -> toSummary(exec, itemsByExecId.getOrDefault(exec.getId(), List.of())))
                .toList();

        return new SplitHistoryPageResponse(
                summaries,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages());
    }

    @Transactional(readOnly = true)
    public SplitExecutionDetailResponse getExecutionDetail(UUID userId, UUID executionId) {
        SplitExecutionEntity exec = splitExecutionRepository.findByIdAndUserId(executionId, userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "SPLIT_EXECUTION_NOT_FOUND",
                        "Split execution record not found"));

        List<SplitExecutionItemEntity> items = splitExecutionItemRepository
                .findAllByExecutionIdOrderByPrioritySnapshotAscCreatedAtAsc(executionId);

        Map<UUID, ExternalTransferEntity> transferByItemId = externalTransferRepository
                .findAllByExecutionIdOrderByCreatedAtAsc(executionId)
                .stream()
                .collect(Collectors.toMap(
                        ExternalTransferEntity::getExecutionItemId, Function.identity()));

        List<SplitExecutionItemResponse> itemResponses = items.stream()
                .map(item -> {
                    ExternalTransferEntity transfer = transferByItemId.get(item.getId());
                    return new SplitExecutionItemResponse(
                            item.getId(),
                            item.getSplitRuleId(),
                            item.getRuleNameSnapshot(),
                            item.getDestinationType(),
                            item.getDestinationId(),
                            item.getDestinationNameSnapshot(),
                            item.getDestinationSubtitleSnapshot(),
                            item.getAllocationTypeSnapshot(),
                            item.getAllocationValueSnapshot(),
                            item.getPrioritySnapshot(),
                            item.getRequestedAmountMinor(),
                            item.getAllocatedAmountMinor(),
                            item.getAvailableAtEvaluationMinor(),
                            item.getCurrencyCode(),
                            item.getStatus(),
                            item.getSkipOrFailureReason(),
                            transfer != null ? transfer.getStatus().name() : null,
                            transfer != null ? transfer.getProviderReference() : null,
                            item.getCreatedAt());
                })
                .toList();

        return new SplitExecutionDetailResponse(
                exec.getId(),
                exec.getSalaryDepositId(),
                exec.getTriggerType(),
                exec.getBaseSalaryMinor(),
                exec.getAvailableBeforeMinor(),
                exec.getTotalAllocatedMinor(),
                exec.getRemainderMinor(),
                exec.getCurrencyCode(),
                exec.getStatus(),
                exec.getFailureReason(),
                exec.getStartedAt(),
                exec.getCompletedAt(),
                itemResponses);
    }

    private static SplitExecutionSummaryResponse toSummary(
            SplitExecutionEntity exec, List<SplitExecutionItemEntity> items) {
        int completed = 0;
        int pending = 0;
        int skipped = 0;
        int failed = 0;
        for (SplitExecutionItemEntity item : items) {
            switch (item.getStatus()) {
                case COMPLETED -> completed += 1;
                case PENDING_TRANSFER, RETRYING -> pending += 1;
                case SKIPPED_INSUFFICIENT_FUNDS -> skipped += 1;
                case FAILED, REVERSED -> failed += 1;
                default -> failed += 1;
            }
        }
        return new SplitExecutionSummaryResponse(
                exec.getId(),
                exec.getSalaryDepositId(),
                exec.getTriggerType(),
                exec.getBaseSalaryMinor(),
                exec.getAvailableBeforeMinor(),
                exec.getTotalAllocatedMinor(),
                exec.getRemainderMinor(),
                exec.getCurrencyCode(),
                exec.getStatus(),
                exec.getFailureReason(),
                items.size(),
                completed,
                pending,
                skipped,
                failed,
                exec.getStartedAt(),
                exec.getCompletedAt());
    }

    private static SplitExecutionStatus parseExecutionStatus(String raw) {
        if (raw == null || raw.isBlank() || "ALL".equalsIgnoreCase(raw)) {
            return null;
        }
        try {
            return SplitExecutionStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
