package com.viewer.revisions;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.revisions.dto.CompareResponse;
import com.viewer.revisions.dto.RevisionResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RevisionControllerTest {

    private RevisionService service;
    private RevisionController controller;
    private User admin;

    @BeforeEach
    void setUp() {
        service = mock(RevisionService.class);
        controller = new RevisionController(service);
        admin = new User();
        admin.setId(UUID.randomUUID());
        admin.setRole(Role.ADMIN);
        admin.setUsername("admin");
    }

    @Test
    void listDelegates() {
        MockHttpServletRequest req = authed();
        when(service.list(any(), any())).thenReturn(List.of());
        assertEquals(0, controller.list(UUID.randomUUID(), req).size());
    }

    @Test
    void unauthenticatedGetIsRejected() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        ApiException ex = assertThrows(ApiException.class,
            () -> controller.list(UUID.randomUUID(), req));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void compareDelegatesToService() {
        MockHttpServletRequest req = authed();
        UUID drawingId = UUID.randomUUID();
        UUID left = UUID.randomUUID();
        UUID right = UUID.randomUUID();
        when(service.compare(eq(admin), eq(drawingId), eq(left), eq(right), any()))
            .thenReturn(new CompareResponse(drawingId,
                sample(left, "ACTIVE"), sample(right, "PINNED")));
        CompareResponse out = controller.compare(drawingId, left, right, req);
        assertEquals(drawingId, out.drawingId());
    }

    @Test
    void pinUnpinAndSoftDeleteDelegate() {
        MockHttpServletRequest req = authed();
        UUID drawingId = UUID.randomUUID();
        UUID revisionId = UUID.randomUUID();
        when(service.pin(eq(admin), eq(drawingId), eq(revisionId), any()))
            .thenReturn(sample(revisionId, "PINNED"));
        when(service.unpin(eq(admin), eq(drawingId), eq(revisionId), any()))
            .thenReturn(sample(revisionId, "ACTIVE"));
        when(service.softDelete(eq(admin), eq(drawingId), eq(revisionId), any()))
            .thenReturn(sample(revisionId, "SOFT_DELETED"));

        assertEquals("PINNED", controller.pin(drawingId, revisionId, req).status());
        assertEquals("ACTIVE", controller.unpin(drawingId, revisionId, req).status());
        assertEquals("SOFT_DELETED", controller.softDelete(drawingId, revisionId, req).status());
    }

    private MockHttpServletRequest authed() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, admin);
        req.setRemoteAddr("10.0.0.1");
        return req;
    }

    private RevisionResponse sample(UUID id, String status) {
        return new RevisionResponse(id, UUID.randomUUID(), 1, "sha",
            Instant.now(), "04/21/2026", admin.getId(), status,
            "/file", "/thumbnail", null);
    }
}
