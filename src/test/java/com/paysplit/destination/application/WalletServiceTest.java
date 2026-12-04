package com.paysplit.destination.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.api.DestinationDtos.CreateWalletRequest;
import com.paysplit.destination.api.DestinationDtos.MoveToSalaryRequest;
import com.paysplit.destination.api.DestinationDtos.MoveToSalaryResponse;
import com.paysplit.destination.api.DestinationDtos.WalletSummaryResponse;
import com.paysplit.destination.domain.WalletCategory;
import com.paysplit.destination.domain.WalletEntity;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.application.LedgerService.PostTransactionCommand;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.ledger.domain.LedgerEntryRepository;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionType;
import java.lang.reflect.Field;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WalletServiceTest {

    private WalletRepository walletRepository;
    private UserRepository userRepository;
    private SalaryAccountRepository salaryAccountRepository;
    private LedgerService ledgerService;
    private WalletService service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        walletRepository = mock(WalletRepository.class);
        userRepository = mock(UserRepository.class);
        salaryAccountRepository = mock(SalaryAccountRepository.class);
        ledgerService = mock(LedgerService.class);
        LedgerEntryRepository ledgerEntryRepository = mock(LedgerEntryRepository.class);
        AuditLogService auditLogService = mock(AuditLogService.class);

        service = new WalletService(
                walletRepository,
                userRepository,
                salaryAccountRepository,
                ledgerService,
                ledgerEntryRepository,
                auditLogService);
        userId = UUID.randomUUID();
    }

    @Test
    void createWalletCreatesWalletAndLedgerAccount() throws Exception {
        UserEntity user = new UserEntity(
                "ada@paysplit.ng", "hash", "Ada", "Okafor", UserRole.CUSTOMER, true);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(walletRepository.existsByUserIdAndNameIgnoreCaseAndArchivedFalse(userId, "Emergency"))
                .thenReturn(false);

        UUID ledgerId = UUID.randomUUID();
        LedgerAccountEntity walletLedger = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_WALLET, null, "NGN", false);
        setId(walletLedger, ledgerId);
        when(ledgerService.createWalletAccount(userId, "NGN")).thenReturn(walletLedger);

        UUID walletId = UUID.randomUUID();
        when(walletRepository.save(any(WalletEntity.class))).thenAnswer(inv -> {
            WalletEntity w = inv.getArgument(0);
            setId(w, walletId);
            return w;
        });

        WalletSummaryResponse res = service.createWallet(
                userId,
                new CreateWalletRequest("Emergency", WalletCategory.EMERGENCY, "#2689D4", 150_000_00L),
                "127.0.0.1",
                "JUnit");

        assertThat(res.id()).isEqualTo(walletId);
        assertThat(res.balanceMinor()).isZero();
        assertThat(res.progressPercent()).isZero();
        verify(ledgerService).attachReferenceId(ledgerId, walletId);
    }

    @Test
    void deleteWalletRejectsWhenBalanceIsPositive() throws Exception {
        UUID walletId = UUID.randomUUID();
        UUID ledgerId = UUID.randomUUID();
        WalletEntity wallet = new WalletEntity(
                userId, "Rent", WalletCategory.RENT, "#2689D4", null, ledgerId);
        setId(wallet, walletId);

        when(walletRepository.findByIdAndUserIdAndArchivedFalse(walletId, userId))
                .thenReturn(Optional.of(wallet));
        when(ledgerService.deriveBalanceMinor(ledgerId)).thenReturn(50000L);

        assertThatThrownBy(() -> service.deleteWallet(userId, walletId, "127.0.0.1", "JUnit"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Move wallet funds back");
    }

    @Test
    void moveToSalaryPostsBalancedLedgerTransaction() throws Exception {
        UUID walletId = UUID.randomUUID();
        UUID walletLedgerId = UUID.randomUUID();
        UUID salaryEntityId = UUID.randomUUID();
        UUID salaryLedgerId = UUID.randomUUID();

        WalletEntity wallet = new WalletEntity(
                userId, "Emergency", WalletCategory.EMERGENCY, "#2689D4", null, walletLedgerId);
        setId(wallet, walletId);

        SalaryAccountEntity salaryAccount = new SalaryAccountEntity(
                userId,
                "PAYSTACK",
                "CUS_1",
                "DVA_1",
                "Wema Bank",
                "9000000001",
                "ADA OKAFOR",
                "NGN",
                SalaryAccountStatus.ACTIVE);
        setId(salaryAccount, salaryEntityId);

        LedgerAccountEntity salaryLedger = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_SALARY, salaryEntityId, "NGN", false);
        setId(salaryLedger, salaryLedgerId);

        LedgerTransactionEntity posted = new LedgerTransactionEntity(
                "move", LedgerTransactionType.WALLET_MOVE_TO_SALARY, "Move", "TX-123", Map.of());
        setId(posted, UUID.randomUUID());

        when(walletRepository.findByIdAndUserIdAndArchivedFalse(walletId, userId))
                .thenReturn(Optional.of(wallet));
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.of(salaryAccount));
        when(ledgerService.getOrCreateUserSalaryAccount(userId, salaryEntityId, "NGN"))
                .thenReturn(salaryLedger);
        when(ledgerService.postBalancedTransaction(any(PostTransactionCommand.class)))
                .thenReturn(posted);
        when(ledgerService.deriveBalanceMinor(walletLedgerId)).thenReturn(150_00L);
        when(ledgerService.deriveBalanceMinor(salaryLedgerId)).thenReturn(50_00L);

        MoveToSalaryResponse res = service.moveToSalary(
                userId,
                walletId,
                new MoveToSalaryRequest(50_00L, "key-1", null),
                "127.0.0.1",
                "JUnit");

        assertThat(res.referenceCode()).isEqualTo("TX-123");
        assertThat(res.walletBalanceMinor()).isEqualTo(150_00L);
        assertThat(res.salaryBalanceMinor()).isEqualTo(50_00L);
    }

    private static void setId(Object target, UUID id) throws Exception {
        Field idField = target.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(target, id);
    }
}
