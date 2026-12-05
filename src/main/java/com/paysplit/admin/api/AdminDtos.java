package com.paysplit.admin.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AdminDtos {

    private AdminDtos() {}

    public record AdminOverviewResponse(
            long totalUsers,
            long verifiedUsers,
            int verificationRatePercent,
            long pendingVerificationUsers,
            long totalSalaryPaidMinor,
            long paidUsersCount,
            long failedOrPendingTransfersCount,
            long failedWebhooksCount,
            List<AdminRecentUserDto> recentUsers,
            List<AdminRecentSalaryPaymentDto> recentSalaryPayments) {}

    public record AdminRecentUserDto(
            UUID id,
            String firstName,
            String lastName,
            String email,
            String kycStatus,
            boolean active,
            boolean hasSalaryAccount,
            Instant createdAt) {}

    public record AdminRecentSalaryPaymentDto(
            UUID depositId,
            UUID userId,
            String userName,
            String userEmail,
            String payId,
            String providerReference,
            long amountMinor,
            String currencyCode,
            String status,
            Instant receivedAt) {}

    public record AdminUserRowDto(
            UUID id,
            String firstName,
            String lastName,
            String email,
            String phoneNumber,
            String countryCode,
            String kycStatus,
            boolean active,
            boolean emailVerified,
            boolean hasSalaryAccount,
            String salaryBankName,
            String maskedSalaryAccountNumber,
            int walletCount,
            int beneficiaryCount,
            int activeRuleCount,
            long totalSalaryReceivedMinor,
            Instant createdAt) {}

    public record AdminUsersPageResponse(
            List<AdminUserRowDto> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}

    public record AdminKycDetailDto(
            UUID verificationId,
            String status,
            String regionCode,
            String providerName,
            String idType,
            String idMasked,
            boolean livenessPassed,
            String failureReason,
            Instant verifiedAt,
            Instant createdAt) {}

    public record AdminSalaryAccountDetailDto(
            UUID id,
            String providerName,
            String bankName,
            String accountNumber,
            String accountName,
            String currencyCode,
            String status,
            String employerName,
            Long expectedSalaryMinor,
            Integer expectedSalaryDay,
            long currentBalanceMinor,
            Instant provisionedAt) {}

    public record AdminWalletSummaryDto(
            UUID id,
            String name,
            String category,
            long balanceMinor,
            Long targetAmountMinor,
            Instant createdAt) {}

    public record AdminBeneficiarySummaryDto(
            UUID id,
            String accountName,
            String bankName,
            String maskedAccountNumber,
            String category,
            String status,
            Instant createdAt) {}

    public record AdminSplitRuleSummaryDto(
            UUID id,
            String name,
            String destinationType,
            String allocationType,
            Long fixedAmountMinor,
            Integer percentageBps,
            int priority,
            String status) {}

    public record AdminUserDepositDto(
            UUID id,
            String providerName,
            String providerReference,
            String senderName,
            long amountMinor,
            long unallocatedAmountMinor,
            String currencyCode,
            String status,
            Instant receivedAt) {}

    public record AdminUserExecutionDto(
            UUID id,
            String triggerType,
            long baseSalaryMinor,
            long totalAllocatedMinor,
            long remainderMinor,
            String currencyCode,
            String status,
            Instant startedAt,
            Instant completedAt) {}

    public record AdminUserDetailResponse(
            UUID id,
            String email,
            String firstName,
            String lastName,
            String phoneNumber,
            String countryCode,
            String currencyCode,
            String timezone,
            String kycStatus,
            boolean emailVerified,
            boolean active,
            Instant createdAt,
            AdminKycDetailDto latestKyc,
            AdminSalaryAccountDetailDto salaryAccount,
            List<AdminWalletSummaryDto> wallets,
            List<AdminBeneficiarySummaryDto> beneficiaries,
            List<AdminSplitRuleSummaryDto> splitRules,
            List<AdminUserDepositDto> recentDeposits,
            List<AdminUserExecutionDto> recentExecutions) {}

    public record UpdateUserStatusRequest(
            boolean active,
            @Size(max = 300, message = "Reason cannot exceed 300 characters") String reason) {}

    public record AdminKycReviewRequest(
            @NotBlank(message = "Decision is required (APPROVE or REJECT)") String decision,
            @Size(max = 500, message = "Reason cannot exceed 500 characters") String reason) {}

    public record SimulateSalaryPayInRequest(
            @NotNull(message = "Target customer userId is required") UUID userId,
            @NotNull(message = "Amount in minor units is required")
                    @Min(value = 100, message = "Minimum pay-in amount is ₦1.00")
                    @Max(value = 50_000_000_00L, message = "Maximum test pay-in is ₦500,000,000.00")
                    Long amountMinor,
            @Size(max = 200, message = "Sender name cannot exceed 200 characters") String senderName,
            Boolean triggerAutoSplit,
            @Size(max = 500, message = "Notes cannot exceed 500 characters") String notes) {}

    public record AdminTestPayInDto(
            UUID id,
            UUID adminUserId,
            String adminEmail,
            UUID targetUserId,
            String targetUserName,
            String targetUserEmail,
            UUID salaryAccountId,
            UUID salaryDepositId,
            UUID splitExecutionId,
            String idempotencyKey,
            String providerReference,
            String senderName,
            long amountMinor,
            String currencyCode,
            boolean triggerAutoSplit,
            String status,
            String notes,
            Instant createdAt) {}

    public record AdminTestPayInPageResponse(
            List<AdminTestPayInDto> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}

    public record AdminTransactionItemDto(
            UUID id,
            String referenceCode,
            UUID userId,
            String userName,
            String userEmail,
            String transactionType,
            String direction,
            String title,
            String status,
            long amountMinor,
            String currencyCode,
            String providerReference,
            Instant createdAt) {}

    public record AdminTransactionsPageResponse(
            List<AdminTransactionItemDto> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}

    public record AdminAuditLogItemDto(
            UUID id,
            UUID actorId,
            String actorEmail,
            String actorRole,
            String action,
            String entityType,
            String entityId,
            String ipAddress,
            Instant createdAt) {}

    public record AdminAuditLogPageResponse(
            List<AdminAuditLogItemDto> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}

    public record AdminWebhookSummaryDto(
            UUID id,
            String provider,
            String providerEventId,
            String eventType,
            String status,
            String errorMessage,
            Instant receivedAt,
            Instant processedAt) {}

    public record AdminSystemStatusResponse(
            boolean paystackConfigured,
            boolean dojahConfigured,
            boolean resendConfigured,
            String defaultCurrency,
            String defaultTimezone,
            long totalWebhooks,
            long failedWebhooks,
            long pendingTransfers,
            long failedTransfers,
            List<AdminWebhookSummaryDto> recentWebhooks) {}
}
