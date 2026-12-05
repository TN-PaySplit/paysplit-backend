package com.paysplit.split.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SplitRuleRepository extends JpaRepository<SplitRuleEntity, UUID> {

    List<SplitRuleEntity> findAllByUserIdAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
            UUID userId);

    List<SplitRuleEntity> findAllByUserIdAndStatusAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
            UUID userId, SplitRuleStatus status);

    Optional<SplitRuleEntity> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    Optional<SplitRuleEntity> findByUserIdAndDestinationTypeAndDestinationIdAndDeletedAtIsNull(
            UUID userId, SplitDestinationType destinationType, UUID destinationId);
}
