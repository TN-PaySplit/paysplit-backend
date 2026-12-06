package com.paysplit.transfer.application;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.account.domain.PaymentProvider;
import com.paysplit.account.domain.PaymentProvider.TransferResponse;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.notification.domain.EmailProvider;
import com.paysplit.split.domain.SplitExecutionRepository;
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SplitSchedulerJobsTest {

    @Test
    void reconcilePendingTransfersSettlesCompletedPendingTransfer() throws Exception {
        ExternalTransferRepository transferRepository = mock(ExternalTransferRepository.class);
        SplitExecutionRepository executionRepository = mock(SplitExecutionRepository.class);
        SalaryAccountRepository salaryAccountRepository = mock(SalaryAccountRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        PaymentProvider paymentProvider = mock(PaymentProvider.class);
        TransferSettlementService settlementService = mock(TransferSettlementService.class);
        EmailProvider emailProvider = mock(EmailProvider.class);

        TransferDisbursementService disbursementService = new TransferDisbursementService(
                transferRepository,
                executionRepository,
                userRepository,
                paymentProvider,
                settlementService,
                emailProvider);

        SplitSchedulerJobs jobs = new SplitSchedulerJobs(
                transferRepository,
                executionRepository,
                salaryAccountRepository,
                userRepository,
                disbursementService,
                settlementService,
                emailProvider);

        ExternalTransferEntity pending = new ExternalTransferEntity(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "split-exec-item-1",
                "PAYSTACK",
                "058",
                "GTBank",
                "0123456789",
                "Ada",
                "Split",
                50_000L,
                "NGN",
                UUID.randomUUID());
        Field statusField = ExternalTransferEntity.class.getDeclaredField("status");
        statusField.setAccessible(true);
        statusField.set(pending, TransferStatus.PENDING);

        when(transferRepository.findAllByStatusInAndUpdatedAtBefore(anyList(), any(Instant.class)))
                .thenReturn(List.of(pending));
        when(paymentProvider.getTransferStatus("split-exec-item-1"))
                .thenReturn(new TransferResponse("TRF_OK_1", TransferStatus.SUCCESS, "Settled"));

        jobs.reconcilePendingTransfers();

        verify(settlementService).settleTransferSuccess("split-exec-item-1", "TRF_OK_1", "Settled");
    }

    @Test
    void reconcilePendingTransfersRedispatchesRetryingTransferWithoutProviderRef() throws Exception {
        ExternalTransferRepository transferRepository = mock(ExternalTransferRepository.class);
        SplitExecutionRepository executionRepository = mock(SplitExecutionRepository.class);
        SalaryAccountRepository salaryAccountRepository = mock(SalaryAccountRepository.class);
        UserRepository userRepository = mock(UserRepository.class);
        PaymentProvider paymentProvider = mock(PaymentProvider.class);
        TransferSettlementService settlementService = mock(TransferSettlementService.class);
        EmailProvider emailProvider = mock(EmailProvider.class);

        TransferDisbursementService disbursementService = new TransferDisbursementService(
                transferRepository,
                executionRepository,
                userRepository,
                paymentProvider,
                settlementService,
                emailProvider);

        SplitSchedulerJobs jobs = new SplitSchedulerJobs(
                transferRepository,
                executionRepository,
                salaryAccountRepository,
                userRepository,
                disbursementService,
                settlementService,
                emailProvider);

        ExternalTransferEntity retrying = new ExternalTransferEntity(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "split-exec-item-retry",
                "PAYSTACK",
                "001",
                "Paystack Test Bank (Sandbox)",
                "0000000000",
                "TEST ACCOUNT",
                "Split",
                150_000_00L,
                "NGN",
                UUID.randomUUID());
        Field statusField = ExternalTransferEntity.class.getDeclaredField("status");
        statusField.setAccessible(true);
        statusField.set(retrying, TransferStatus.RETRYING);

        when(transferRepository.findAllByStatusInAndUpdatedAtBefore(anyList(), any(Instant.class)))
                .thenReturn(List.of(retrying));
        when(paymentProvider.initiateTransfer(any()))
                .thenReturn(new TransferResponse("PS_TRF_TEST_split-exec-item-retry", TransferStatus.SUCCESS, "OK"));

        jobs.reconcilePendingTransfers();

        verify(settlementService).settleTransferSuccess(
                "split-exec-item-retry", "PS_TRF_TEST_split-exec-item-retry", "OK");
    }
}
