package com.paysplit.split.application;

import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.audit.AuditLogService;
import com.paysplit.common.web.ApiException;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.application.LedgerService.LedgerEntryLine;
import com.paysplit.ledger.application.LedgerService.PostTransactionCommand;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.ledger.domain.LedgerDirection;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionType;
import com.paysplit.notification.application.NotificationService;
import com.paysplit.split.domain.SalaryDepositEntity;
import com.paysplit.split.domain.SalaryDepositRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SalaryDepositService {

    private final SalaryDepositRepository salaryDepositRepository;
    private final SalaryAccountRepository salaryAccountRepository;
    private final LedgerService ledgerService;
    private final AuditLogService auditLogService;
    private NotificationService notificationService;

    public SalaryDepositService(
            SalaryDepositRepository salaryDepositRepository,
            SalaryAccountRepository salaryAccountRepository,
            LedgerService ledgerService,
            AuditLogService auditLogService) {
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
    public SalaryDepositEntity recordConfirmedDeposit(
            UUID userId,
            UUID salaryAccountId,
            String providerName,
            String providerReference,
            String senderName,
            long amountMinor,
            String currencyCode,
            Instant receivedAt) {
        if (amountMinor <= 0L) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_DEPOSIT_AMOUNT", "Deposit amount must be positive");
        }
        String cleanRef = providerReference == null ? "" : providerReference.trim();
        if (cleanRef.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "MISSING_PROVIDER_REFERENCE", "Provider reference is required");
        }

        Optional<SalaryDepositEntity> existing = salaryDepositRepository.findByProviderReference(cleanRef);
        if (existing.isPresent()) {
            return existing.get();
        }

        SalaryAccountEntity salaryAccount = salaryAccountRepository.findById(salaryAccountId)
                .filter(acc -> acc.getUserId().equals(userId) && acc.getStatus() == SalaryAccountStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "SALARY_ACCOUNT_NOT_ACTIVE",
                        "Active salary account not found for deposit"));

        String normalizedCurrency = (currencyCode == null || currencyCode.isBlank())
                ? salaryAccount.getCurrencyCode()
                : currencyCode.trim().toUpperCase(Locale.ROOT);

        LedgerAccountEntity settlementAccount = ledgerService.getOrCreateSystemAccount(
                LedgerAccountType.PROVIDER_SETTLEMENT, normalizedCurrency, true);
        LedgerAccountEntity userSalaryAccount = ledgerService.getOrCreateUserSalaryAccount(
                userId, salaryAccount.getId(), normalizedCurrency);

        String cleanSender = (senderName == null || senderName.isBlank())
                ? "Salary Transfer"
                : senderName.trim();
        String description = "Salary deposit from " + cleanSender;
        String ledgerIdemKey = "salary-deposit:"
                + providerName.toLowerCase(Locale.ROOT)
                + ":"
                + cleanRef;

        LedgerTransactionEntity ledgerTx = ledgerService.postBalancedTransaction(
                new PostTransactionCommand(
                        ledgerIdemKey,
                        LedgerTransactionType.SALARY_DEPOSIT,
                        description,
                        normalizedCurrency,
                        Map.of(
                                "providerName", providerName,
                                "providerReference", cleanRef,
                                "senderName", cleanSender,
                                "userId", userId.toString()),
                        List.of(
                                new LedgerEntryLine(
                                        settlementAccount.getId(), LedgerDirection.DEBIT, amountMinor),
                                new LedgerEntryLine(
                                        userSalaryAccount.getId(), LedgerDirection.CREDIT, amountMinor))));

        SalaryDepositEntity deposit = salaryDepositRepository.save(new SalaryDepositEntity(
                userId,
                salaryAccount.getId(),
                providerName,
                cleanRef,
                cleanSender,
                amountMinor,
                normalizedCurrency,
                ledgerTx.getId(),
                receivedAt));

        auditLogService.record(
                userId,
                "SYSTEM",
                "SALARY_DEPOSIT_CONFIRMED",
                "SALARY_DEPOSIT",
                deposit.getId().toString(),
                Map.of(
                        "providerReference", cleanRef,
                        "amountMinor", amountMinor,
                        "currency", normalizedCurrency),
                null,
                "PaystackWebhook");

        if (notificationService != null) {
            String formatted = String.format("₦%,d.%02d", amountMinor / 100L, Math.abs(amountMinor % 100L));
            notificationService.createInAppNotification(
                    userId,
                    "SALARY_RECEIVED",
                    "Salary deposit confirmed",
                    "Confirmed " + formatted + " from " + cleanSender + " in your Salary Account.",
                    "/transactions",
                    Map.of("depositId", deposit.getId().toString(), "amountMinor", amountMinor));
        }

        return deposit;
    }
}
