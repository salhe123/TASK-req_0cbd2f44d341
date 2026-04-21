package com.viewer.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(AuditAction action, UUID actorUserId, String sourceIp,
                       String resourceType, UUID resourceId,
                       String beforeJson, String afterJson) {
        AuditLog log = new AuditLog();
        log.setAction(action.name());
        log.setActorUserId(actorUserId);
        log.setSourceIp(sourceIp);
        log.setResourceType(resourceType);
        log.setResourceId(resourceId);
        log.setBeforeJson(beforeJson);
        log.setAfterJson(afterJson);
        repository.save(log);
    }

    public void record(AuditAction action, UUID actorUserId, String sourceIp) {
        record(action, actorUserId, sourceIp, null, null, null, null);
    }
}
