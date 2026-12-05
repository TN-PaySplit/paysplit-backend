package com.paysplit.ledger.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntryEntity, UUID> {

    @Query("SELECT COALESCE(SUM(CASE WHEN e.direction = "
            + "com.paysplit.ledger.domain.LedgerDirection.CREDIT THEN e.amountMinor "
            + "ELSE -e.amountMinor END), 0L) "
            + "FROM LedgerEntryEntity e WHERE e.accountId = :accountId")
    long deriveBalanceMinor(@Param("accountId") UUID accountId);

    @Query("SELECT COALESCE(SUM(e.amountMinor), 0L) "
            + "FROM LedgerEntryEntity e WHERE e.accountId = :accountId "
            + "AND e.direction = com.paysplit.ledger.domain.LedgerDirection.CREDIT")
    long sumCreditsMinor(@Param("accountId") UUID accountId);

    @Query("SELECT COALESCE(SUM(e.amountMinor), 0L) "
            + "FROM LedgerEntryEntity e WHERE e.accountId = :accountId "
            + "AND e.direction = com.paysplit.ledger.domain.LedgerDirection.DEBIT")
    long sumDebitsMinor(@Param("accountId") UUID accountId);

    @Query("SELECT e.accountId AS accountId, COALESCE(SUM(CASE WHEN e.direction = "
            + "com.paysplit.ledger.domain.LedgerDirection.CREDIT THEN e.amountMinor "
            + "ELSE -e.amountMinor END), 0L) AS balanceMinor "
            + "FROM LedgerEntryEntity e WHERE e.accountId IN :accountIds GROUP BY e.accountId")
    List<AccountBalanceProjection> deriveBalancesByAccountIds(
            @Param("accountIds") Collection<UUID> accountIds);

    @Query("SELECT e.id AS entryId, e.accountId AS accountId, e.direction AS direction, "
            + "e.amountMinor AS amountMinor, e.currencyCode AS currencyCode, "
            + "t.referenceCode AS referenceCode, t.transactionType AS transactionType, "
            + "t.description AS description, e.createdAt AS createdAt "
            + "FROM LedgerEntryEntity e JOIN LedgerTransactionEntity t ON e.transactionId = t.id "
            + "WHERE e.accountId IN :accountIds "
            + "AND (:search = '' OR LOWER(t.referenceCode) LIKE CONCAT('%', :search, '%') "
            + "OR LOWER(t.description) LIKE CONCAT('%', :search, '%')) "
            + "ORDER BY e.createdAt DESC")
    Page<LedgerActivityProjection> findActivity(
            @Param("accountIds") Collection<UUID> accountIds,
            @Param("search") String search,
            Pageable pageable);

    @Query("SELECT e.id AS entryId, e.accountId AS accountId, e.direction AS direction, "
            + "e.amountMinor AS amountMinor, e.currencyCode AS currencyCode, "
            + "t.referenceCode AS referenceCode, t.transactionType AS transactionType, "
            + "t.description AS description, e.createdAt AS createdAt "
            + "FROM LedgerEntryEntity e JOIN LedgerTransactionEntity t ON e.transactionId = t.id "
            + "WHERE e.accountId IN :accountIds "
            + "AND e.direction = :direction "
            + "AND (:search = '' OR LOWER(t.referenceCode) LIKE CONCAT('%', :search, '%') "
            + "OR LOWER(t.description) LIKE CONCAT('%', :search, '%')) "
            + "ORDER BY e.createdAt DESC")
    Page<LedgerActivityProjection> findActivityByDirection(
            @Param("accountIds") Collection<UUID> accountIds,
            @Param("direction") LedgerDirection direction,
            @Param("search") String search,
            Pageable pageable);

    boolean existsByAccountId(UUID accountId);

    boolean existsByTransactionIdAndAccountIdIn(UUID transactionId, Collection<UUID> accountIds);

    List<LedgerEntryEntity> findAllByTransactionIdIn(Collection<UUID> transactionIds);

    List<LedgerEntryEntity> findAllByTransactionIdOrderByCreatedAtAsc(UUID transactionId);

    interface AccountBalanceProjection {
        UUID getAccountId();

        long getBalanceMinor();
    }

    interface LedgerActivityProjection {
        UUID getEntryId();

        UUID getAccountId();

        LedgerDirection getDirection();

        long getAmountMinor();

        String getCurrencyCode();

        String getReferenceCode();

        LedgerTransactionType getTransactionType();

        String getDescription();

        Instant getCreatedAt();
    }
}
