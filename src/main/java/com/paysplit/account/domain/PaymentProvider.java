package com.paysplit.account.domain;

import com.paysplit.common.money.Money;
import java.util.List;

/**
 * Hexagonal port isolating payment rails (e.g., Paystack) from the core split,
 * ledger, and scheduler domain packages.
 */
public interface PaymentProvider {

    record VirtualAccountProvisionRequest(
            String userId, String email, String firstName, String lastName, String phoneNumber) {}

    record VirtualAccountDetails(
            String providerCustomerCode,
            String providerAccountId,
            String bankName,
            String accountNumber,
            String accountName,
            boolean active) {}

    record BankInfo(String code, String name, String slug) {}

    record ResolvedAccount(String accountNumber, String accountName, String bankCode) {}

    record TransferRequest(
            String idempotencyReference,
            Money amount,
            String bankCode,
            String accountNumber,
            String recipientName,
            String narration) {}

    record TransferResponse(
            String providerReference, TransferStatus status, String gatewayMessage) {}

    VirtualAccountDetails provisionVirtualAccount(VirtualAccountProvisionRequest request);

    List<BankInfo> listBanks(String countryCode);

    ResolvedAccount resolveBankAccount(String bankCode, String accountNumber);

    TransferResponse initiateTransfer(TransferRequest request);

    TransferResponse getTransferStatus(String idempotencyReference);

    boolean verifyWebhookSignature(byte[] rawPayload, String signatureHeader);
}
