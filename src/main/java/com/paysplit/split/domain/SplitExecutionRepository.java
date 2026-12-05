package com.paysplit.split.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SplitExecutionRepository extends JpaRepository<SplitExecutionEntity, UUID> {

    Optional<SplitExecutionEntity> findByIdempotencyKey(String idempotencyKey);

    Optional<SplitExecutionEntity> findByIdAndUserId(UUID id, UUID userId);

    Page<SplitExecutionEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Page<SplitExecutionEntity> findAllByUserIdAndStatusOrderByCreatedAtDesc(
            UUID userId, SplitExecutionStatus status, Pageable pageable);

    List<SplitExecutionEntity> findAllByStatusInAndUpdatedAtBefore(
            Collection<SplitExecutionStatus> statuses, Instant updatedBefore);

    @Query("""
            SELECT COALESCE(SUM(e.totalAllocatedMinor), 0)
            FROM SplitExecutionEntity e
            WHERE e.userId = :userId
              AND e.createdAt >= :fromInclusive
              AND e.createdAt < :toExclusive
            """)
    long sumAllocatedMinorForUserBetween(
            @Param("userId") UUID userId,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive);

    long countByUserIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            UUID userId, Instant fromInclusive, Instant toExclusive);

    List<SplitExecutionEntity> findAllBySalaryDepositIdIn(Collection<UUID> depositIds);
}
