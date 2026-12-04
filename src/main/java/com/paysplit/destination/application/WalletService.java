package com.paysplit.destination.application;

import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.api.DestinationDtos.CreateWalletRequest;
import com.paysplit.destination.api.DestinationDtos.MoveToSalaryRequest;
import com.paysplit.destination.api.DestinationDtos.MoveToSalaryResponse;
import com.paysplit.destination.api.DestinationDtos.UpdateWalletRequest;
import com.paysplit.destination.api.DestinationDtos.WalletActivityItem;
import com.paysplit.destination.api.DestinationDtos.WalletActivityPageResponse;
import com.paysplit.destination.api.DestinationDtos.WalletDetailResponse;
import com.paysplit.destination.api.DestinationDtos.WalletSummaryResponse;
import com.paysplit.destination.domain.WalletEntity;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.application.LedgerService.LedgerEntryLine;
import com.paysplit.ledger.application.LedgerService.PostTransactionCommand;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerDirection;
import com.paysplit.ledger.domain.LedgerEntryRepository;
import com.paysplit.ledger.domain.LedgerEntryRepository.LedgerActivityProjection;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionType;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletService {

    private static final String DEFAULT_ACCENT_COLOR = "#2689D4";

    private final WalletRepository walletRepository;
    private final UserRepository userRepository;
    private final SalaryAccountRepository salaryAccountRepository;
    private final LedgerService ledgerService;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final AuditLogService auditLogService;

    public WalletService(
            WalletRepository walletRepository,
            UserRepository userRepository,
            SalaryAccountRepository salaryAccountRepository,
            LedgerService ledgerService,
            LedgerEntryRepository ledgerEntryRepository,
            AuditLogService auditLogService) {
        this.walletRepository = walletRepository;
        this.userRepository = userRepository;
        this.salaryAccountRepository = salaryAccountRepository;
        this.ledgerService = ledgerService;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<WalletSummaryResponse> listWallets(UUID userId) {
        String currencyCode = resolveUserCurrency(userId);
        List<WalletEntity> wallets = walletRepository
                .findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId);
        if (wallets.isEmpty()) {
            return List.of();
        }
        List<UUID> accountIds = wallets.stream()
                .map(WalletEntity::getLedgerAccountId)
                .toList();
        Map<UUID, Long> balances = ledgerService.deriveBalancesMinor(accountIds);

        return wallets.stream()
                .map(wallet -> toSummary(
                        wallet,
                        currencyCode,
                        balances.getOrDefault(wallet.getLedgerAccountId(), 0L)))
                .toList();
    }

    @Transactional
    public WalletSummaryResponse createWallet(
            UUID userId, CreateWalletRequest request, String ipAddress, String userAgent) {
        String cleanName = request.name().trim();
        if (walletRepository.existsByUserIdAndNameIgnoreCaseAndArchivedFalse(userId, cleanName)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "WALLET_NAME_EXISTS",
                    "An active wallet with this name already exists");
        }

        String currencyCode = resolveUserCurrency(userId);
        LedgerAccountEntity ledgerAccount = ledgerService.createWalletAccount(userId, currencyCode);
        String accentColor = normalizeAccentColor(request.accentColor());

        WalletEntity wallet = walletRepository.save(
                new WalletEntity(
                        userId,
                        cleanName,
                        request.category(),
                        accentColor,
                        request.targetAmountMinor(),
                        ledgerAccount.getId()));
        ledgerService.attachReferenceId(ledgerAccount.getId(), wallet.getId());

        auditLogService.record(
                userId,
                "CUSTOMER",
                "WALLET_CREATED",
                "WALLET",
                wallet.getId().toString(),
                Map.of(
                        "name", wallet.getName(),
                        "category", wallet.getCategory().name(),
                        "hasTarget", wallet.getTargetAmountMinor() != null),
                ipAddress,
                userAgent);

        return toSummary(wallet, currencyCode, 0L);
    }

    @Transactional(readOnly = true)
    public WalletDetailResponse getWalletDetail(UUID userId, UUID walletId) {
        WalletEntity wallet = findOwnedWallet(userId, walletId);
        String currencyCode = resolveUserCurrency(userId);
        return toDetail(wallet, currencyCode);
    }

    @Transactional
    public WalletDetailResponse updateWallet(
            UUID userId,
            UUID walletId,
            UpdateWalletRequest request,
            String ipAddress,
            String userAgent) {
        WalletEntity wallet = findOwnedWallet(userId, walletId);
        String cleanName = request.name().trim();
        if (walletRepository.existsByUserIdAndNameIgnoreCaseAndArchivedFalseAndIdNot(
                userId, cleanName, walletId)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "WALLET_NAME_EXISTS",
                    "Another active wallet already uses this name");
        }

        wallet.updateDetails(
                cleanName,
                request.category(),
                normalizeAccentColor(request.accentColor()),
                request.targetAmountMinor());
        walletRepository.save(wallet);

        auditLogService.record(
                userId,
                "CUSTOMER",
                "WALLET_UPDATED",
                "WALLET",
                wallet.getId().toString(),
                Map.of(
                        "name", wallet.getName(),
                        "category", wallet.getCategory().name()),
                ipAddress,
                userAgent);

        return toDetail(wallet, resolveUserCurrency(userId));
    }

    @Transactional
    public void deleteWallet(UUID userId, UUID walletId, String ipAddress, String userAgent) {
        WalletEntity wallet = findOwnedWallet(userId, walletId);
        long balanceMinor = ledgerService.deriveBalanceMinor(wallet.getLedgerAccountId());
        if (balanceMinor > 0L) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "WALLET_NON_ZERO_BALANCE",
                    "Move wallet funds back to your salary account before deleting this wallet");
        }

        wallet.archive();
        walletRepository.save(wallet);

        auditLogService.record(
                userId,
                "CUSTOMER",
                "WALLET_ARCHIVED",
                "WALLET",
                wallet.getId().toString(),
                Map.of("name", wallet.getName()),
                ipAddress,
                userAgent);
    }

    @Transactional
    public MoveToSalaryResponse moveToSalary(
            UUID userId,
            UUID walletId,
            MoveToSalaryRequest request,
            String ipAddress,
            String userAgent) {
        WalletEntity wallet = findOwnedWallet(userId, walletId);
        SalaryAccountEntity salaryAccount = salaryAccountRepository.findByUserId(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "SALARY_ACCOUNT_NOT_FOUND",
                        "Salary account not provisioned"));

        LedgerAccountEntity userSalaryLedger = ledgerService.getOrCreateUserSalaryAccount(
                userId, salaryAccount.getId(), salaryAccount.getCurrencyCode());

        String description = (request.description() == null || request.description().isBlank())
                ? "Moved from " + wallet.getName() + " to Salary Account"
                : request.description().trim();

        String scopedKey = "move-to-salary:" + userId + ":" + walletId + ":"
                + request.idempotencyKey().trim();

        LedgerTransactionEntity transaction = ledgerService.postBalancedTransaction(
                new PostTransactionCommand(
                        scopedKey,
                        LedgerTransactionType.WALLET_MOVE_TO_SALARY,
                        description,
                        salaryAccount.getCurrencyCode(),
                        Map.of(
                                "walletId", wallet.getId().toString(),
                                "walletName", wallet.getName(),
                                "userId", userId.toString()),
                        List.of(
                                new LedgerEntryLine(
                                        wallet.getLedgerAccountId(),
                                        LedgerDirection.DEBIT,
                                        request.amountMinor()),
                                new LedgerEntryLine(
                                        userSalaryLedger.getId(),
                                        LedgerDirection.CREDIT,
                                        request.amountMinor()))));

        long walletBalanceMinor = ledgerService.deriveBalanceMinor(wallet.getLedgerAccountId());
        long salaryBalanceMinor = ledgerService.deriveBalanceMinor(userSalaryLedger.getId());

        auditLogService.record(
                userId,
                "CUSTOMER",
                "WALLET_MOVED_TO_SALARY",
                "WALLET",
                wallet.getId().toString(),
                Map.of(
                        "amountMinor", request.amountMinor(),
                        "referenceCode", transaction.getReferenceCode()),
                ipAddress,
                userAgent);

        return new MoveToSalaryResponse(
                transaction.getId(),
                transaction.getReferenceCode(),
                wallet.getId(),
                request.amountMinor(),
                walletBalanceMinor,
                salaryBalanceMinor,
                transaction.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public WalletActivityPageResponse getActivity(
            UUID userId,
            UUID walletId,
            String directionFilter,
            String search,
            int page,
            int size) {
        List<WalletEntity> scopedWallets;
        if (walletId != null) {
            scopedWallets = List.of(findOwnedWallet(userId, walletId));
        } else {
            scopedWallets = walletRepository.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId);
        }

        int boundedPage = Math.max(page, 0);
        int boundedSize = Math.min(Math.max(size, 1), 50);

        if (scopedWallets.isEmpty()) {
            return new WalletActivityPageResponse(List.of(), boundedPage, boundedSize, 0L, 0);
        }

        Map<UUID, WalletEntity> walletByLedgerId = scopedWallets.stream()
                .collect(Collectors.toMap(WalletEntity::getLedgerAccountId, Function.identity()));
        List<UUID> accountIds = scopedWallets.stream()
                .map(WalletEntity::getLedgerAccountId)
                .toList();

        String normalizedSearch = (search == null) ? "" : search.trim().toLowerCase(Locale.ROOT);
        LedgerDirection parsedDirection = parseDirection(directionFilter);
        PageRequest pageable = PageRequest.of(boundedPage, boundedSize);

        Page<LedgerActivityProjection> pageResult = (parsedDirection == null)
                ? ledgerEntryRepository.findActivity(accountIds, normalizedSearch, pageable)
                : ledgerEntryRepository.findActivityByDirection(
                        accountIds, parsedDirection, normalizedSearch, pageable);

        List<WalletActivityItem> items = pageResult.getContent().stream()
                .map(row -> {
                    WalletEntity wallet = walletByLedgerId.get(row.getAccountId());
                    String walletName = wallet != null ? wallet.getName() : "Wallet";
                    String walletCategory = wallet != null ? wallet.getCategory().name() : "OTHER";
                    UUID resolvedWalletId = wallet != null ? wallet.getId() : null;
                    return new WalletActivityItem(
                            row.getEntryId(),
                            resolvedWalletId,
                            walletName,
                            walletCategory,
                            row.getReferenceCode(),
                            row.getTransactionType().name(),
                            row.getDirection().name(),
                            row.getAmountMinor(),
                            row.getCurrencyCode(),
                            row.getDescription(),
                            "Completed",
                            row.getCreatedAt());
                })
                .toList();

        return new WalletActivityPageResponse(
                items,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages());
    }

    private WalletEntity findOwnedWallet(UUID userId, UUID walletId) {
        return walletRepository.findByIdAndUserIdAndArchivedFalse(walletId, userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "WALLET_NOT_FOUND", "Wallet not found"));
    }

    private String resolveUserCurrency(UUID userId) {
        return userRepository.findById(userId)
                .map(UserEntity::getCurrencyCode)
                .orElse("NGN");
    }

    private static String normalizeAccentColor(String accentColor) {
        if (accentColor == null || accentColor.isBlank()) {
            return DEFAULT_ACCENT_COLOR;
        }
        return accentColor.trim().toUpperCase(Locale.ROOT);
    }

    private static Integer computeProgressPercent(long balanceMinor, Long targetAmountMinor) {
        if (targetAmountMinor == null || targetAmountMinor <= 0L) {
            return null;
        }
        long pct = Math.round((balanceMinor * 100.0) / targetAmountMinor);
        return (int) Math.max(0L, Math.min(100L, pct));
    }

    private static LedgerDirection parseDirection(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "IN", "CREDIT" -> LedgerDirection.CREDIT;
            case "OUT", "DEBIT" -> LedgerDirection.DEBIT;
            default -> null;
        };
    }

    private WalletSummaryResponse toSummary(
            WalletEntity wallet, String currencyCode, long balanceMinor) {
        return new WalletSummaryResponse(
                wallet.getId(),
                wallet.getName(),
                wallet.getCategory(),
                wallet.getAccentColor(),
                currencyCode,
                balanceMinor,
                wallet.getTargetAmountMinor(),
                computeProgressPercent(balanceMinor, wallet.getTargetAmountMinor()),
                wallet.getCreatedAt());
    }

    private WalletDetailResponse toDetail(WalletEntity wallet, String currencyCode) {
        long balanceMinor = ledgerService.deriveBalanceMinor(wallet.getLedgerAccountId());
        long totalAllocatedMinor = ledgerService.sumCreditsMinor(wallet.getLedgerAccountId());
        long totalMovedBackMinor = ledgerService.sumDebitsMinor(wallet.getLedgerAccountId());
        return new WalletDetailResponse(
                wallet.getId(),
                wallet.getName(),
                wallet.getCategory(),
                wallet.getAccentColor(),
                currencyCode,
                balanceMinor,
                totalAllocatedMinor,
                totalMovedBackMinor,
                wallet.getTargetAmountMinor(),
                computeProgressPercent(balanceMinor, wallet.getTargetAmountMinor()),
                wallet.getLedgerAccountId(),
                wallet.getCreatedAt());
    }
}
