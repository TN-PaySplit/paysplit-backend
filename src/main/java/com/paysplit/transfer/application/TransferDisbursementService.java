package com.paysplit.transfer.application;

import com.paysplit.account.domain.PaymentProvider;
import com.paysplit.account.domain.PaymentProvider.TransferRequest;
import com.paysplit.account.domain.PaymentProvider.TransferResponse;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.common.money.Money;
import com.paysplit.notification.application.NotificationService;
import com.paysplit.notification.application.PaySplitEmailTemplates;
import com.paysplit.notification.domain.EmailProvider;
import com.paysplit.notification.domain.EmailProvider.EmailMessage;
import com.paysplit.split.domain.SplitExecutionEntity;
import com.paysplit.split.domain.SplitExecutionRepository;
import com.paysplit.split.domain.SplitExecutionStatus;
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Phase B / C transfer dispatcher. Intentionally non-transactional so external Paystack HTTP calls
 * never hold PostgreSQL row locks.
 */
@Service
public class TransferDisbursementService {

    private static final Logger LOG = LoggerFactory.getLogger(TransferDisbursementService.class);

    private final ExternalTransferRepository externalTransferRepository;
    private final SplitExecutionRepository splitExecutionRepository;
    private final UserRepository userRepository;
    private final PaymentProvider paymentProvider;
    private final TransferSettlementService transferSettlementService;
    private final EmailProvider emailProvider;
    private NotificationService notificationService;
    private String frontendUrl = "https://my-paysplit.vercel.app";

    public TransferDisbursementService(
            ExternalTransferRepository externalTransferRepository,
            SplitExecutionRepository splitExecutionRepository,
            UserRepository userRepository,
            PaymentProvider paymentProvider,
            TransferSettlementService transferSettlementService,
            EmailProvider emailProvider) {
        this.externalTransferRepository = externalTransferRepository;
        this.splitExecutionRepository = splitExecutionRepository;
        this.userRepository = userRepository;
        this.paymentProvider = paymentProvider;
        this.transferSettlementService = transferSettlementService;
        this.emailProvider = emailProvider;
    }

    @Autowired(required = false)
    public void setNotificationService(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Autowired(required = false)
    public void setFrontendUrl(
            @Value("${paysplit.frontend-url:https://my-paysplit.vercel.app}") String frontendUrl) {
        this.frontendUrl = PaySplitEmailTemplates.normalizeAppUrl(frontendUrl);
    }

    public void dispatchInitiatedTransfers(UUID executionId) {
        List<ExternalTransferEntity> initiated = externalTransferRepository
                .findAllByExecutionIdAndStatusOrderByCreatedAtAsc(
                        executionId, TransferStatus.INITIATED);

        for (ExternalTransferEntity transfer : initiated) {
            dispatchSingleTransfer(transfer);
        }

        SplitExecutionEntity execution = transferSettlementService.recomputeExecutionStatus(executionId);
        if (execution != null
                && (execution.getStatus() == SplitExecutionStatus.COMPLETED
                        || execution.getStatus() == SplitExecutionStatus.PARTIALLY_COMPLETED)) {
            sendSplitSummaryEmail(execution);
        }
    }

    public void dispatchSingleTransfer(ExternalTransferEntity transfer) {
        try {
            TransferResponse response = paymentProvider.initiateTransfer(new TransferRequest(
                    transfer.getIdempotencyKey(),
                    Money.ofMinor(transfer.getAmountMinor(), transfer.getCurrencyCode()),
                    transfer.getBankCode(),
                    transfer.getAccountNumberSnapshot(),
                    transfer.getAccountNameSnapshot(),
                    transfer.getNarration()));

            if (response.status() == TransferStatus.SUCCESS) {
                transferSettlementService.settleTransferSuccess(
                        transfer.getIdempotencyKey(),
                        response.providerReference(),
                        response.gatewayMessage());
            } else if (response.status() == TransferStatus.FAILED
                    || response.status() == TransferStatus.REVERSED) {
                transferSettlementService.reverseTransferFailure(
                        transfer.getIdempotencyKey(),
                        response.providerReference(),
                        response.status(),
                        response.gatewayMessage());
            } else {
                transferSettlementService.recordPendingOrRetrying(
                        transfer.getId(),
                        response.providerReference(),
                        response.status() == TransferStatus.RETRYING
                                ? TransferStatus.RETRYING
                                : TransferStatus.PENDING,
                        response.gatewayMessage());
            }
        } catch (RuntimeException ex) {
            LOG.warn(
                    "External transfer dispatch deferred for reconciliation transferId={}",
                    transfer.getId(),
                    ex);
            transferSettlementService.recordPendingOrRetrying(
                    transfer.getId(),
                    transfer.getProviderReference(),
                    TransferStatus.RETRYING,
                    "Transfer queued for reconciliation after temporary provider error");
        }
    }

    public void reconcileSingleTransfer(ExternalTransferEntity transfer) {
        if (transfer.getStatus() == TransferStatus.INITIATED
                || (transfer.getStatus() == TransferStatus.RETRYING
                        && (transfer.getProviderReference() == null
                                || transfer.getProviderReference().isBlank()))) {
            dispatchSingleTransfer(transfer);
            return;
        }
        try {
            TransferResponse statusResponse =
                    paymentProvider.getTransferStatus(transfer.getIdempotencyKey());
            if (statusResponse.status() == TransferStatus.SUCCESS) {
                transferSettlementService.settleTransferSuccess(
                        transfer.getIdempotencyKey(),
                        statusResponse.providerReference(),
                        statusResponse.gatewayMessage());
            } else if (statusResponse.status() == TransferStatus.FAILED
                    || statusResponse.status() == TransferStatus.REVERSED) {
                transferSettlementService.reverseTransferFailure(
                        transfer.getIdempotencyKey(),
                        statusResponse.providerReference(),
                        statusResponse.status(),
                        statusResponse.gatewayMessage());
            } else {
                transferSettlementService.touchChecked(transfer.getId());
            }
        } catch (RuntimeException ex) {
            LOG.warn(
                    "Failed to verify pending transfer transferId={}",
                    transfer.getId(),
                    ex);
            transferSettlementService.touchChecked(transfer.getId());
        }
    }

    public void notifyExecutionCompleted(UUID executionId) {
        splitExecutionRepository.findById(executionId).ifPresent(this::sendSplitSummaryEmail);
    }

    private void sendSplitSummaryEmail(SplitExecutionEntity execution) {
        try {
            UserEntity user = userRepository.findById(execution.getUserId()).orElse(null);
            if (user == null) {
                return;
            }
            String firstName = (user.getFirstName() == null || user.getFirstName().isBlank())
                    ? "there"
                    : user.getFirstName().trim();
            String formattedAllocated = formatNaira(execution.getTotalAllocatedMinor());
            String formattedRemainder = formatNaira(execution.getRemainderMinor());
            String statusLabel = execution.getStatus().name().toLowerCase().replace('_', ' ');
            String triggerType = execution.getTriggerType().name();
            String appUrl = PaySplitEmailTemplates.normalizeAppUrl(frontendUrl);
            String historyUrl = appUrl + "/split-history?execution=" + execution.getId();
            String subject = "Your PaySplit salary split is " + statusLabel;
            String text = "Hi "
                    + firstName
                    + ",\n\nYour salary split ("
                    + triggerType
                    + ") processed "
                    + formattedAllocated
                    + " across your configured destinations. Remaining salary balance: "
                    + formattedRemainder
                    + ".\n\nView full details in your PaySplit Split History.";
            String html = PaySplitEmailTemplates.splitSummary(
                    firstName,
                    statusLabel,
                    triggerType,
                    formattedAllocated,
                    formattedRemainder,
                    historyUrl,
                    appUrl);
            if (notificationService != null) {
                String notifType = execution.getStatus() == SplitExecutionStatus.COMPLETED
                        ? "SPLIT_COMPLETED"
                        : "SPLIT_PARTIAL";
                notificationService.createInAppNotification(
                        user.getId(),
                        notifType,
                        "Salary split " + statusLabel,
                        "Allocated " + formattedAllocated + " across your destinations. Remainder: "
                                + formattedRemainder + ".",
                        "/split-history?execution=" + execution.getId(),
                        Map.of(
                                "executionId", execution.getId().toString(),
                                "allocatedMinor", execution.getTotalAllocatedMinor()));
            }
            if (notificationService == null
                    || notificationService.isEmailCategoryEnabled(user.getId(), "split-summary")) {
                emailProvider.send(new EmailMessage(
                        user.getEmail(),
                        subject,
                        html,
                        text,
                        Map.of("category", "split-summary"),
                        Map.of(
                                "firstName", firstName,
                                "statusLabel", statusLabel,
                                "triggerType", triggerType,
                                "allocatedAmount", formattedAllocated,
                                "remainderAmount", formattedRemainder,
                                "historyUrl", historyUrl,
                                "appUrl", appUrl)));
            }
        } catch (RuntimeException ex) {
            LOG.warn("Unable to send split summary email executionId={}", execution.getId(), ex);
        }
    }

    private static String formatNaira(long minor) {
        long major = minor / 100L;
        long kobo = Math.abs(minor % 100L);
        return String.format("₦%,d.%02d", major, kobo);
    }
}
