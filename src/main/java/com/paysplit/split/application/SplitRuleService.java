package com.paysplit.split.application;

import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.common.money.Money;
import com.paysplit.common.security.MaskingUtils;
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
import com.paysplit.split.api.SplitDtos.CreateSplitRuleRequest;
import com.paysplit.split.api.SplitDtos.DestinationOptionDto;
import com.paysplit.split.api.SplitDtos.SplitRuleResponse;
import com.paysplit.split.api.SplitDtos.SplitRulesOverviewResponse;
import com.paysplit.split.api.SplitDtos.UpdateSplitRuleRequest;
import com.paysplit.split.api.SplitDtos.UpdateSplitRuleStatusRequest;
import com.paysplit.split.domain.SalaryDepositEntity;
import com.paysplit.split.domain.SalaryDepositRepository;
import com.paysplit.split.domain.SplitAllocationType;
import com.paysplit.split.domain.SplitDestinationType;
import com.paysplit.split.domain.SplitExecutionItemRepository;
import com.paysplit.split.domain.SplitExecutionItemRepository.RuleMonthlyAllocationProjection;
import com.paysplit.split.domain.SplitRuleEntity;
import com.paysplit.split.domain.SplitRuleRepository;
import com.paysplit.split.domain.SplitRuleStatus;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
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
public class SplitRuleService {

    private static final int MAX_PERCENTAGE_BPS = 10_000;
    private static final String DEFAULT_BENEFICIARY_ACCENT = "#1F6493";

    private final SplitRuleRepository splitRuleRepository;
    private final WalletRepository walletRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final SalaryAccountRepository salaryAccountRepository;
    private final SalaryDepositRepository salaryDepositRepository;
    private final SplitExecutionItemRepository splitExecutionItemRepository;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerService ledgerService;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;

    public SplitRuleService(
            SplitRuleRepository splitRuleRepository,
            WalletRepository walletRepository,
            BeneficiaryRepository beneficiaryRepository,
            SalaryAccountRepository salaryAccountRepository,
            SalaryDepositRepository salaryDepositRepository,
            SplitExecutionItemRepository splitExecutionItemRepository,
            LedgerAccountRepository ledgerAccountRepository,
            LedgerService ledgerService,
            UserRepository userRepository,
            AuditLogService auditLogService) {
        this.splitRuleRepository = splitRuleRepository;
        this.walletRepository = walletRepository;
        this.beneficiaryRepository = beneficiaryRepository;
        this.salaryAccountRepository = salaryAccountRepository;
        this.salaryDepositRepository = salaryDepositRepository;
        this.splitExecutionItemRepository = splitExecutionItemRepository;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerService = ledgerService;
        this.userRepository = userRepository;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public SplitRulesOverviewResponse getRulesOverview(
            UUID userId, String statusFilter, String search) {
        String currencyCode = resolveUserCurrency(userId);
        Optional<SalaryAccountEntity> salaryAccountOpt = salaryAccountRepository.findByUserId(userId);
        Optional<SalaryDepositEntity> latestDepositOpt =
                salaryDepositRepository.findTopByUserIdOrderByReceivedAtDesc(userId);

        long salaryBaselineMinor = 0L;
        String baselineSource = "NONE";
        if (salaryAccountOpt.isPresent()
                && salaryAccountOpt.get().getExpectedSalaryMinor() != null
                && salaryAccountOpt.get().getExpectedSalaryMinor() > 0L) {
            salaryBaselineMinor = salaryAccountOpt.get().getExpectedSalaryMinor();
            baselineSource = "EXPECTED_SALARY";
        } else if (latestDepositOpt.isPresent()) {
            salaryBaselineMinor = latestDepositOpt.get().getAmountMinor();
            baselineSource = "LAST_DEPOSIT";
        }

        long totalSalaryBalanceMinor = ledgerAccountRepository
                .findByUserIdAndAccountTypeAndCurrencyCode(
                        userId, LedgerAccountType.USER_SALARY, currencyCode)
                .map(LedgerAccountEntity::getId)
                .map(ledgerService::deriveBalanceMinor)
                .orElse(0L);

        long pendingPayoutMinor = ledgerAccountRepository
                .findByUserIdAndAccountTypeAndCurrencyCode(
                        userId, LedgerAccountType.USER_PENDING_PAYOUT, currencyCode)
                .map(LedgerAccountEntity::getId)
                .map(ledgerService::deriveBalanceMinor)
                .orElse(0L);

        long unallocatedSalaryMinor = salaryDepositRepository.sumUnallocatedMinorByUserId(userId);
        long returnedWalletFundsExcludedMinor =
                Math.max(0L, totalSalaryBalanceMinor - unallocatedSalaryMinor);

        List<SplitRuleEntity> allRules = splitRuleRepository
                .findAllByUserIdAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(userId);

        Map<UUID, WalletEntity> walletsById = walletRepository
                .findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId)
                .stream()
                .collect(Collectors.toMap(WalletEntity::getId, Function.identity()));

        Map<UUID, BeneficiaryEntity> beneficiariesById = beneficiaryRepository
                .findAllByUserIdAndStatusNotOrderByCreatedAtDesc(userId, BeneficiaryStatus.DELETED)
                .stream()
                .collect(Collectors.toMap(BeneficiaryEntity::getId, Function.identity()));

        Map<UUID, Long> monthlyByRuleId = loadMonthlyAllocatedMap(allRules);

        int totalActivePercentageBps = 0;
        int totalActiveRuleCount = 0;
        long simulatedRemaining = salaryBaselineMinor;
        long projectedAllocatedMinor = 0L;
        Map<UUID, Long> projectedByRuleId = new HashMap<>();

        for (SplitRuleEntity rule : allRules) {
            long requested = computeRuleAmount(rule, salaryBaselineMinor, currencyCode);
            if (rule.getStatus() == SplitRuleStatus.ACTIVE) {
                totalActiveRuleCount += 1;
                if (rule.getAllocationType() == SplitAllocationType.PERCENTAGE
                        && rule.getPercentageBps() != null) {
                    totalActivePercentageBps += rule.getPercentageBps();
                }
                if (salaryBaselineMinor > 0L && requested <= simulatedRemaining) {
                    simulatedRemaining -= requested;
                    projectedAllocatedMinor += requested;
                    projectedByRuleId.put(rule.getId(), requested);
                } else if (salaryBaselineMinor > 0L) {
                    projectedByRuleId.put(rule.getId(), 0L);
                } else {
                    projectedByRuleId.put(rule.getId(), requested);
                }
            } else {
                projectedByRuleId.put(rule.getId(), requested);
            }
        }

        long projectedRemainderMinor = Math.max(0L, salaryBaselineMinor - projectedAllocatedMinor);
        int projectedAllocationPercent = salaryBaselineMinor > 0L
                ? (int) Math.min(100L, Math.round((projectedAllocatedMinor * 100.0) / salaryBaselineMinor))
                : 0;

        SplitRuleStatus parsedFilter = parseStatusFilter(statusFilter);
        String cleanSearch = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);

        List<SplitRuleResponse> filteredResponses = new ArrayList<>();
        for (SplitRuleEntity rule : allRules) {
            if (parsedFilter != null && rule.getStatus() != parsedFilter) {
                continue;
            }
            DestinationView destView = resolveDestinationView(rule, walletsById, beneficiariesById);
            if (!cleanSearch.isEmpty()) {
                String haystack = (rule.getName() + " " + destView.name() + " " + destView.subtitle())
                        .toLowerCase(Locale.ROOT);
                if (!haystack.contains(cleanSearch)) {
                    continue;
                }
            }
            filteredResponses.add(toResponse(
                    rule,
                    destView,
                    projectedByRuleId.getOrDefault(rule.getId(), 0L),
                    monthlyByRuleId.getOrDefault(rule.getId(), 0L)));
        }

        List<DestinationOptionDto> destinationOptions =
                buildDestinationOptions(allRules, walletsById, beneficiariesById);

        return new SplitRulesOverviewResponse(
                currencyCode,
                salaryBaselineMinor,
                baselineSource,
                totalSalaryBalanceMinor,
                unallocatedSalaryMinor,
                pendingPayoutMinor,
                returnedWalletFundsExcludedMinor,
                projectedAllocatedMinor,
                projectedRemainderMinor,
                projectedAllocationPercent,
                totalActivePercentageBps,
                totalActiveRuleCount,
                allRules.size(),
                filteredResponses,
                destinationOptions);
    }

    @Transactional
    public SplitRuleResponse createRule(
            UUID userId, CreateSplitRuleRequest request, String ipAddress, String userAgent) {
        validateAllocationFields(
                request.allocationType(), request.fixedAmountMinor(), request.percentageBps());

        Optional<SplitRuleEntity> existingForDest = splitRuleRepository
                .findByUserIdAndDestinationTypeAndDestinationIdAndDeletedAtIsNull(
                        userId, request.destinationType(), request.destinationId());
        if (existingForDest.isPresent()) {
            SplitRuleEntity existing = existingForDest.get();
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "RULE_ALREADY_EXISTS_FOR_DESTINATION",
                    "This destination already has a split rule. Reconfigure the existing rule instead.",
                    Map.of(
                            "existingRuleId", existing.getId().toString(),
                            "existingRuleName", existing.getName()));
        }

        DestinationView destView = requireOwnedActiveDestination(
                userId, request.destinationType(), request.destinationId());

        SplitRuleStatus status =
                request.status() == null ? SplitRuleStatus.ACTIVE : request.status();

        if (status == SplitRuleStatus.ACTIVE
                && request.allocationType() == SplitAllocationType.PERCENTAGE) {
            validateTotalActivePercentage(userId, request.percentageBps(), null);
        }

        String currencyCode = resolveUserCurrency(userId);
        SplitRuleEntity rule = splitRuleRepository.save(new SplitRuleEntity(
                userId,
                request.name().trim(),
                request.destinationType(),
                request.destinationId(),
                request.allocationType(),
                request.allocationType() == SplitAllocationType.FIXED
                        ? request.fixedAmountMinor()
                        : null,
                request.allocationType() == SplitAllocationType.PERCENTAGE
                        ? request.percentageBps()
                        : null,
                request.priority().shortValue(),
                status,
                currencyCode));

        auditLogService.record(
                userId,
                "CUSTOMER",
                "SPLIT_RULE_CREATED",
                "SPLIT_RULE",
                rule.getId().toString(),
                Map.of(
                        "destinationType", rule.getDestinationType().name(),
                        "destinationId", rule.getDestinationId().toString(),
                        "allocationType", rule.getAllocationType().name(),
                        "priority", rule.getPriority(),
                        "status", rule.getStatus().name()),
                ipAddress,
                userAgent);

        return toResponse(rule, destView, 0L, 0L);
    }

    @Transactional
    public SplitRuleResponse updateRule(
            UUID userId,
            UUID ruleId,
            UpdateSplitRuleRequest request,
            String ipAddress,
            String userAgent) {
        SplitRuleEntity rule = findOwnedRule(userId, ruleId);
        validateAllocationFields(
                request.allocationType(), request.fixedAmountMinor(), request.percentageBps());

        SplitRuleStatus nextStatus = request.status() == null ? rule.getStatus() : request.status();
        if (nextStatus == SplitRuleStatus.ACTIVE
                && request.allocationType() == SplitAllocationType.PERCENTAGE) {
            validateTotalActivePercentage(userId, request.percentageBps(), ruleId);
        }

        rule.updateConfiguration(
                request.name().trim(),
                request.allocationType(),
                request.allocationType() == SplitAllocationType.FIXED
                        ? request.fixedAmountMinor()
                        : null,
                request.allocationType() == SplitAllocationType.PERCENTAGE
                        ? request.percentageBps()
                        : null,
                request.priority().shortValue(),
                nextStatus);
        rule = splitRuleRepository.save(rule);

        auditLogService.record(
                userId,
                "CUSTOMER",
                "SPLIT_RULE_UPDATED",
                "SPLIT_RULE",
                rule.getId().toString(),
                Map.of(
                        "allocationType", rule.getAllocationType().name(),
                        "priority", rule.getPriority(),
                        "status", rule.getStatus().name()),
                ipAddress,
                userAgent);

        DestinationView destView = resolveDestinationViewForSingle(userId, rule);
        return toResponse(rule, destView, 0L, 0L);
    }

    @Transactional
    public SplitRuleResponse updateRuleStatus(
            UUID userId,
            UUID ruleId,
            UpdateSplitRuleStatusRequest request,
            String ipAddress,
            String userAgent) {
        SplitRuleEntity rule = findOwnedRule(userId, ruleId);
        if (request.status() == SplitRuleStatus.ACTIVE
                && rule.getAllocationType() == SplitAllocationType.PERCENTAGE
                && rule.getPercentageBps() != null) {
            validateTotalActivePercentage(userId, rule.getPercentageBps(), ruleId);
        }
        rule.updateStatus(request.status());
        rule = splitRuleRepository.save(rule);

        auditLogService.record(
                userId,
                "CUSTOMER",
                "SPLIT_RULE_STATUS_UPDATED",
                "SPLIT_RULE",
                rule.getId().toString(),
                Map.of("status", rule.getStatus().name()),
                ipAddress,
                userAgent);

        DestinationView destView = resolveDestinationViewForSingle(userId, rule);
        return toResponse(rule, destView, 0L, 0L);
    }

    @Transactional
    public void deleteRule(UUID userId, UUID ruleId, String ipAddress, String userAgent) {
        SplitRuleEntity rule = findOwnedRule(userId, ruleId);
        rule.softDelete();
        splitRuleRepository.save(rule);

        auditLogService.record(
                userId,
                "CUSTOMER",
                "SPLIT_RULE_DELETED",
                "SPLIT_RULE",
                rule.getId().toString(),
                Map.of(
                        "destinationType", rule.getDestinationType().name(),
                        "destinationId", rule.getDestinationId().toString()),
                ipAddress,
                userAgent);
    }

    private void validateAllocationFields(
            SplitAllocationType allocationType, Long fixedAmountMinor, Integer percentageBps) {
        if (allocationType == SplitAllocationType.FIXED) {
            if (fixedAmountMinor == null || fixedAmountMinor <= 0L) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_RULE_AMOUNT",
                        "Fixed split rules require a positive amount");
            }
            if (percentageBps != null) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_RULE_CONFIGURATION",
                        "Fixed split rules cannot include a percentage");
            }
        } else {
            if (percentageBps == null || percentageBps < 1 || percentageBps > MAX_PERCENTAGE_BPS) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_RULE_PERCENTAGE",
                        "Percentage split rules must be between 0.01% and 100%");
            }
            if (fixedAmountMinor != null) {
                throw new ApiException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_RULE_CONFIGURATION",
                        "Percentage split rules cannot include a fixed amount");
            }
        }
    }

    private void validateTotalActivePercentage(
            UUID userId, int newPercentageBps, UUID excludingRuleId) {
        List<SplitRuleEntity> activeRules = splitRuleRepository
                .findAllByUserIdAndStatusAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
                        userId, SplitRuleStatus.ACTIVE);
        int existingBps = 0;
        for (SplitRuleEntity existing : activeRules) {
            if (excludingRuleId != null && excludingRuleId.equals(existing.getId())) {
                continue;
            }
            if (existing.getAllocationType() == SplitAllocationType.PERCENTAGE
                    && existing.getPercentageBps() != null) {
                existingBps += existing.getPercentageBps();
            }
        }
        if (existingBps + newPercentageBps > MAX_PERCENTAGE_BPS) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "PERCENTAGE_TOTAL_EXCEEDED",
                    "Total active percentage rules cannot exceed 100%");
        }
    }

    private SplitRuleEntity findOwnedRule(UUID userId, UUID ruleId) {
        return splitRuleRepository.findByIdAndUserIdAndDeletedAtIsNull(ruleId, userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "SPLIT_RULE_NOT_FOUND", "Split rule not found"));
    }

    private DestinationView requireOwnedActiveDestination(
            UUID userId, SplitDestinationType type, UUID destinationId) {
        if (type == SplitDestinationType.WALLET) {
            WalletEntity wallet = walletRepository
                    .findByIdAndUserIdAndArchivedFalse(destinationId, userId)
                    .orElseThrow(() -> new ApiException(
                            HttpStatus.NOT_FOUND,
                            "DESTINATION_NOT_FOUND",
                            "Selected wallet was not found or is archived"));
            return new DestinationView(
                    wallet.getName(),
                    formatCategoryLabel(wallet.getCategory().name()) + " Wallet",
                    wallet.getAccentColor(),
                    true);
        }
        BeneficiaryEntity beneficiary = beneficiaryRepository
                .findByIdAndUserIdAndStatusNot(destinationId, userId, BeneficiaryStatus.DELETED)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "DESTINATION_NOT_FOUND",
                        "Selected beneficiary was not found"));
        if (beneficiary.getStatus() != BeneficiaryStatus.ACTIVE) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "DESTINATION_PAUSED",
                    "Resume this beneficiary before creating a split rule for it");
        }
        return new DestinationView(
                beneficiary.getAccountName(),
                beneficiary.getBankName()
                        + " • "
                        + MaskingUtils.maskIdentifier(beneficiary.getAccountNumber()),
                DEFAULT_BENEFICIARY_ACCENT,
                true);
    }

    private DestinationView resolveDestinationViewForSingle(UUID userId, SplitRuleEntity rule) {
        if (rule.getDestinationType() == SplitDestinationType.WALLET) {
            return walletRepository.findByIdAndUserIdAndArchivedFalse(rule.getDestinationId(), userId)
                    .map(w -> new DestinationView(
                            w.getName(),
                            formatCategoryLabel(w.getCategory().name()) + " Wallet",
                            w.getAccentColor(),
                            true))
                    .orElse(new DestinationView("Archived Wallet", "Wallet", "#64748B", false));
        }
        return beneficiaryRepository
                .findByIdAndUserIdAndStatusNot(
                        rule.getDestinationId(), userId, BeneficiaryStatus.DELETED)
                .map(b -> new DestinationView(
                        b.getAccountName(),
                        b.getBankName() + " • " + MaskingUtils.maskIdentifier(b.getAccountNumber()),
                        DEFAULT_BENEFICIARY_ACCENT,
                        b.getStatus() == BeneficiaryStatus.ACTIVE))
                .orElse(new DestinationView(
                        "Removed Beneficiary", "Beneficiary", "#64748B", false));
    }

    private DestinationView resolveDestinationView(
            SplitRuleEntity rule,
            Map<UUID, WalletEntity> walletsById,
            Map<UUID, BeneficiaryEntity> beneficiariesById) {
        if (rule.getDestinationType() == SplitDestinationType.WALLET) {
            WalletEntity wallet = walletsById.get(rule.getDestinationId());
            if (wallet == null) {
                return new DestinationView("Archived Wallet", "Wallet", "#64748B", false);
            }
            return new DestinationView(
                    wallet.getName(),
                    formatCategoryLabel(wallet.getCategory().name()) + " Wallet",
                    wallet.getAccentColor(),
                    true);
        }
        BeneficiaryEntity beneficiary = beneficiariesById.get(rule.getDestinationId());
        if (beneficiary == null) {
            return new DestinationView("Removed Beneficiary", "Beneficiary", "#64748B", false);
        }
        return new DestinationView(
                beneficiary.getAccountName(),
                beneficiary.getBankName()
                        + " • "
                        + MaskingUtils.maskIdentifier(beneficiary.getAccountNumber()),
                DEFAULT_BENEFICIARY_ACCENT,
                beneficiary.getStatus() == BeneficiaryStatus.ACTIVE);
    }

    private List<DestinationOptionDto> buildDestinationOptions(
            List<SplitRuleEntity> rules,
            Map<UUID, WalletEntity> walletsById,
            Map<UUID, BeneficiaryEntity> beneficiariesById) {
        Map<String, SplitRuleEntity> ruleByDestKey = new HashMap<>();
        for (SplitRuleEntity rule : rules) {
            ruleByDestKey.put(
                    rule.getDestinationType().name() + ":" + rule.getDestinationId(), rule);
        }

        List<DestinationOptionDto> options = new ArrayList<>();
        for (WalletEntity wallet : walletsById.values()) {
            SplitRuleEntity existing = ruleByDestKey.get("WALLET:" + wallet.getId());
            options.add(new DestinationOptionDto(
                    SplitDestinationType.WALLET,
                    wallet.getId(),
                    wallet.getName(),
                    formatCategoryLabel(wallet.getCategory().name()) + " Wallet",
                    wallet.getAccentColor(),
                    true,
                    existing != null ? existing.getId() : null,
                    existing != null ? existing.getName() : null));
        }
        for (BeneficiaryEntity beneficiary : beneficiariesById.values()) {
            SplitRuleEntity existing = ruleByDestKey.get("BENEFICIARY:" + beneficiary.getId());
            options.add(new DestinationOptionDto(
                    SplitDestinationType.BENEFICIARY,
                    beneficiary.getId(),
                    beneficiary.getAccountName(),
                    beneficiary.getBankName()
                            + " • "
                            + MaskingUtils.maskIdentifier(beneficiary.getAccountNumber()),
                    DEFAULT_BENEFICIARY_ACCENT,
                    beneficiary.getStatus() == BeneficiaryStatus.ACTIVE,
                    existing != null ? existing.getId() : null,
                    existing != null ? existing.getName() : null));
        }
        return options;
    }

    private Map<UUID, Long> loadMonthlyAllocatedMap(List<SplitRuleEntity> rules) {
        if (rules.isEmpty()) {
            return Map.of();
        }
        List<UUID> ruleIds = rules.stream().map(SplitRuleEntity::getId).toList();
        Instant startOfMonth = YearMonth.now(ZoneOffset.UTC).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Map<UUID, Long> result = new HashMap<>();
        for (RuleMonthlyAllocationProjection row :
                splitExecutionItemRepository.sumMonthlyAllocatedByRuleIds(ruleIds, startOfMonth)) {
            if (row.getSplitRuleId() != null) {
                result.put(row.getSplitRuleId(), row.getAllocatedMinor());
            }
        }
        return result;
    }

    public static long computeRuleAmount(
            SplitRuleEntity rule, long baseSalaryMinor, String currencyCode) {
        if (rule.getAllocationType() == SplitAllocationType.FIXED) {
            return rule.getFixedAmountMinor() == null ? 0L : rule.getFixedAmountMinor();
        }
        if (baseSalaryMinor <= 0L || rule.getPercentageBps() == null) {
            return 0L;
        }
        return Money.ofMinor(baseSalaryMinor, currencyCode)
                .percentageOf(rule.getPercentageBps())
                .amountMinor();
    }

    private static SplitRuleStatus parseStatusFilter(String statusFilter) {
        if (statusFilter == null || statusFilter.isBlank() || "ALL".equalsIgnoreCase(statusFilter)) {
            return null;
        }
        if ("ACTIVE".equalsIgnoreCase(statusFilter)) {
            return SplitRuleStatus.ACTIVE;
        }
        if ("PAUSED".equalsIgnoreCase(statusFilter)) {
            return SplitRuleStatus.PAUSED;
        }
        return null;
    }

    private String resolveUserCurrency(UUID userId) {
        return userRepository.findById(userId)
                .map(UserEntity::getCurrencyCode)
                .orElse("NGN");
    }

    private static String formatCategoryLabel(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Other";
        }
        String lower = raw.trim().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    private static SplitRuleResponse toResponse(
            SplitRuleEntity rule,
            DestinationView destView,
            long projectedAmountMinor,
            long allocatedThisMonthMinor) {
        return new SplitRuleResponse(
                rule.getId(),
                rule.getName(),
                rule.getDestinationType(),
                rule.getDestinationId(),
                destView.name(),
                destView.subtitle(),
                destView.accentColor(),
                destView.active(),
                rule.getAllocationType(),
                rule.getFixedAmountMinor(),
                rule.getPercentageBps(),
                rule.getPriority().intValue(),
                rule.getStatus(),
                rule.getCurrencyCode(),
                projectedAmountMinor,
                allocatedThisMonthMinor,
                rule.getCreatedAt(),
                rule.getUpdatedAt());
    }

    private record DestinationView(String name, String subtitle, String accentColor, boolean active) {}
}
