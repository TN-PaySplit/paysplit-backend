package com.paysplit.audit;

import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(
            UUID actorId,
            String actorRole,
            String action,
            String entityType,
            String entityId,
            Map<String, Object> metadata,
            String ipAddress,
            String userAgent) {
        String safeUserAgent = userAgent != null && userAgent.length() > 512
                ? userAgent.substring(0, 512)
                : userAgent;
        AuditLogEntity entry = new AuditLogEntity(
                actorId, actorRole, action, entityType, entityId, metadata, ipAddress, safeUserAgent);
        auditLogRepository.save(entry);
    }
}
