package com.paysplit.destination.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletRepository extends JpaRepository<WalletEntity, UUID> {

    List<WalletEntity> findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(UUID userId);

    Optional<WalletEntity> findByIdAndUserIdAndArchivedFalse(UUID id, UUID userId);

    boolean existsByUserIdAndNameIgnoreCaseAndArchivedFalse(UUID userId, String name);

    boolean existsByUserIdAndNameIgnoreCaseAndArchivedFalseAndIdNot(
            UUID userId, String name, UUID id);
}
