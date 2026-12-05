package com.paysplit.split.api;

import com.paysplit.split.domain.SplitAllocationType;
import com.paysplit.split.domain.SplitDestinationType;
import com.paysplit.split.domain.SplitExecutionItemStatus;
import com.paysplit.split.domain.SplitExecutionStatus;
import com.paysplit.split.domain.SplitExecutionTrigger;
import com.paysplit.split.domain.SplitRuleStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SplitDtos {

    private SplitDtos() {}

    public record CreateSplitRuleRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull SplitDestinationType destinationType,
            @NotNull UUID destinationId,
            @NotNull SplitAllocationType allocationType,
            @Positive Long fixedAmountMinor,
            @Min(1) @Max(10_000) Integer percentageBps,
            @NotNull @Min(1) @Max(10) Integer priority,
            SplitRuleStatus status) {}

    public record UpdateSplitRuleRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull SplitAllocationType allocationType,
            @Positive Long fixedAmountMinor,
            @Min(1) @Max(10_000) Integer percentageBps,
            @NotNull @Min(1) @Max(10) Integer priority,
            SplitRuleStatus status) {}

    public record UpdateSplitRuleStatusRequest(@NotNull SplitRuleStatus status) {}

    public record RunNowRequest(UUID salaryDepositId) {}

    public record DestinationOptionDto(
            SplitDestinationType destinationType,
            UUID destinationId,
            String name,
            String subtitle,
            String accentColor,
            boolean active,
            UUID existingRuleId,
            String existingRuleName) {}

    public record SplitRuleResponse(
            UUID id,
            String name,
            SplitDestinationType destinationType,
            UUID destinationId,
            String destinationName,
            String destinationSubtitle,
            String accentColor,
            boolean destinationActive,
            SplitAllocationType allocationType,
            Long fixedAmountMinor,
            Integer percentageBps,
            int priority,
            SplitRuleStatus status,
            String currencyCode,
            long projectedAmountMinor,
            long allocatedThisMonthMinor,
            Instant createdAt,
            Instant updatedAt) {}

    public record SplitRulesOverviewResponse(
            String currencyCode,
            long salaryBaselineMinor,
            String salaryBaselineSource,
            long totalSalaryBalanceMinor,
            long unallocatedSalaryMinor,
            long pendingPayoutMinor,
            long returnedWalletFundsExcludedMinor,
            long projectedAllocatedMinor,
            long projectedRemainderMinor,
            int projectedAllocationPercent,
            int totalActivePercentageBps,
            int totalActiveRuleCount,
            int totalRuleCount,
            List<SplitRuleResponse> rules,
            List<DestinationOptionDto> availableDestinations) {}

    public record RunNowPreviewItem(
            UUID ruleId,
            String ruleName,
            SplitDestinationType destinationType,
            UUID destinationId,
            String destinationName,
            String destinationSubtitle,
            SplitAllocationType allocationType,
            long allocationValue,
            int priority,
            long requestedAmountMinor,
            long projectedAllocatedMinor,
            String outcome,
            String reason) {}

    public record RunNowPreviewResponse(
            UUID targetSalaryDepositId,
            long baseSalaryMinor,
            long splittableAvailableMinor,
            long totalSalaryBalanceMinor,
            long returnedWalletFundsExcludedMinor,
            long projectedAllocatedMinor,
            long projectedRemainderMinor,
            String currencyCode,
            boolean canRunNow,
            String blockedReason,
            List<RunNowPreviewItem> items) {}

    public record SplitExecutionItemResponse(
            UUID id,
            UUID splitRuleId,
            String ruleName,
            SplitDestinationType destinationType,
            UUID destinationId,
            String destinationName,
            String destinationSubtitle,
            SplitAllocationType allocationType,
            long allocationValue,
            int priority,
            long requestedAmountMinor,
            long allocatedAmountMinor,
            long availableAtEvaluationMinor,
            String currencyCode,
            SplitExecutionItemStatus status,
            String skipOrFailureReason,
            String transferStatus,
            String transferProviderReference,
            Instant createdAt) {}

    public record SplitExecutionSummaryResponse(
            UUID id,
            UUID salaryDepositId,
            SplitExecutionTrigger triggerType,
            long baseSalaryMinor,
            long availableBeforeMinor,
            long totalAllocatedMinor,
            long remainderMinor,
            String currencyCode,
            SplitExecutionStatus status,
            String failureReason,
            int itemCount,
            int completedCount,
            int pendingCount,
            int skippedCount,
            int failedCount,
            Instant startedAt,
            Instant completedAt) {}

    public record SplitExecutionDetailResponse(
            UUID id,
            UUID salaryDepositId,
            SplitExecutionTrigger triggerType,
            long baseSalaryMinor,
            long availableBeforeMinor,
            long totalAllocatedMinor,
            long remainderMinor,
            String currencyCode,
            SplitExecutionStatus status,
            String failureReason,
            Instant startedAt,
            Instant completedAt,
            List<SplitExecutionItemResponse> items) {}

    public record SplitHistoryPageResponse(
            List<SplitExecutionSummaryResponse> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}
}
