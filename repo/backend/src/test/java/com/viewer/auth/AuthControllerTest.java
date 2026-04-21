package com.viewer.auth;

import com.viewer.common.ApiException;
import com.viewer.config.AuthProperties;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AuthControllerTest {

    private AuthService authService;
    private AuthProperties properties;
    private AuthController controller;

    private User user;

    @BeforeEach
    void setUp() {
        authService = mock(AuthService.class);
        properties = new AuthProperties();
        controller = new AuthController(authService, properties);

        user = new User();
        user.setId(UUID.randomUUID());
        user.setUsername("alice");
        user.setRole(Role.ADMIN);
    }

    @Test
    void loginReturnsSessionPayloadAndSetsCookie() {
        Session issued = new Session();
        issued.setId(UUID.randomUUID());
        issued.setUserId(user.getId());
        issued.setExpiresAt(Instant.parse("2026-04-20T13:00:00Z"));
        when(authService.login(eq("alice"), eq("pw"), anyString()))
            .thenReturn(new AuthService.LoginResult(user, new SessionService.IssuedSession(issued, "opaque-token")));

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
        req.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse res = new MockHttpServletResponse();

        ResponseEntity<Map<String, Object>> response = controller.login(
            new AuthController.LoginRequest("alice", "pw"), req, res);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("alice", response.getBody().get("username"));
        assertEquals("ADMIN", response.getBody().get("role"));
        assertEquals(user.getId().toString(), response.getBody().get("userId"));

        String cookie = res.getHeader("Set-Cookie");
        assertNotNull(cookie);
        assertTrue(cookie.contains("VIEWER_SESSION=opaque-token"));
        assertTrue(cookie.contains("HttpOnly"));
        assertTrue(cookie.contains("SameSite=Strict"));
    }

    @Test
    void logoutClearsCookieAndCallsService() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/logout");
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, user);
        req.setAttribute(CurrentUser.TOKEN_ATTRIBUTE, "opaque-token");
        MockHttpServletResponse res = new MockHttpServletResponse();

        ResponseEntity<Map<String, String>> response = controller.logout(req, res);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("ok", response.getBody().get("status"));
        verify(authService).logout(eq(user), eq("opaque-token"), anyString());

        String cookie = res.getHeader("Set-Cookie");
        assertNotNull(cookie);
        assertTrue(cookie.contains("Max-Age=0"));
    }

    @Test
    void sessionReturnsPayloadWhenAuthenticated() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/auth/session");
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, user);

        ResponseEntity<Map<String, Object>> response = controller.session(req);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("alice", response.getBody().get("username"));
        assertNotNull(response.getBody().get("sessionExpiresAt"));
    }

    @Test
    void sessionRejectsWhenUnauthenticated() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/auth/session");
        ApiException ex = assertThrows(ApiException.class, () -> controller.session(req));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void changePasswordRoutesToService() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/change-password");
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, user);
        controller.changePassword(new AuthController.ChangePasswordRequest("old", "longer-password"), req);
        verify(authService).changePassword(eq(user), eq("old"), eq("longer-password"), anyString());
    }

    @Test
    void changePasswordRejectsWhenUnauthenticated() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/change-password");
        ApiException ex = assertThrows(ApiException.class,
            () -> controller.changePassword(new AuthController.ChangePasswordRequest("old", "longer"), req));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void xForwardedForHeaderWinsOverRemoteAddr() {
        // X-Forwarded-For is opt-in via VIEWER_TRUST_FORWARDED_FOR (fix B#5).
        // Unit tests use the system-property fallback so they don't have to
        // mutate the process environment.
        System.setProperty("viewer.trust-forwarded-for", "true");
        try {
            Session issued = new Session();
            issued.setId(UUID.randomUUID());
            issued.setExpiresAt(Instant.now());
            when(authService.login(anyString(), anyString(), anyString()))
                .thenReturn(new AuthService.LoginResult(user, new SessionService.IssuedSession(issued, "tok")));

            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
            req.setRemoteAddr("10.0.0.1");
            req.addHeader("X-Forwarded-For", "203.0.113.7, 10.0.0.1");

            controller.login(new AuthController.LoginRequest("alice", "pw"), req, new MockHttpServletResponse());

            verify(authService).login(eq("alice"), eq("pw"), eq("203.0.113.7"));
        } finally {
            System.clearProperty("viewer.trust-forwarded-for");
        }
    }
}
