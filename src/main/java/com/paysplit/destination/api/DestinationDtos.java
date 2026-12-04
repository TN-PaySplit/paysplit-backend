package com.paysplit.destination.api;

import com.paysplit.destination.domain.BeneficiaryStatus;
import com.paysplit.destination.domain.WalletCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class DestinationDtos {

    private DestinationDtos() {}

    public record CreateWalletRequest(
            @NotBlank @Size(max = 80) String name,
            @NotNull WalletCategory category,
            @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String accentColor,
            @Positive Long targetAmountMinor) {}

    public record UpdateWalletRequest(
            @NotBlank @Size(max = 80) String name,
            @NotNull WalletCategory category,
            @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String accentColor,
            @Positive Long targetAmountMinor) {}

    public record MoveToSalaryRequest(
            @NotNull @Positive Long amountMinor,
            @NotBlank @Size(max = 128) String idempotencyKey,
            @Size(max = 200) String description) {}

    public record WalletSummaryResponse(
            UUID id,
            String name,
            WalletCategory category,
            String accentColor,
            String currencyCode,
            long balanceMinor,
            Long targetAmountMinor,
            Integer progressPercent,
            Instant createdAt) {}

    public record WalletDetailResponse(
            UUID id,
            String name,
            WalletCategory category,
            String accentColor,
            String currencyCode,
            long balanceMinor,
            long totalAllocatedMinor,
            long totalMovedBackMinor,
            Long targetAmountMinor,
            Integer progressPercent,
            UUID ledgerAccountId,
            Instant createdAt) {}

    public record WalletActivityItem(
            UUID entryId,
            UUID walletId,
            String walletName,
            String walletCategory,
            String referenceCode,
            String transactionType,
            String direction,
            long amountMinor,
            String currencyCode,
            String description,
            String status,
            Instant createdAt) {}

    public record WalletActivityPageResponse(
            List<WalletActivityItem> items,
            int page,
            int size,
            long totalElements,
            int totalPages) {}

    public record MoveToSalaryResponse(
            UUID transactionId,
            String referenceCode,
            UUID walletId,
            long amountMinor,
            long walletBalanceMinor,
            long salaryBalanceMinor,
            Instant createdAt) {}

    public record BankDto(String code, String name, String slug) {}

    public record ResolveBankAccountRequest(
            @NotBlank String bankCode,
            @NotBlank @Pattern(regexp = "^\\d{10}$", message = "Account number must be 10 digits")
                    String accountNumber) {}

    public record ResolveBankAccountResponse(
            String bankCode,
            String bankName,
            String accountNumber,
            String accountName) {}

    public record CreateBeneficiaryRequest(
            @NotBlank String bankCode,
            @NotBlank @Pattern(regexp = "^\\d{10}$", message = "Account number must be 10 digits")
                    String accountNumber,
            @NotBlank @Size(max = 32) String category,
            @Size(max = 120) String narration) {}

    public record UpdateBeneficiaryRequest(
            @Size(max = 32) String category,
            @Size(max = 120) String narration,
            BeneficiaryStatus status) {}

    public record BeneficiaryResponse(
            UUID id,
            String bankCode,
            String bankName,
            String maskedAccountNumber,
            String accountNumber,
            String accountName,
            String category,
            String narration,
            BeneficiaryStatus status,
            Instant createdAt) {}
}
