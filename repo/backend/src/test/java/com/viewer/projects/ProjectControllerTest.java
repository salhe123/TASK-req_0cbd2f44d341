package com.viewer.projects;

import com.viewer.auth.CurrentUser;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.projects.dto.AssignmentResponse;
import com.viewer.projects.dto.ProjectRequests;
import com.viewer.projects.dto.ProjectResponse;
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

class ProjectControllerTest {

    private ProjectService service;
    private ProjectController controller;
    private User admin;

    @BeforeEach
    void setUp() {
        service = mock(ProjectService.class);
        controller = new ProjectController(service);
        admin = new User();
        admin.setId(UUID.randomUUID());
        admin.setUsername("admin");
        admin.setRole(Role.ADMIN);
    }

    @Test
    void getRequiresAuthenticatedUser() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/projects/" + UUID.randomUUID());
        ApiException ex = assertThrows(ApiException.class, () -> controller.get(UUID.randomUUID(), req));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void listDelegatesToService() {
        MockHttpServletRequest req = authed();
        when(service.list(admin)).thenReturn(List.of());
        assertEquals(0, controller.list(req).size());
        verify(service).list(admin);
    }

    @Test
    void createReturnsCreatedStatus() {
        MockHttpServletRequest req = authed();
        when(service.create(eq(admin), any(), any()))
            .thenReturn(new ProjectResponse(UUID.randomUUID(), "X", "", "FEET_INCHES", 365, true, Instant.now(), admin.getId()));
        var response = controller.create(
            new ProjectRequests.Create("X", null, null, null, null), req);
        assertEquals(201, response.getStatusCode().value());
    }

    @Test
    void assignReturnsCreated() {
        MockHttpServletRequest req = authed();
        UUID userId = UUID.randomUUID();
        UUID projectId = UUID.randomUUID();
        when(service.assign(eq(admin), eq(projectId), eq(userId), any()))
            .thenReturn(new AssignmentResponse(projectId, userId, "bob", "VIEWER"));
        var response = controller.assign(projectId,
            new ProjectRequests.AssignmentCreate(userId.toString()), req);
        assertEquals(201, response.getStatusCode().value());
    }

    @Test
    void assignRejectsMalformedUserId() {
        MockHttpServletRequest req = authed();
        ApiException ex = assertThrows(ApiException.class,
            () -> controller.assign(UUID.randomUUID(),
                new ProjectRequests.AssignmentCreate("not-a-uuid"), req));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void deleteReturnsNoContent() {
        MockHttpServletRequest req = authed();
        UUID id = UUID.randomUUID();
        assertEquals(204, controller.delete(id, req).getStatusCode().value());
        verify(service).delete(eq(admin), eq(id), any());
    }

    @Test
    void unassignReturnsNoContent() {
        MockHttpServletRequest req = authed();
        UUID projectId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        assertEquals(204, controller.unassign(projectId, userId, req).getStatusCode().value());
        verify(service).unassign(eq(admin), eq(projectId), eq(userId), any());
    }

    @Test
    void xForwardedForHeaderPropagatesAsSourceIp() {
        // X-Forwarded-For is only honoured behind a trusted proxy — enable it
        // via the system-property fallback so the controller reads the header
        // rather than the TCP peer (see SourceIp / fix B#5).
        System.setProperty("viewer.trust-forwarded-for", "true");
        try {
            MockHttpServletRequest req = authed();
            req.addHeader("X-Forwarded-For", "203.0.113.7, 10.0.0.1");
            when(service.create(any(), any(), any()))
                .thenReturn(new ProjectResponse(UUID.randomUUID(), "X", "", "FEET_INCHES", 365, true, Instant.now(), admin.getId()));
            controller.create(new ProjectRequests.Create("X", null, null, null, null), req);
            verify(service).create(eq(admin), any(), eq("203.0.113.7"));
        } finally {
            System.clearProperty("viewer.trust-forwarded-for");
        }
    }

    private MockHttpServletRequest authed() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/projects");
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, admin);
        req.setRemoteAddr("10.0.0.1");
        return req;
    }
}
