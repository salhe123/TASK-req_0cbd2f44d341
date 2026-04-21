package com.viewer.admin;

import com.viewer.admin.dto.UserRequests;
import com.viewer.admin.dto.UserResponse;
import com.viewer.auth.CurrentUser;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class UserAdminControllerTest {

    private UserAdminService service;
    private UserAdminController controller;
    private User admin;

    @BeforeEach
    void setUp() {
        service = mock(UserAdminService.class);
        controller = new UserAdminController(service);
        admin = new User();
        admin.setId(UUID.randomUUID());
        admin.setUsername("admin");
        admin.setRole(Role.ADMIN);
    }

    @Test
    void getRequiresAuthenticatedActor() {
        MockHttpServletRequest req = new MockHttpServletRequest("DELETE", "/api/admin/users/x");
        ApiException ex = assertThrows(ApiException.class,
            () -> controller.delete(UUID.randomUUID(), req));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void listDelegatesToService() {
        when(service.list()).thenReturn(List.of());
        assertEquals(0, controller.list().size());
    }

    @Test
    void getDelegatesToService() {
        UUID id = UUID.randomUUID();
        controller.get(id);
        verify(service).get(id);
    }

    @Test
    void createReturns201() {
        MockHttpServletRequest req = authed();
        when(service.create(eq(admin), any(), any()))
            .thenReturn(response("bob", "VIEWER"));
        var result = controller.create(
            new UserRequests.Create("bob", "long-password", "VIEWER"), req);
        assertEquals(201, result.getStatusCode().value());
    }

    @Test
    void updateDelegatesToService() {
        MockHttpServletRequest req = authed();
        UUID id = UUID.randomUUID();
        when(service.update(eq(admin), eq(id), any(), any())).thenReturn(response("alice", "ADMIN"));
        UserResponse out = controller.update(id, new UserRequests.Update("alice", "ADMIN", null), req);
        assertEquals("alice", out.username());
    }

    @Test
    void unlockDelegatesToService() {
        MockHttpServletRequest req = authed();
        UUID id = UUID.randomUUID();
        when(service.unlock(eq(admin), eq(id), any())).thenReturn(response("alice", "VIEWER"));
        UserResponse out = controller.unlock(id, req);
        assertEquals("alice", out.username());
    }

    @Test
    void resetPasswordReturns204() {
        MockHttpServletRequest req = authed();
        UUID id = UUID.randomUUID();
        var result = controller.resetPassword(id,
            new UserRequests.PasswordReset("new-password"), req);
        assertEquals(204, result.getStatusCode().value());
        verify(service).resetPassword(eq(admin), eq(id), any(), any());
    }

    @Test
    void deleteReturns204() {
        MockHttpServletRequest req = authed();
        UUID id = UUID.randomUUID();
        assertEquals(204, controller.delete(id, req).getStatusCode().value());
        verify(service).delete(eq(admin), eq(id), any());
    }

    @Test
    void xForwardedForHeaderPropagatesAsSourceIp() {
        // X-Forwarded-For is only honoured behind a trusted proxy — enable it
        // via the system-property fallback (see SourceIp / fix B#5).
        System.setProperty("viewer.trust-forwarded-for", "true");
        try {
            MockHttpServletRequest req = authed();
            req.addHeader("X-Forwarded-For", "203.0.113.7, 10.0.0.1");
            when(service.create(any(), any(), any())).thenReturn(response("bob", "VIEWER"));
            controller.create(new UserRequests.Create("bob", "long-password", "VIEWER"), req);
            verify(service).create(eq(admin), any(), eq("203.0.113.7"));
        } finally {
            System.clearProperty("viewer.trust-forwarded-for");
        }
    }

    private MockHttpServletRequest authed() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/admin/users");
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, admin);
        req.setRemoteAddr("10.0.0.1");
        return req;
    }

    private UserResponse response(String username, String role) {
        return new UserResponse(UUID.randomUUID(), username, role, true, false, null, null, Instant.now());
    }
}
