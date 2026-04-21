package com.viewer.audit.dto;

import com.viewer.audit.AuditLog;
import com.viewer.audit.AuditMask;

import java.time.Instant;
import java.util.UUID;

public record AuditLogEntry(
    UUID id,
    UUID actorUserId,
    String action,
    String resourceType,
    UUID resourceId,
    String sourceIp,
    String beforeJson,
    String afterJson,
    Instant createdAt
) {
    public static AuditLogEntry from(AuditLog l) {
        return new AuditLogEntry(l.getId(), l.getActorUserId(), l.getAction(),
            l.getResourceType(), l.getResourceId(), l.getSourceIp(),
            AuditMask.mask(l.getBeforeJson()), AuditMask.mask(l.getAfterJson()), l.getCreatedAt());
    }
}
