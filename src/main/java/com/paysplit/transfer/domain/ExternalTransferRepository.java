package com.paysplit.transfer.domain;

import com.paysplit.account.domain.TransferStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExternalTransferRepository extends JpaRepository<ExternalTransferEntity, UUID> {

    Optional<ExternalTransferEntity> findByIdempotencyKey(String idempotencyKey);

    Optional<ExternalTransferEntity> findByProviderReference(String providerReference);

    List<ExternalTransferEntity> findAllByExecutionIdOrderByCreatedAtAsc(UUID executionId);

    List<ExternalTransferEntity> findAllByUserIdOrderByCreatedAtDesc(UUID userId);

    List<ExternalTransferEntity> findAllByExecutionIdAndStatusOrderByCreatedAtAsc(
            UUID executionId, TransferStatus status);

    List<ExternalTransferEntity> findAllByStatusInAndUpdatedAtBefore(
            Collection<TransferStatus> statuses, Instant updatedBefore);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM ExternalTransferEntity t WHERE t.id = :id")
    Optional<ExternalTransferEntity> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM ExternalTransferEntity t WHERE t.idempotencyKey = :idempotencyKey")
    Optional<ExternalTransferEntity> findByIdempotencyKeyForUpdate(
            @Param("idempotencyKey") String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM ExternalTransferEntity t WHERE t.providerReference = :providerReference")
    Optional<ExternalTransferEntity> findByProviderReferenceForUpdate(
            @Param("providerReference") String providerReference);

    long countByStatusIn(Collection<TransferStatus> statuses);

    List<ExternalTransferEntity> findAllByOrderByCreatedAtDesc();
}
