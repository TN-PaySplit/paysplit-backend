package com.paysplit.ledger.application;

import com.paysplit.common.web.ApiException;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.ledger.domain.LedgerDirection;
import com.paysplit.ledger.domain.LedgerEntryEntity;
import com.paysplit.ledger.domain.LedgerEntryRepository;
import com.paysplit.ledger.domain.LedgerEntryRepository.AccountBalanceProjection;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionRepository;
import com.paysplit.ledger.domain.LedgerTransactionType;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerService {

    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public LedgerService(
            LedgerAccountRepository ledgerAccountRepository,
            LedgerTransactionRepository ledgerTransactionRepository,
            LedgerEntryRepository ledgerEntryRepository) {
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional
    public LedgerAccountEntity getOrCreateSystemAccount(
            LedgerAccountType type, String currencyCode, boolean allowNegative) {
        String normalizedCurrency = normalizeCurrency(currencyCode);
        return ledgerAccountRepository
                .findByUserIdIsNullAndAccountTypeAndCurrencyCode(type, normalizedCurrency)
                .orElseGet(() -> ledgerAccountRepository.save(
                        new LedgerAccountEntity(
                                null, type, null, normalizedCurrency, allowNegative)));
    }

    @Transactional
    public LedgerAccountEntity getOrCreateUserSalaryAccount(
            UUID userId, UUID salaryAccountId, String currencyCode) {
        String normalizedCurrency = normalizeCurrency(currencyCode);
        return ledgerAccountRepository
                .findByUserIdAndAccountTypeAndCurrencyCode(
                        userId, LedgerAccountType.USER_SALARY, normalizedCurrency)
                .orElseGet(() -> ledgerAccountRepository.save(
                        new LedgerAccountEntity(
                                userId,
                                LedgerAccountType.USER_SALARY,
                                salaryAccountId,
                                normalizedCurrency,
                                false)));
    }

    @Transactional
    public LedgerAccountEntity createWalletAccount(UUID userId, String currencyCode) {
        String normalizedCurrency = normalizeCurrency(currencyCode);
        return ledgerAccountRepository.save(
                new LedgerAccountEntity(
                        userId, LedgerAccountType.USER_WALLET, null, normalizedCurrency, false));
    }

    @Transactional
    public LedgerAccountEntity getOrCreateUserPendingPayoutAccount(UUID userId, String currencyCode) {
        String normalizedCurrency = normalizeCurrency(currencyCode);
        return ledgerAccountRepository
                .findByUserIdAndAccountTypeAndCurrencyCode(
                        userId, LedgerAccountType.USER_PENDING_PAYOUT, normalizedCurrency)
                .orElseGet(() -> ledgerAccountRepository.save(
                        new LedgerAccountEntity(
                                userId,
                                LedgerAccountType.USER_PENDING_PAYOUT,
                                null,
                                normalizedCurrency,
                                false)));
    }

    @Transactional
    public void attachReferenceId(UUID ledgerAccountId, UUID referenceId) {
        LedgerAccountEntity account = ledgerAccountRepository.findById(ledgerAccountId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "LEDGER_ACCOUNT_NOT_FOUND", "Ledger account not found"));
        account.setReferenceId(referenceId);
        ledgerAccountRepository.save(account);
    }

    @Transactional(readOnly = true)
    public long deriveBalanceMinor(UUID accountId) {
        return ledgerEntryRepository.deriveBalanceMinor(accountId);
    }

    @Transactional(readOnly = true)
    public Map<UUID, Long> deriveBalancesMinor(Collection<UUID> accountIds) {
        if (accountIds == null || accountIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, Long> result = new HashMap<>();
        for (UUID accountId : accountIds) {
            result.put(accountId, 0L);
        }
        for (AccountBalanceProjection row : ledgerEntryRepository.deriveBalancesByAccountIds(accountIds)) {
            result.put(row.getAccountId(), row.getBalanceMinor());
        }
        return result;
    }

    @Transactional(readOnly = true)
    public long sumCreditsMinor(UUID accountId) {
        return ledgerEntryRepository.sumCreditsMinor(accountId);
    }

    @Transactional(readOnly = true)
    public long sumDebitsMinor(UUID accountId) {
        return ledgerEntryRepository.sumDebitsMinor(accountId);
    }

    @Transactional(readOnly = true)
    public boolean hasEntries(UUID accountId) {
        return ledgerEntryRepository.existsByAccountId(accountId);
    }

    @Transactional
    public LedgerTransactionEntity postBalancedTransaction(PostTransactionCommand command) {
        if (command == null || command.idempotencyKey() == null || command.idempotencyKey().isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "INVALID_LEDGER_TX", "Idempotency key is required");
        }
        Optional<LedgerTransactionEntity> existing = ledgerTransactionRepository
                .findByIdempotencyKey(command.idempotencyKey().trim());
        if (existing.isPresent()) {
            return existing.get();
        }

        List<LedgerEntryLine> lines = command.lines();
        if (lines == null || lines.size() < 2) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_LEDGER_TX",
                    "A ledger transaction requires at least two entries");
        }

        String currency = normalizeCurrency(command.currencyCode());
        long debitSum = 0L;
        long creditSum = 0L;
        for (LedgerEntryLine line : lines) {
            if (line.amountMinor() <= 0L) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_LEDGER_AMOUNT",
                        "Ledger entry amount must be positive");
            }
            if (line.direction() == LedgerDirection.DEBIT) {
                debitSum += line.amountMinor();
            } else {
                creditSum += line.amountMinor();
            }
        }
        if (debitSum != creditSum || debitSum == 0L) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "UNBALANCED_LEDGER_TX",
                    "Ledger transaction debits and credits must balance");
        }

        List<UUID> sortedAccountIds = lines.stream()
                .map(LedgerEntryLine::accountId)
                .distinct()
                .sorted(Comparator.comparing(UUID::toString))
                .toList();

        List<LedgerAccountEntity> lockedAccounts = ledgerAccountRepository
                .findAllByIdInOrderByIdForUpdate(sortedAccountIds);
        if (lockedAccounts.size() != sortedAccountIds.size()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "LEDGER_ACCOUNT_NOT_FOUND",
                    "One or more ledger accounts do not exist");
        }

        Map<UUID, LedgerAccountEntity> accountsById = lockedAccounts.stream()
                .collect(Collectors.toMap(LedgerAccountEntity::getId, Function.identity()));

        Map<UUID, Long> deltaByAccount = new HashMap<>();
        for (LedgerEntryLine line : lines) {
            LedgerAccountEntity account = accountsById.get(line.accountId());
            if (!currency.equals(account.getCurrencyCode())) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "CURRENCY_MISMATCH",
                        "Ledger entry currency does not match account currency");
            }
            long signedDelta = line.direction() == LedgerDirection.CREDIT
                    ? line.amountMinor()
                    : -line.amountMinor();
            deltaByAccount.merge(line.accountId(), signedDelta, Long::sum);
        }

        for (Map.Entry<UUID, Long> entry : deltaByAccount.entrySet()) {
            LedgerAccountEntity account = accountsById.get(entry.getKey());
            if (!account.isAllowNegative()) {
                long currentBalance = ledgerEntryRepository.deriveBalanceMinor(account.getId());
                if (currentBalance + entry.getValue() < 0L) {
                    throw new ApiException(
                            HttpStatus.UNPROCESSABLE_CONTENT,
                            "INSUFFICIENT_BALANCE",
                            "Insufficient balance in source account");
                }
            }
        }

        String referenceCode = generateReferenceCode();
        LedgerTransactionEntity transaction = ledgerTransactionRepository.save(
                new LedgerTransactionEntity(
                        command.idempotencyKey().trim(),
                        command.transactionType(),
                        command.description(),
                        referenceCode,
                        command.metadata()));

        List<LedgerEntryEntity> entries = lines.stream()
                .map(line -> new LedgerEntryEntity(
                        transaction.getId(),
                        line.accountId(),
                        line.direction(),
                        line.amountMinor(),
                        currency))
                .toList();
        ledgerEntryRepository.saveAll(entries);
        return transaction;
    }

    private static String normalizeCurrency(String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            return "NGN";
        }
        return currencyCode.trim().toUpperCase(Locale.ROOT);
    }

    private static String generateReferenceCode() {
        return "TX-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10)
                .toUpperCase(Locale.ROOT);
    }

    public record LedgerEntryLine(UUID accountId, LedgerDirection direction, long amountMinor) {}

    public record PostTransactionCommand(
            String idempotencyKey,
            LedgerTransactionType transactionType,
            String description,
            String currencyCode,
            Map<String, Object> metadata,
            List<LedgerEntryLine> lines) {}
}
