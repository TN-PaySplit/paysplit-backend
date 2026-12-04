package com.paysplit.ledger.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.common.web.ApiException;
import com.paysplit.ledger.application.LedgerService.LedgerEntryLine;
import com.paysplit.ledger.application.LedgerService.PostTransactionCommand;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.ledger.domain.LedgerDirection;
import com.paysplit.ledger.domain.LedgerEntryRepository;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionRepository;
import com.paysplit.ledger.domain.LedgerTransactionType;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class LedgerServiceTest {

    private LedgerAccountRepository accountRepository;
    private LedgerTransactionRepository transactionRepository;
    private LedgerEntryRepository entryRepository;
    private LedgerService service;

    @BeforeEach
    void setUp() {
        accountRepository = mock(LedgerAccountRepository.class);
        transactionRepository = mock(LedgerTransactionRepository.class);
        entryRepository = mock(LedgerEntryRepository.class);
        service = new LedgerService(accountRepository, transactionRepository, entryRepository);
    }

    @Test
    void postBalancedTransactionRejectsUnbalancedEntries() {
        UUID a1 = UUID.randomUUID();
        UUID a2 = UUID.randomUUID();

        PostTransactionCommand unbalanced = new PostTransactionCommand(
                "idem-1",
                LedgerTransactionType.WALLET_MOVE_TO_SALARY,
                "Test move",
                "NGN",
                Map.of(),
                List.of(
                        new LedgerEntryLine(a1, LedgerDirection.DEBIT, 50000L),
                        new LedgerEntryLine(a2, LedgerDirection.CREDIT, 40000L)));

        assertThatThrownBy(() -> service.postBalancedTransaction(unbalanced))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("balance");
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void postBalancedTransactionReturnsExistingOnDuplicateIdempotencyKey() throws Exception {
        LedgerTransactionEntity existing = new LedgerTransactionEntity(
                "idem-dup",
                LedgerTransactionType.WALLET_MOVE_TO_SALARY,
                "Duplicate",
                "TX-EXISTING",
                Map.of());
        setId(existing, UUID.randomUUID());

        when(transactionRepository.findByIdempotencyKey("idem-dup"))
                .thenReturn(Optional.of(existing));

        LedgerTransactionEntity result = service.postBalancedTransaction(
                new PostTransactionCommand(
                        "idem-dup",
                        LedgerTransactionType.WALLET_MOVE_TO_SALARY,
                        "Duplicate",
                        "NGN",
                        Map.of(),
                        List.of()));

        assertThat(result.getId()).isEqualTo(existing.getId());
        verify(accountRepository, never()).findAllByIdInOrderByIdForUpdate(anyList());
    }

    @Test
    void postBalancedTransactionLocksAccountsSortedAndRejectsOverdraft() throws Exception {
        UUID lowId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID highId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
        UUID userId = UUID.randomUUID();

        LedgerAccountEntity walletAccount = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_WALLET, null, "NGN", false);
        setId(walletAccount, highId);

        LedgerAccountEntity salaryAccount = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_SALARY, null, "NGN", false);
        setId(salaryAccount, lowId);

        when(transactionRepository.findByIdempotencyKey("idem-overdraft"))
                .thenReturn(Optional.empty());
        when(accountRepository.findAllByIdInOrderByIdForUpdate(List.of(lowId, highId)))
                .thenReturn(List.of(salaryAccount, walletAccount));
        when(entryRepository.deriveBalanceMinor(highId)).thenReturn(1000L);
        when(entryRepository.deriveBalanceMinor(lowId)).thenReturn(0L);

        PostTransactionCommand overdraft = new PostTransactionCommand(
                "idem-overdraft",
                LedgerTransactionType.WALLET_MOVE_TO_SALARY,
                "Overdraft",
                "NGN",
                Map.of(),
                List.of(
                        new LedgerEntryLine(highId, LedgerDirection.DEBIT, 5000L),
                        new LedgerEntryLine(lowId, LedgerDirection.CREDIT, 5000L)));

        assertThatThrownBy(() -> service.postBalancedTransaction(overdraft))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Insufficient balance");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UUID>> idsCaptor = ArgumentCaptor.forClass(List.class);
        verify(accountRepository).findAllByIdInOrderByIdForUpdate(idsCaptor.capture());
        assertThat(idsCaptor.getValue()).containsExactly(lowId, highId);
    }

    @Test
    void postBalancedTransactionCommitsWhenSufficientFunds() throws Exception {
        UUID fromId = UUID.randomUUID();
        UUID toId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();

        LedgerAccountEntity fromAccount = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_WALLET, null, "NGN", false);
        setId(fromAccount, fromId);
        LedgerAccountEntity toAccount = new LedgerAccountEntity(
                userId, LedgerAccountType.USER_SALARY, null, "NGN", false);
        setId(toAccount, toId);

        when(transactionRepository.findByIdempotencyKey("idem-ok"))
                .thenReturn(Optional.empty());
        when(accountRepository.findAllByIdInOrderByIdForUpdate(anyList()))
                .thenReturn(List.of(fromAccount, toAccount));
        when(entryRepository.deriveBalanceMinor(fromId)).thenReturn(10000L);
        when(entryRepository.deriveBalanceMinor(toId)).thenReturn(5000L);
        when(transactionRepository.save(any(LedgerTransactionEntity.class))).thenAnswer(inv -> {
            LedgerTransactionEntity saved = inv.getArgument(0);
            setId(saved, UUID.randomUUID());
            return saved;
        });

        LedgerTransactionEntity saved = service.postBalancedTransaction(
                new PostTransactionCommand(
                        "idem-ok",
                        LedgerTransactionType.WALLET_MOVE_TO_SALARY,
                        "Move back",
                        "NGN",
                        Map.of(),
                        List.of(
                                new LedgerEntryLine(fromId, LedgerDirection.DEBIT, 4000L),
                                new LedgerEntryLine(toId, LedgerDirection.CREDIT, 4000L))));

        assertThat(saved.getReferenceCode()).startsWith("TX-");
        verify(entryRepository).saveAll(anyList());
    }

    private static void setId(Object target, UUID id) throws Exception {
        Field idField = target.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(target, id);
    }
}
