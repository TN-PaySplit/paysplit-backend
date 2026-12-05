package com.paysplit.dashboard.application;

import com.paysplit.account.application.SalaryAccountService;
import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.common.web.ApiException;
import com.paysplit.dashboard.api.DashboardDtos.DashboardSummaryResponse;
import com.paysplit.dashboard.api.DashboardDtos.MonthlyCashFlowPoint;
import com.paysplit.destination.api.DestinationDtos.WalletSummaryResponse;
import com.paysplit.destination.application.WalletService;
import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.notification.api.NotificationDtos.NotificationListResponse;
import com.paysplit.notification.application.NotificationService;
import com.paysplit.split.application.SplitRuleService;
import com.paysplit.split.domain.SalaryDepositEntity;
import com.paysplit.split.domain.SalaryDepositRepository;
import com.paysplit.split.domain.SplitDestinationType;
import com.paysplit.split.domain.SplitRuleEntity;
import com.paysplit.split.domain.SplitRuleRepository;
import com.paysplit.split.domain.SplitRuleStatus;
import com.paysplit.transaction.api.TransactionDtos.TransactionItemDto;
import com.paysplit.transaction.application.TransactionService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {

    private static final DateTimeFormatter MONTH_LABEL_FMT =
            DateTimeFormatter.ofPattern("MMM yy", Locale.US);

    private final UserRepository userRepository;
    private final SalaryAccountRepository salaryAccountRepository;
    private final SalaryDepositRepository salaryDepositRepository;
    private final SplitRuleRepository splitRuleRepository;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerService ledgerService;
    private final WalletService walletService;
    private final TransactionService transactionService;
    private final NotificationService notificationService;

    public DashboardService(
            UserRepository userRepository,
            SalaryAccountRepository salaryAccountRepository,
            SalaryDepositRepository salaryDepositRepository,
            SplitRuleRepository splitRuleRepository,
            LedgerAccountRepository ledgerAccountRepository,
            LedgerService ledgerService,
            WalletService walletService,
            TransactionService transactionService,
            NotificationService notificationService) {
        this.userRepository = userRepository;
        this.salaryAccountRepository = salaryAccountRepository;
        this.salaryDepositRepository = salaryDepositRepository;
        this.splitRuleRepository = splitRuleRepository;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerService = ledgerService;
        this.walletService = walletService;
        this.transactionService = transactionService;
        this.notificationService = notificationService;
    }

    @Transactional(readOnly = true)
    public DashboardSummaryResponse getSummary(UUID userId, int months) {
        int boundedMonths = Math.min(Math.max(months, 3), 12);
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User account not found"));

        String currency = user.getCurrencyCode();
        ZoneId zone = parseZone(user.getTimezone());

        SalaryAccountEntity salaryEntity = salaryAccountRepository.findByUserId(userId).orElse(null);
        SalaryAccountSummary salarySummary = salaryEntity != null
                ? SalaryAccountService.toSummary(salaryEntity, user.getTimezone())
                : null;

        long salaryBalanceMinor = ledgerAccountRepository
                .findByUserIdAndAccountTypeAndCurrencyCode(
                        userId, LedgerAccountType.USER_SALARY, currency)
                .map(LedgerAccountEntity::getId)
                .map(ledgerService::deriveBalanceMinor)
                .orElse(0L);

        long pendingPayoutMinor = ledgerAccountRepository
                .findByUserIdAndAccountTypeAndCurrencyCode(
                        userId, LedgerAccountType.USER_PENDING_PAYOUT, currency)
                .map(LedgerAccountEntity::getId)
                .map(ledgerService::deriveBalanceMinor)
                .orElse(0L);

        long unallocatedSalaryMinor = salaryDepositRepository.sumUnallocatedMinorByUserId(userId);
        SalaryDepositEntity latestDeposit =
                salaryDepositRepository.findTopByUserIdOrderByReceivedAtDesc(userId).orElse(null);

        List<WalletSummaryResponse> wallets = walletService.listWallets(userId);
        long totalInWalletsMinor = 0L;
        int targetWalletCount = 0;
        for (WalletSummaryResponse wallet : wallets) {
            totalInWalletsMinor += wallet.balanceMinor();
            if (wallet.targetAmountMinor() != null && wallet.targetAmountMinor() > 0L) {
                targetWalletCount += 1;
            }
        }
        List<WalletSummaryResponse> topWallets =
                wallets.size() > 5 ? wallets.subList(0, 5) : wallets;

        long salaryBaselineMinor = 0L;
        if (salaryEntity != null
                && salaryEntity.getExpectedSalaryMinor() != null
                && salaryEntity.getExpectedSalaryMinor() > 0L) {
            salaryBaselineMinor = salaryEntity.getExpectedSalaryMinor();
        } else if (latestDeposit != null) {
            salaryBaselineMinor = latestDeposit.getAmountMinor();
        }

        List<SplitRuleEntity> activeRules = splitRuleRepository
                .findAllByUserIdAndStatusAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
                        userId, SplitRuleStatus.ACTIVE);

        long projectedSplitTotal = 0L;
        long projectedWalletTotal = 0L;
        long projectedBeneficiaryTotal = 0L;
        long remaining = salaryBaselineMinor;

        for (SplitRuleEntity rule : activeRules) {
            long requested = SplitRuleService.computeRuleAmount(rule, salaryBaselineMinor, currency);
            if (salaryBaselineMinor > 0L && requested <= remaining) {
                remaining -= requested;
                projectedSplitTotal += requested;
                if (rule.getDestinationType() == SplitDestinationType.WALLET) {
                    projectedWalletTotal += requested;
                } else {
                    projectedBeneficiaryTotal += requested;
                }
            }
        }

        long projectedRemainder = Math.max(0L, salaryBaselineMinor - projectedSplitTotal);
        int projectedAllocationPercent = salaryBaselineMinor > 0L
                ? (int) Math.min(100L, Math.round((projectedSplitTotal * 100.0) / salaryBaselineMinor))
                : 0;

        String fundStatus = unallocatedSalaryMinor > 0L && salaryBalanceMinor > 0L
                ? "AVAILABLE"
                : "UNAVAILABLE";

        boolean salaryExpectedNotReceived = computeSalaryExpectedNotReceived(
                salaryEntity, latestDeposit, zone);

        LocalDate today = LocalDate.now(zone);
        YearMonth currentMonth = YearMonth.from(today);
        YearMonth startMonth = currentMonth.minusMonths(boundedMonths - 1L);
        List<TransactionItemDto> windowTransactions = transactionService.loadFilteredTransactions(
                userId, "ALL", "ALL", null, startMonth.atDay(1), today);

        Map<YearMonth, long[]> buckets = new LinkedHashMap<>();
        for (int i = 0; i < boundedMonths; i++) {
            buckets.put(startMonth.plusMonths(i), new long[] {0L, 0L, 0L});
        }
        long totalConfirmedSalary = 0L;
        for (TransactionItemDto tx : windowTransactions) {
            YearMonth ym = YearMonth.from(tx.createdAt().atZone(zone).toLocalDate());
            long[] bucket = buckets.get(ym);
            if (bucket == null) {
                continue;
            }
            if ("SALARY_DEPOSIT".equals(tx.transactionType())) {
                bucket[0] += tx.amountMinor();
                totalConfirmedSalary += tx.amountMinor();
            } else if ("SPLIT_ALLOCATION".equals(tx.transactionType())) {
                bucket[1] += tx.amountMinor();
            } else if ("SPLIT_PAYOUT_HOLD".equals(tx.transactionType())
                    && !"FAILED".equals(tx.status())
                    && !"REVERSED".equals(tx.status())) {
                bucket[2] += tx.amountMinor();
            }
        }

        List<MonthlyCashFlowPoint> cashFlow = new ArrayList<>();
        for (Map.Entry<YearMonth, long[]> entry : buckets.entrySet()) {
            YearMonth ym = entry.getKey();
            long[] vals = entry.getValue();
            cashFlow.add(new MonthlyCashFlowPoint(
                    ym.toString(),
                    ym.format(MONTH_LABEL_FMT),
                    vals[0],
                    vals[1],
                    vals[2]));
        }

        Integer momChange = computeMonthOverMonthChange(buckets, currentMonth);

        List<TransactionItemDto> recentTransactions =
                transactionService.listTransactions(userId, "ALL", "ALL", null, null, null, 0, 6)
                        .items();

        NotificationListResponse notifList = notificationService.listNotifications(userId, 5);

        return new DashboardSummaryResponse(
                currency,
                user.getKycStatus().name(),
                salarySummary != null,
                salarySummary,
                salaryBalanceMinor,
                unallocatedSalaryMinor,
                pendingPayoutMinor,
                totalInWalletsMinor,
                wallets.size(),
                targetWalletCount,
                salaryBaselineMinor,
                projectedSplitTotal,
                projectedWalletTotal,
                projectedBeneficiaryTotal,
                projectedRemainder,
                projectedAllocationPercent,
                activeRules.size(),
                fundStatus,
                salaryExpectedNotReceived,
                totalConfirmedSalary,
                momChange,
                cashFlow,
                topWallets,
                recentTransactions,
                notifList.unreadCount(),
                notifList.items());
    }

    private static boolean computeSalaryExpectedNotReceived(
            SalaryAccountEntity salaryAccount,
            SalaryDepositEntity latestDeposit,
            ZoneId zone) {
        if (salaryAccount == null || salaryAccount.getExpectedSalaryDay() == null) {
            return false;
        }
        LocalDate today = LocalDate.now(zone);
        YearMonth currentMonth = YearMonth.from(today);
        int clampedDay = Math.min(
                Math.max(salaryAccount.getExpectedSalaryDay().intValue(), 1),
                currentMonth.lengthOfMonth());
        LocalDate thisMonthPayday = currentMonth.atDay(clampedDay);
        if (!today.isAfter(thisMonthPayday)) {
            return false;
        }
        if (latestDeposit == null) {
            return true;
        }
        Instant startOfMonth = currentMonth.atDay(1).atStartOfDay(zone).toInstant();
        return latestDeposit.getReceivedAt().isBefore(startOfMonth);
    }

    private static Integer computeMonthOverMonthChange(
            Map<YearMonth, long[]> buckets, YearMonth currentMonth) {
        long[] current = buckets.get(currentMonth);
        long[] previous = buckets.get(currentMonth.minusMonths(1L));
        if (current == null || previous == null || previous[0] <= 0L) {
            return null;
        }
        long diff = current[0] - previous[0];
        return (int) Math.round((diff * 100.0) / previous[0]);
    }

    private static ZoneId parseZone(String raw) {
        try {
            return ZoneId.of(raw != null && !raw.isBlank() ? raw : "Africa/Lagos");
        } catch (RuntimeException ex) {
            return ZoneId.of("Africa/Lagos");
        }
    }
}
