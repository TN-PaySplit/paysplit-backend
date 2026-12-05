package com.paysplit.ledger.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerTransactionRepository extends JpaRepository<LedgerTransactionEntity, UUID> {

    Optional<LedgerTransactionEntity> findByIdempotencyKey(String idempotencyKey);

    @Query("""
            SELECT DISTINCT t FROM LedgerTransactionEntity t
            JOIN LedgerEntryEntity e ON e.transactionId = t.id
            WHERE e.accountId IN :accountIds
              AND t.transactionType <> com.paysplit.ledger.domain.LedgerTransactionType.SPLIT_PAYOUT_SETTLED
            ORDER BY t.createdAt DESC
            """)
    List<LedgerTransactionEntity> findUserVisibleTransactions(
            @Param("accountIds") Collection<UUID> accountIds);

    @Query("""
            SELECT t FROM LedgerTransactionEntity t
            WHERE t.transactionType <> com.paysplit.ledger.domain.LedgerTransactionType.SPLIT_PAYOUT_SETTLED
            ORDER BY t.createdAt DESC
            """)
    List<LedgerTransactionEntity> findAllVisibleTransactions();
}
