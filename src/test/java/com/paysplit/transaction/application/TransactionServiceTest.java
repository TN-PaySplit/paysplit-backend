package com.paysplit.transaction.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.BeneficiaryStatus;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.ledger.domain.LedgerDirection;
import com.paysplit.ledger.domain.LedgerEntryEntity;
import com.paysplit.ledger.domain.LedgerEntryRepository;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionRepository;
import com.paysplit.ledger.domain.LedgerTransactionType;
import com.paysplit.transaction.api.TransactionDtos.TransactionPageResponse;
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class TransactionServiceTest {

    private LedgerAccountRepository ledgerAccountRepository;
    private LedgerTransactionRepository ledgerTransactionRepository;
    private LedgerEntryRepository ledgerEntryRepository;
    private WalletRepository walletRepository;
    private BeneficiaryRepository beneficiaryRepository;
    private ExternalTransferRepository externalTransferRepository;
    private UserRepository userRepository;
    private SalaryAccountRepository salaryAccountRepository;
    private TransactionService service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        ledgerAccountRepository = mock(LedgerAccountRepository.class);
        ledgerTransactionRepository = mock(LedgerTransactionRepository.class);
        ledgerEntryRepository = mock(LedgerEntryRepository.class);
        walletRepository = mock(WalletRepository.class);
        beneficiaryRepository = mock(BeneficiaryRepository.class);
        externalTransferRepository = mock(ExternalTransferRepository.class);
        userRepository = mock(UserRepository.class);
        salaryAccountRepository = mock(SalaryAccountRepository.class);

        service = new TransactionService(
                ledgerAccountRepository,
                ledgerTransactionRepository,
                ledgerEntryRepository,
                walletRepository,
                beneficiaryRepository,
                externalTransferRepository,
                userRepository,
                salaryAccountRepository);
        userId = UUID.randomUUID();
    }

    @Test
    void listTransactionsAndExportsReconcileAndNeutralizeCsvFormulaInjection() throws Exception {
        UUID salaryAcctId = UUID.randomUUID();
        LedgerAccountEntity salaryLedger = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_SALARY, UUID.randomUUID(), "NGN", false);
        setId(salaryLedger, salaryAcctId);

        UUID tx1Id = UUID.randomUUID();
        LedgerTransactionEntity depositTx = new LedgerTransactionEntity(
                "idem-sal-1",
                LedgerTransactionType.SALARY_DEPOSIT,
                "Salary deposit from =CMD('calc')",
                "TX-SAL001",
                Map.of("senderName", "=CMD('calc')", "providerReference", "PSK_123"));
        setId(depositTx, tx1Id);

        UUID tx2Id = UUID.randomUUID();
        LedgerTransactionEntity payoutHoldTx = new LedgerTransactionEntity(
                "idem-hold-1",
                LedgerTransactionType.SPLIT_PAYOUT_HOLD,
                "Payout hold",
                "TX-BEN001",
                Map.of("beneficiaryName", "Funke Adebayo"));
        setId(payoutHoldTx, tx2Id);

        LedgerEntryEntity e1 = new LedgerEntryEntity(
                tx1Id, salaryAcctId, LedgerDirection.CREDIT, 850_000_00L, "NGN");
        LedgerEntryEntity e2 = new LedgerEntryEntity(
                tx2Id, salaryAcctId, LedgerDirection.DEBIT, 50_000_00L, "NGN");
        LedgerEntryEntity e2Credit = new LedgerEntryEntity(
                tx2Id, UUID.randomUUID(), LedgerDirection.CREDIT, 50_000_00L, "NGN");

        ExternalTransferEntity transfer = new ExternalTransferEntity(
                userId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "split-1-item-1",
                "PAYSTACK",
                "058",
                "GTBank",
                "0123456789",
                "Funke Adebayo",
                "Allowance",
                50_000_00L,
                "NGN",
                tx2Id);
        transfer.markSettled("TRF_999", "Settled", UUID.randomUUID());

        when(ledgerAccountRepository.findAllByUserId(userId)).thenReturn(List.of(salaryLedger));
        when(ledgerTransactionRepository.findUserVisibleTransactions(List.of(salaryAcctId)))
                .thenReturn(List.of(depositTx, payoutHoldTx));
        when(ledgerEntryRepository.findAllByTransactionIdIn(List.of(tx1Id, tx2Id)))
                .thenReturn(List.of(e1, e2, e2Credit));
        when(walletRepository.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId))
                .thenReturn(List.of());
        when(beneficiaryRepository.findAllByUserIdAndStatusNotOrderByCreatedAtDesc(
                userId, BeneficiaryStatus.DELETED))
                .thenReturn(List.of());
        when(externalTransferRepository.findAllByUserIdOrderByCreatedAtDesc(userId))
                .thenReturn(List.of(transfer));
        when(userRepository.findById(userId)).thenReturn(Optional.of(
                new UserEntity("paul@paysplit.ng", "h", "Paul", "Adeyemi", UserRole.CUSTOMER, true)));
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.empty());

        TransactionPageResponse page =
                service.listTransactions(userId, "ALL", "ALL", null, null, null, 0, 10);
        assertThat(page.items()).hasSize(2);
        assertThat(page.totalInflowMinor()).isEqualTo(850_000_00L);
        assertThat(page.totalOutflowMinor()).isEqualTo(50_000_00L);
        assertThat(page.netMinor()).isEqualTo(800_000_00L);
        assertThat(page.items().get(1).destinationSubtitle()).contains("****6789");
        assertThat(page.items().get(1).status()).isEqualTo("COMPLETED");

        String csv = new String(
                service.generateStatementCsv(userId, null, null, "ALL"),
                StandardCharsets.UTF_8);
        assertThat(csv).contains("\"'=CMD('calc')\"");
        assertThat(csv).contains("\"850000.00\"");
        assertThat(csv).contains("\"-50000.00\"");
        assertThat(csv).contains("Summary,Net Movement,,,,,,,\"800000.00\"");

        byte[] statementPdf = service.generateStatementPdf(userId, null, null, "ALL");
        assertThat(new String(statementPdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        when(ledgerEntryRepository.existsByTransactionIdAndAccountIdIn(tx1Id, List.of(salaryAcctId)))
                .thenReturn(true);
        when(ledgerTransactionRepository.findById(tx1Id)).thenReturn(Optional.of(depositTx));
        when(ledgerEntryRepository.findAllByTransactionIdOrderByCreatedAtAsc(tx1Id))
                .thenReturn(List.of(e1));

        byte[] receiptPdf = service.generateReceiptPdf(userId, tx1Id);
        assertThat(new String(receiptPdf, 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
    }

    @Test
    void getTransactionReceiptRejectsCrossUserAccess() {
        UUID txId = UUID.randomUUID();
        when(ledgerAccountRepository.findAllByUserId(userId)).thenReturn(List.of());

        assertThatThrownBy(() -> service.getTransactionReceipt(userId, txId))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getStatus())
                        .isEqualTo(HttpStatus.NOT_FOUND));
    }

    private static void setId(Object entity, UUID id) throws Exception {
        Field field = entity.getClass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(entity, id);
    }
}
