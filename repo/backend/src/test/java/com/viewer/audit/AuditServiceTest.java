package com.viewer.audit;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AuditServiceTest {

    @Test
    void recordPersistsAllFields() {
        AuditLogRepository repo = mock(AuditLogRepository.class);
        AuditService service = new AuditService(repo);
        UUID actor = UUID.randomUUID();
        UUID resource = UUID.randomUUID();

        service.record(AuditAction.PROJECT_CREATED, actor, "10.0.0.5",
            "Project", resource, "{\"a\":1}", "{\"a\":2}");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repo).save(captor.capture());
        AuditLog saved = captor.getValue();
        assertEquals("PROJECT_CREATED", saved.getAction());
        assertEquals(actor, saved.getActorUserId());
        assertEquals("10.0.0.5", saved.getSourceIp());
        assertEquals("Project", saved.getResourceType());
        assertEquals(resource, saved.getResourceId());
        assertEquals("{\"a\":1}", saved.getBeforeJson());
        assertEquals("{\"a\":2}", saved.getAfterJson());
        assertNotNull(saved.getCreatedAt());
    }

    @Test
    void shortFormOmitsResourceAndPayload() {
        AuditLogRepository repo = mock(AuditLogRepository.class);
        AuditService service = new AuditService(repo);
        UUID actor = UUID.randomUUID();

        service.record(AuditAction.USER_LOGIN, actor, "127.0.0.1");

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(repo).save(captor.capture());
        AuditLog saved = captor.getValue();
        assertEquals("USER_LOGIN", saved.getAction());
        assertEquals(actor, saved.getActorUserId());
    }
}
