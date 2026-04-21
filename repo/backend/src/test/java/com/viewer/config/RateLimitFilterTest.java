package com.viewer.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.auth.CurrentUser;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RateLimitFilterTest {

    private AuthProperties properties;
    private MutableClock clock;
    private RateLimitFilter filter;
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        properties = new AuthProperties();
        clock = new MutableClock(Instant.parse("2026-04-20T12:00:00Z"));
        filter = new RateLimitFilter(properties, clock, new ObjectMapper());
        chain = mock(FilterChain.class);
    }

    @Test
    void one20RequestsPassAnd121stReturns429() throws Exception {
        User user = authenticatedUser();
        int limit = properties.getRateLimit().getRequestsPerMinute();

        for (int i = 1; i <= limit; i++) {
            HttpServletRequest req = newRequestFor(user);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertEquals(200, res.getStatus(), "request #" + i + " should pass");
        }
        verify(chain, times(limit)).doFilter(any(), any());

        // 121st request within the same rolling window → 429
        HttpServletRequest over = newRequestFor(user);
        MockHttpServletResponse overResponse = new MockHttpServletResponse();
        filter.doFilter(over, overResponse, chain);
        assertEquals(429, overResponse.getStatus());
        assertNotNull(overResponse.getHeader("Retry-After"));
        assertTrue(overResponse.getContentAsString().contains("rate_limited"));
        verifyNoMoreInteractions(chain);
    }

    @Test
    void anonymousRequestsAreNotCounted() throws Exception {
        for (int i = 0; i < 500; i++) {
            HttpServletRequest req = new MockHttpServletRequest("GET", "/api/anything");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, chain);
            assertEquals(200, res.getStatus());
        }
    }

    @Test
    void windowSlidesForwardAfterSixtySeconds() throws Exception {
        User user = authenticatedUser();
        int limit = properties.getRateLimit().getRequestsPerMinute();

        for (int i = 0; i < limit; i++) {
            filter.doFilter(newRequestFor(user), new MockHttpServletResponse(), chain);
        }

        // Move the clock past the 60s window: old timestamps should be evicted.
        clock.advance(Duration.ofSeconds(61));

        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(newRequestFor(user), res, chain);
        assertEquals(200, res.getStatus(), "first request in fresh window should pass");
    }

    @Test
    void differentUsersHaveIndependentQuotas() throws Exception {
        User u1 = authenticatedUser();
        User u2 = authenticatedUser();
        int limit = properties.getRateLimit().getRequestsPerMinute();

        for (int i = 0; i < limit; i++) {
            filter.doFilter(newRequestFor(u1), new MockHttpServletResponse(), chain);
        }
        MockHttpServletResponse over = new MockHttpServletResponse();
        filter.doFilter(newRequestFor(u1), over, chain);
        assertEquals(429, over.getStatus());

        MockHttpServletResponse fresh = new MockHttpServletResponse();
        filter.doFilter(newRequestFor(u2), fresh, chain);
        assertEquals(200, fresh.getStatus(), "second user should not be impacted");
    }

    private User authenticatedUser() {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setUsername("u-" + u.getId());
        u.setRole(Role.VIEWER);
        return u;
    }

    private HttpServletRequest newRequestFor(User user) {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/projects");
        req.setAttribute(CurrentUser.REQUEST_ATTRIBUTE, user);
        return req;
    }

    static final class MutableClock extends Clock {
        private Instant now;
        MutableClock(Instant start) { this.now = start; }
        void advance(Duration d) { now = now.plus(d); }
        @Override public long millis() { return now.toEpochMilli(); }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
