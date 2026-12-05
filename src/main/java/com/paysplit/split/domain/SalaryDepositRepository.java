package com.paysplit.split.domain;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalaryDepositRepository extends JpaRepository<SalaryDepositEntity, UUID> {

    Optional<SalaryDepositEntity> findByProviderReference(String providerReference);

    Optional<SalaryDepositEntity> findTopByUserIdOrderByReceivedAtDesc(UUID userId);

    List<SalaryDepositEntity> findAllByUserIdAndUnallocatedAmountMinorGreaterThanOrderByReceivedAtAsc(
            UUID userId, long threshold);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM SalaryDepositEntity d WHERE d.id = :id")
    Optional<SalaryDepositEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT d FROM SalaryDepositEntity d
            WHERE d.userId = :userId AND d.unallocatedAmountMinor > 0
            ORDER BY d.receivedAt ASC
            """)
    List<SalaryDepositEntity> findUnallocatedByUserIdForUpdate(@Param("userId") UUID userId);

    @Query("""
            SELECT COALESCE(SUM(d.unallocatedAmountMinor), 0)
            FROM SalaryDepositEntity d
            WHERE d.userId = :userId AND d.unallocatedAmountMinor > 0
            """)
    long sumUnallocatedMinorByUserId(@Param("userId") UUID userId);

    List<SalaryDepositEntity> findAllByOrderByReceivedAtDesc();

    List<SalaryDepositEntity> findAllByUserIdOrderByReceivedAtDesc(UUID userId);

    @Query("SELECT COALESCE(SUM(d.amountMinor), 0) FROM SalaryDepositEntity d")
    long sumAllAmountMinor();

    @Query("SELECT COUNT(DISTINCT d.userId) FROM SalaryDepositEntity d")
    long countDistinctUsersWithDeposits();
}
