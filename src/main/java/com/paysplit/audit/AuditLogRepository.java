package com.paysplit.audit;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, UUID> {

    Page<AuditLogEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<AuditLogEntity> findAllByActionContainingIgnoreCaseOrEntityTypeContainingIgnoreCaseOrderByCreatedAtDesc(
            String action, String entityType, Pageable pageable);
}
