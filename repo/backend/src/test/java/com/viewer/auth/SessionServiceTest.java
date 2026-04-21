package com.viewer.auth;

import com.viewer.common.ApiException;
import com.viewer.config.AuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SessionServiceTest {

    private SessionRepository sessionRepository;
    private UserRepository userRepository;
    private AuthProperties properties;
    private MutableClock clock;
    private SessionService service;

    private User user;

    @BeforeEach
    void setUp() {
        sessionRepository = mock(SessionRepository.class);
        userRepository = mock(UserRepository.class);
        properties = new AuthProperties();
        clock = new MutableClock(Instant.parse("2026-04-20T12:00:00Z"));
        service = new SessionService(sessionRepository, userRepository, properties, clock);

        user = new User();
        user.setId(UUID.randomUUID());
        user.setUsername("bob");
        user.setRole(Role.VIEWER);

        when(sessionRepository.save(any(Session.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    }

    @Test
    void issueCreatesSessionWithIdleWindow() {
        SessionService.IssuedSession result = service.issue(user, "127.0.0.1");
        assertNotNull(result.rawToken());
        Session session = result.entity();
        assertEquals(clock.instant(), session.getIssuedAt());
        assertEquals(clock.instant().plus(Duration.ofMinutes(60)), session.getExpiresAt());
        assertEquals("127.0.0.1", session.getSourceIp());
        assertEquals(service.hash(result.rawToken()), session.getTokenHash());
    }

    @Test
    void requestAtFiftyNineMinutesFiftyNineSecondsRefreshesSession() {
        String raw = "raw-token";
        Session s = seedSession(raw, clock.instant());

        // 59:59 elapsed — still within the 60-minute window.
        clock.advance(Duration.ofSeconds(59 * 60 + 59));
        when(sessionRepository.findByTokenHash(service.hash(raw))).thenReturn(Optional.of(s));

        User resolved = service.validateAndTouch(raw);
        assertEquals(user.getId(), resolved.getId());
        assertEquals(clock.instant(), s.getLastActivityAt(), "session must slide forward");
    }

    @Test
    void requestAtSixtyMinutesOneSecondRejectsWithSessionExpired() {
        String raw = "raw-token";
        Session s = seedSession(raw, clock.instant());

        clock.advance(Duration.ofSeconds(60 * 60 + 1));
        when(sessionRepository.findByTokenHash(service.hash(raw))).thenReturn(Optional.of(s));

        ApiException ex = assertThrows(ApiException.class, () -> service.validateAndTouch(raw));
        assertEquals("session_expired", ex.getCode());
        assertNotNull(s.getRevokedAt(), "expired session should be revoked on detection");
    }

    @Test
    void revokedSessionRejectsEvenInsideWindow() {
        String raw = "raw-token";
        Session s = seedSession(raw, clock.instant());
        s.setRevokedAt(clock.instant());
        when(sessionRepository.findByTokenHash(service.hash(raw))).thenReturn(Optional.of(s));
        ApiException ex = assertThrows(ApiException.class, () -> service.validateAndTouch(raw));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void unknownTokenReturnsUnauthenticated() {
        when(sessionRepository.findByTokenHash(any())).thenReturn(Optional.empty());
        ApiException ex = assertThrows(ApiException.class, () -> service.validateAndTouch("does-not-exist"));
        assertEquals("unauthenticated", ex.getCode());
    }

    @Test
    void revokeMarksSessionAsRevoked() {
        String raw = "raw-token";
        Session s = seedSession(raw, clock.instant());
        when(sessionRepository.findByTokenHash(service.hash(raw))).thenReturn(Optional.of(s));
        service.revoke(raw);
        assertNotNull(s.getRevokedAt());
    }

    @Test
    void hashIsStableAndHex() {
        String h1 = service.hash("the-same-token");
        String h2 = service.hash("the-same-token");
        assertEquals(h1, h2);
        assertEquals(64, h1.length());
        assertTrue(h1.matches("[0-9a-f]+"));
    }

    private Session seedSession(String rawToken, Instant issued) {
        Session s = new Session();
        s.setId(UUID.randomUUID());
        s.setUserId(user.getId());
        s.setTokenHash(service.hash(rawToken));
        s.setIssuedAt(issued);
        s.setLastActivityAt(issued);
        s.setExpiresAt(issued.plus(Duration.ofMinutes(60)));
        return s;
    }

    static final class MutableClock extends Clock {
        private Instant now;
        MutableClock(Instant start) { this.now = start; }
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
