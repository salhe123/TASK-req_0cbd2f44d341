package com.viewer.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SessionAuthenticationFilterTest {

    private SessionService sessionService;
    private FilterChain chain;
    private SessionAuthenticationFilter filter;

    @BeforeEach
    void setUp() {
        sessionService = mock(SessionService.class);
        chain = mock(FilterChain.class);
        filter = new SessionAuthenticationFilter(sessionService, new ObjectMapper());
        SecurityContextHolder.clearContext();
    }

    @Test
    void publicPathSkipsAuthentication() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, chain);
        verify(chain).doFilter(req, res);
        verifyNoInteractions(sessionService);
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, chain);
        verify(chain).doFilter(req, res);
    }

    @Test
    void staticResourceIsPublic() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/index.html");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, chain);
        verify(chain).doFilter(req, res);
    }

    @Test
    void missingCookieYieldsUnauthenticated() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/projects");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, chain);
        assertEquals(401, res.getStatus());
        assertTrue(res.getContentAsString().contains(ErrorCodes.UNAUTHENTICATED));
        verifyNoInteractions(chain);
    }

    @Test
    void validSessionAttachesUserAndPassesThrough() throws Exception {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setUsername("alice");
        user.setRole(Role.VIEWER);
        when(sessionService.validateAndTouch("tok")).thenReturn(user);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/projects");
        req.setCookies(new Cookie(SessionService.COOKIE_NAME, "tok"));
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);

        verify(chain).doFilter(req, res);
        assertEquals(user, req.getAttribute(CurrentUser.REQUEST_ATTRIBUTE));
        assertEquals("tok", req.getAttribute(CurrentUser.TOKEN_ATTRIBUTE));
    }

    @Test
    void expiredSessionWritesSessionExpiredEnvelope() throws Exception {
        when(sessionService.validateAndTouch("tok"))
            .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.SESSION_EXPIRED, "Session expired"));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/projects");
        req.setCookies(new Cookie(SessionService.COOKIE_NAME, "tok"));
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);

        assertEquals(401, res.getStatus());
        assertTrue(res.getContentAsString().contains(ErrorCodes.SESSION_EXPIRED));
        verifyNoInteractions(chain);
    }

    @Test
    void isPublicTreatsNonApiPathsAsPublic() {
        assertTrue(SessionAuthenticationFilter.isPublic("/"));
        assertTrue(SessionAuthenticationFilter.isPublic("/assets/logo.png"));
        assertFalse(SessionAuthenticationFilter.isPublic("/api/projects"));
    }
}
