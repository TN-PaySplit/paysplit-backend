package com.paysplit.admin.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminTestPayInRepository extends JpaRepository<AdminTestPayInEntity, UUID> {

    Optional<AdminTestPayInEntity> findByIdempotencyKey(String idempotencyKey);

    Page<AdminTestPayInEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);
}
