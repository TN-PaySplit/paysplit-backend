package com.paysplit.split.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SplitExecutionItemRepository extends JpaRepository<SplitExecutionItemEntity, UUID> {

    List<SplitExecutionItemEntity> findAllByExecutionIdOrderByPrioritySnapshotAscCreatedAtAsc(
            UUID executionId);

    List<SplitExecutionItemEntity> findAllByExecutionIdInOrderByPrioritySnapshotAscCreatedAtAsc(
            Collection<UUID> executionIds);

    interface RuleMonthlyAllocationProjection {
        UUID getSplitRuleId();

        long getAllocatedMinor();
    }

    @Query("""
            SELECT i.splitRuleId AS splitRuleId,
                   COALESCE(SUM(i.allocatedAmountMinor), 0) AS allocatedMinor
            FROM SplitExecutionItemEntity i
            WHERE i.splitRuleId IN :ruleIds
              AND i.createdAt >= :startOfMonth
              AND i.status IN ('COMPLETED', 'PENDING_TRANSFER', 'RETRYING')
            GROUP BY i.splitRuleId
            """)
    List<RuleMonthlyAllocationProjection> sumMonthlyAllocatedByRuleIds(
            @Param("ruleIds") Collection<UUID> ruleIds,
            @Param("startOfMonth") Instant startOfMonth);
}
