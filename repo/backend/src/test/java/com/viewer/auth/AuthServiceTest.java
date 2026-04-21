package com.viewer.auth;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.common.ApiException;
import com.viewer.config.AuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AuthServiceTest {

    private UserRepository userRepository;
    private SessionService sessionService;
    private AuditService auditService;
    private PasswordEncoder encoder;
    private AuthProperties props;
    private MutableClock clock;
    private AuthService service;

    private User storedUser;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        sessionService = mock(SessionService.class);
        auditService = mock(AuditService.class);
        encoder = new BCryptPasswordEncoder(4);
        props = new AuthProperties();
        clock = new MutableClock(Instant.parse("2026-04-20T12:00:00Z"));

        service = new AuthService(userRepository, encoder, sessionService, auditService, props, clock);

        storedUser = new User();
        storedUser.setId(UUID.randomUUID());
        storedUser.setUsername("alice");
        storedUser.setPasswordHash(encoder.encode("correct-horse"));
        storedUser.setRole(Role.VIEWER);
        storedUser.setActive(true);

        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(storedUser));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        Session issued = new Session();
        issued.setId(UUID.randomUUID());
        issued.setUserId(storedUser.getId());
        issued.setExpiresAt(clock.instant().plus(Duration.ofMinutes(60)));
        when(sessionService.issue(any(User.class), any()))
            .thenReturn(new SessionService.IssuedSession(issued, "raw-token"));
    }

    @Test
    void bcryptVerifySucceedsOnCorrectPassword() {
        AuthService.LoginResult result = service.login("alice", "correct-horse", "127.0.0.1");
        assertNotNull(result);
        assertEquals("alice", result.user().getUsername());
        verify(auditService).record(eq(AuditAction.USER_LOGIN), eq(storedUser.getId()), eq("127.0.0.1"));
    }

    @Test
    void bcryptVerifyRejectsWrongPassword() {
        ApiException ex = assertThrows(ApiException.class,
            () -> service.login("alice", "wrong", "127.0.0.1"));
        assertEquals("invalid_credentials", ex.getCode());
        assertEquals(1, storedUser.getFailedAttempts());
        verify(auditService).record(eq(AuditAction.USER_LOGIN_FAILED), eq(storedUser.getId()), eq("127.0.0.1"));
    }

    @Test
    void fiveFailuresWithin30MinutesLocksTheAccount() {
        for (int i = 0; i < 4; i++) {
            assertThrows(ApiException.class, () -> service.login("alice", "wrong", "127.0.0.1"));
            clock.advance(Duration.ofMinutes(2));
        }
        assertNull(storedUser.getLockedUntil(), "account should not be locked after 4 failures");

        // 5th failure inside the 30-minute window → lock.
        assertThrows(ApiException.class, () -> service.login("alice", "wrong", "127.0.0.1"));
        assertNotNull(storedUser.getLockedUntil(), "account should be locked after 5 failures");
        assertEquals(5, storedUser.getFailedAttempts());
        verify(auditService).record(eq(AuditAction.USER_LOCKED), eq(storedUser.getId()), any());
    }

    @Test
    void sixthFailure31MinutesLaterDoesNotLock() {
        // four failures inside the window, does not trip.
        for (int i = 0; i < 4; i++) {
            assertThrows(ApiException.class, () -> service.login("alice", "wrong", "127.0.0.1"));
            clock.advance(Duration.ofMinutes(1));
        }
        assertEquals(4, storedUser.getFailedAttempts());
        assertNull(storedUser.getLockedUntil());

        // 31 minutes after the first failure window has rolled forward — counter resets.
        clock.advance(Duration.ofMinutes(31));
        assertThrows(ApiException.class, () -> service.login("alice", "wrong", "127.0.0.1"));
        assertEquals(1, storedUser.getFailedAttempts(),
            "failure counter should reset once the rolling window has elapsed");
        assertNull(storedUser.getLockedUntil(),
            "6th failure 31 min later must not lock — falls into a fresh window");
    }

    @Test
    void loginWhileLockedReturnsAccountLocked() {
        storedUser.setLockedUntil(clock.instant().plus(Duration.ofMinutes(10)));
        ApiException ex = assertThrows(ApiException.class,
            () -> service.login("alice", "correct-horse", "127.0.0.1"));
        assertEquals("account_locked", ex.getCode());
    }

    @Test
    void successfulLoginResetsFailureCounter() {
        storedUser.setFailedAttempts(2);
        storedUser.setFirstFailedAt(clock.instant().minus(Duration.ofMinutes(5)));
        service.login("alice", "correct-horse", "127.0.0.1");
        assertEquals(0, storedUser.getFailedAttempts());
        assertNull(storedUser.getFirstFailedAt());
    }

    @Test
    void changePasswordRequiresCurrentPassword() {
        ApiException ex = assertThrows(ApiException.class,
            () -> service.changePassword(storedUser, "wrong", "new-password-1", "127.0.0.1"));
        assertEquals("invalid_credentials", ex.getCode());
    }

    @Test
    void changePasswordRejectsTooShortNewPassword() {
        ApiException ex = assertThrows(ApiException.class,
            () -> service.changePassword(storedUser, "correct-horse", "short", "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void changePasswordRotatesTheHashAndAudits() {
        String previousHash = storedUser.getPasswordHash();
        service.changePassword(storedUser, "correct-horse", "new-long-password", "127.0.0.1");
        assertNotEquals(previousHash, storedUser.getPasswordHash());
        verify(auditService).record(eq(AuditAction.USER_PASSWORD_CHANGED), eq(storedUser.getId()), any());
    }

    // ---- helper ----
    static final class MutableClock extends Clock {
        private Instant now;
        MutableClock(Instant start) { this.now = start; }
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
