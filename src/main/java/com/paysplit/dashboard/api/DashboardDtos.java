package com.paysplit.dashboard.api;

import com.paysplit.destination.api.DestinationDtos.WalletSummaryResponse;
import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import com.paysplit.notification.api.NotificationDtos.NotificationItemDto;
import com.paysplit.transaction.api.TransactionDtos.TransactionItemDto;
import java.util.List;

public final class DashboardDtos {

    private DashboardDtos() {}

    public record MonthlyCashFlowPoint(
            String monthKey,
            String monthLabel,
            long salaryInflowMinor,
            long walletAllocatedMinor,
            long beneficiaryPaidMinor) {}

    public record DashboardSummaryResponse(
            String currencyCode,
            String kycStatus,
            boolean salaryAccountProvisioned,
            SalaryAccountSummary salaryAccount,
            long salaryAccountBalanceMinor,
            long unallocatedSalaryMinor,
            long pendingPayoutMinor,
            long totalInWalletsMinor,
            int activeWalletCount,
            int targetWalletCount,
            long salaryBaselineMinor,
            long projectedSplitAllocationMinor,
            long projectedWalletAllocationMinor,
            long projectedBeneficiaryAllocationMinor,
            long projectedRemainderMinor,
            int projectedAllocationPercent,
            int activeSplitRuleCount,
            String fundStatus,
            boolean salaryExpectedButNotReceived,
            long totalConfirmedSalaryMinor,
            Integer monthOverMonthChangePercent,
            List<MonthlyCashFlowPoint> monthlyCashFlow,
            List<WalletSummaryResponse> topWallets,
            List<TransactionItemDto> recentTransactions,
            long unreadNotificationCount,
            List<NotificationItemDto> recentNotifications) {}
}
