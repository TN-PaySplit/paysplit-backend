package com.paysplit.ledger.domain;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerAccountRepository extends JpaRepository<LedgerAccountEntity, UUID> {

    Optional<LedgerAccountEntity> findByUserIdIsNullAndAccountTypeAndCurrencyCode(
            LedgerAccountType accountType, String currencyCode);

    Optional<LedgerAccountEntity> findByUserIdAndAccountTypeAndCurrencyCode(
            UUID userId, LedgerAccountType accountType, String currencyCode);

    Optional<LedgerAccountEntity> findByReferenceIdAndAccountType(
            UUID referenceId, LedgerAccountType accountType);

    List<LedgerAccountEntity> findAllByUserId(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM LedgerAccountEntity a WHERE a.id IN :ids ORDER BY a.id ASC")
    List<LedgerAccountEntity> findAllByIdInOrderByIdForUpdate(@Param("ids") List<UUID> ids);
}
