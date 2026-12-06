package com.paysplit.transfer.application;

import com.paysplit.account.application.SalaryAccountService;
import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.notification.application.PaySplitEmailTemplates;
import com.paysplit.notification.domain.EmailProvider;
import com.paysplit.notification.domain.EmailProvider.EmailMessage;
import com.paysplit.split.domain.SplitExecutionEntity;
import com.paysplit.split.domain.SplitExecutionRepository;
import com.paysplit.split.domain.SplitExecutionStatus;
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "paysplit.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class SplitSchedulerJobs {

    private static final Logger LOG = LoggerFactory.getLogger(SplitSchedulerJobs.class);

    private final ExternalTransferRepository externalTransferRepository;
    private final SplitExecutionRepository splitExecutionRepository;
    private final SalaryAccountRepository salaryAccountRepository;
    private final UserRepository userRepository;
    private final TransferDisbursementService transferDisbursementService;
    private final TransferSettlementService transferSettlementService;
    private final EmailProvider emailProvider;
    private String frontendUrl = "https://my-paysplit.vercel.app";

    public SplitSchedulerJobs(
            ExternalTransferRepository externalTransferRepository,
            SplitExecutionRepository splitExecutionRepository,
            SalaryAccountRepository salaryAccountRepository,
            UserRepository userRepository,
            TransferDisbursementService transferDisbursementService,
            TransferSettlementService transferSettlementService,
            EmailProvider emailProvider) {
        this.externalTransferRepository = externalTransferRepository;
        this.splitExecutionRepository = splitExecutionRepository;
        this.salaryAccountRepository = salaryAccountRepository;
        this.userRepository = userRepository;
        this.transferDisbursementService = transferDisbursementService;
        this.transferSettlementService = transferSettlementService;
        this.emailProvider = emailProvider;
    }

    @Autowired(required = false)
    public void setFrontendUrl(
            @Value("${paysplit.frontend-url:https://my-paysplit.vercel.app}") String frontendUrl) {
        this.frontendUrl = PaySplitEmailTemplates.normalizeAppUrl(frontendUrl);
    }

    @Scheduled(fixedDelayString = "PT5M")
    @SchedulerLock(
            name = "reconcile_pending_transfers",
            lockAtLeastFor = "PT30S",
            lockAtMostFor = "PT4M")
    public void reconcilePendingTransfers() {
        Instant cutoff = Instant.now().minus(1L, ChronoUnit.MINUTES);
        List<ExternalTransferEntity> staleTransfers = externalTransferRepository
                .findAllByStatusInAndUpdatedAtBefore(
                        List.of(
                                TransferStatus.INITIATED,
                                TransferStatus.PENDING,
                                TransferStatus.RETRYING),
                        cutoff);
        for (ExternalTransferEntity transfer : staleTransfers) {
            try {
                transferDisbursementService.reconcileSingleTransfer(transfer);
            } catch (RuntimeException ex) {
                LOG.warn("Error reconciling transferId={}", transfer.getId(), ex);
            }
        }
    }

    @Scheduled(fixedDelayString = "PT10M")
    @SchedulerLock(
            name = "recover_stuck_splits",
            lockAtLeastFor = "PT30S",
            lockAtMostFor = "PT8M")
    public void recoverStuckSplits() {
        Instant cutoff = Instant.now().minus(5L, ChronoUnit.MINUTES);
        List<SplitExecutionEntity> stuckExecutions = splitExecutionRepository
                .findAllByStatusInAndUpdatedAtBefore(
                        List.of(SplitExecutionStatus.PENDING, SplitExecutionStatus.IN_PROGRESS),
                        cutoff);
        for (SplitExecutionEntity execution : stuckExecutions) {
            try {
                List<ExternalTransferEntity> initiated = externalTransferRepository
                        .findAllByExecutionIdAndStatusOrderByCreatedAtAsc(
                                execution.getId(), TransferStatus.INITIATED);
                if (!initiated.isEmpty()) {
                    transferDisbursementService.dispatchInitiatedTransfers(execution.getId());
                } else {
                    transferSettlementService.recomputeExecutionStatus(execution.getId());
                }
            } catch (RuntimeException ex) {
                LOG.warn("Error recovering stuck split executionId={}", execution.getId(), ex);
            }
        }
    }

    @Scheduled(cron = "0 0 8 * * *", zone = "UTC")
    @SchedulerLock(
            name = "upcoming_salary_reminders",
            lockAtLeastFor = "PT1M",
            lockAtMostFor = "PT10M")
    public void sendUpcomingSalaryReminders() {
        List<SalaryAccountEntity> accounts =
                salaryAccountRepository.findAllByStatusAndExpectedSalaryDayIsNotNull(
                        SalaryAccountStatus.ACTIVE);
        for (SalaryAccountEntity account : accounts) {
            UserEntity user = userRepository.findById(account.getUserId()).orElse(null);
            if (user == null) {
                continue;
            }
            ZoneId zone = parseZone(user.getTimezone());
            LocalDate today = LocalDate.now(zone);
            LocalDate nextPayday = SalaryAccountService.computeNextExpectedPayday(
                    account.getExpectedSalaryDay().intValue(), zone, today);
            if (ChronoUnit.DAYS.between(today, nextPayday) == 2L) {
                try {
                    String firstName = firstNameOrFallback(user);
                    String expectedPayday = nextPayday.toString();
                    String appUrl = PaySplitEmailTemplates.normalizeAppUrl(frontendUrl);
                    String rulesUrl = appUrl + "/split-rules";
                    emailProvider.send(new EmailMessage(
                            user.getEmail(),
                            "Upcoming salary reminder — review your PaySplit rules",
                            PaySplitEmailTemplates.salaryReminder(
                                    firstName, expectedPayday, rulesUrl, appUrl),
                            "Hi "
                                    + firstName
                                    + ", your expected payday is "
                                    + expectedPayday
                                    + ". Review your active split rules before payday.",
                            Map.of("category", "salary-reminder"),
                            Map.of(
                                    "firstName", firstName,
                                    "expectedPayday", expectedPayday,
                                    "rulesUrl", rulesUrl,
                                    "appUrl", appUrl)));
                } catch (RuntimeException ex) {
                    LOG.warn("Failed sending payday reminder userId={}", user.getId(), ex);
                }
            }
        }
    }

    @Scheduled(cron = "0 0 9 1 * *", zone = "UTC")
    @SchedulerLock(
            name = "monthly_split_summaries",
            lockAtLeastFor = "PT1M",
            lockAtMostFor = "PT10M")
    public void sendMonthlySplitSummaries() {
        YearMonth previousMonth = YearMonth.now(ZoneOffset.UTC).minusMonths(1L);
        Instant from = previousMonth.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant to = previousMonth.plusMonths(1L).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);

        List<SalaryAccountEntity> activeAccounts =
                salaryAccountRepository.findAllByStatusAndExpectedSalaryDayIsNotNull(
                        SalaryAccountStatus.ACTIVE);
        for (SalaryAccountEntity account : activeAccounts) {
            long splitCount = splitExecutionRepository
                    .countByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                            account.getUserId(), from, to);
            if (splitCount <= 0L) {
                continue;
            }
            long totalAllocatedMinor = splitExecutionRepository.sumAllocatedMinorForUserBetween(
                    account.getUserId(), from, to);
            UserEntity user = userRepository.findById(account.getUserId()).orElse(null);
            if (user == null) {
                continue;
            }
            try {
                String firstName = firstNameOrFallback(user);
                String monthLabel = previousMonth.toString();
                String formatted = String.format(
                        "₦%,d.%02d", totalAllocatedMinor / 100L, Math.abs(totalAllocatedMinor % 100L));
                String appUrl = PaySplitEmailTemplates.normalizeAppUrl(frontendUrl);
                String dashboardUrl = appUrl + "/dashboard";
                emailProvider.send(new EmailMessage(
                        user.getEmail(),
                        "Your " + monthLabel + " PaySplit monthly summary",
                        PaySplitEmailTemplates.monthlySummary(
                                firstName, monthLabel, splitCount, formatted, dashboardUrl, appUrl),
                        "Hi "
                                + firstName
                                + ", last month PaySplit completed "
                                + splitCount
                                + " split run(s) totaling "
                                + formatted
                                + ".",
                        Map.of("category", "monthly-summary"),
                        Map.of(
                                "firstName", firstName,
                                "monthLabel", monthLabel,
                                "splitCount", String.valueOf(splitCount),
                                "totalAllocated", formatted,
                                "dashboardUrl", dashboardUrl,
                                "appUrl", appUrl)));
            } catch (RuntimeException ex) {
                LOG.warn("Failed sending monthly summary userId={}", user.getId(), ex);
            }
        }
    }

    private static String firstNameOrFallback(UserEntity user) {
        if (user == null || user.getFirstName() == null || user.getFirstName().isBlank()) {
            return "there";
        }
        return user.getFirstName().trim();
    }

    private static ZoneId parseZone(String raw) {
        try {
            return ZoneId.of(raw != null && !raw.isBlank() ? raw : "Africa/Lagos");
        } catch (RuntimeException ex) {
            return ZoneId.of("Africa/Lagos");
        }
    }
}
