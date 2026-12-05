package com.paysplit.transaction.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TransactionDtos {

    private TransactionDtos() {}

    public record TransactionItemDto(
            UUID id,
            String referenceCode,
            String transactionType,
            String scope,
            String direction,
            String category,
            String title,
            String destinationName,
            String destinationSubtitle,
            String status,
            long amountMinor,
            long signedAmountMinor,
            long feeMinor,
            String currencyCode,
            String providerReference,
            Instant settledAt,
            Instant createdAt) {}

    public record TransactionPageResponse(
            List<TransactionItemDto> items,
            int page,
            int size,
            long totalElements,
            int totalPages,
            long totalInflowMinor,
            long totalOutflowMinor,
            long netMinor) {}

    public record ReceiptLedgerLineDto(
            String accountLabel,
            String accountType,
            String direction,
            long amountMinor,
            String currencyCode) {}

    public record TransactionReceiptResponse(
            UUID id,
            String referenceCode,
            String transactionType,
            String scope,
            String direction,
            String category,
            String title,
            String destinationName,
            String destinationSubtitle,
            String status,
            long amountMinor,
            long signedAmountMinor,
            long feeMinor,
            String currencyCode,
            String description,
            String providerReference,
            Instant settledAt,
            Instant createdAt,
            List<ReceiptLedgerLineDto> ledgerEntries) {}
}
