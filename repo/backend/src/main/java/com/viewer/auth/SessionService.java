package com.viewer.auth;

import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.config.AuthProperties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

@Service
public class SessionService {

    public static final String COOKIE_NAME = "VIEWER_SESSION";

    private final SessionRepository sessionRepository;
    private final UserRepository userRepository;
    private final AuthProperties properties;
    private final Clock clock;
    private final SecureRandom rng = new SecureRandom();

    public SessionService(SessionRepository sessionRepository,
                          UserRepository userRepository,
                          AuthProperties properties,
                          Clock clock) {
        this.sessionRepository = sessionRepository;
        this.userRepository = userRepository;
        this.properties = properties;
        this.clock = clock;
    }

    public record IssuedSession(Session entity, String rawToken) {}

    @Transactional
    public IssuedSession issue(User user, String sourceIp) {
        String rawToken = generateToken();
        Session s = new Session();
        s.setUserId(user.getId());
        s.setTokenHash(hash(rawToken));
        Instant now = Instant.now(clock);
        s.setIssuedAt(now);
        s.setLastActivityAt(now);
        s.setExpiresAt(now.plus(Duration.ofMinutes(properties.getSession().getIdleTimeoutMinutes())));
        s.setSourceIp(sourceIp);
        sessionRepository.save(s);
        user.setLastActivityAt(now);
        userRepository.save(user);
        return new IssuedSession(s, rawToken);
    }

    /**
     * Validate a raw token and refresh the session's sliding window.
     * Returns the owning user if the session is still active.
     * Throws 401 session_expired if idle timeout has elapsed.
     */
    @Transactional
    public User validateAndTouch(String rawToken) {
        String tokenHash = hash(rawToken);
        Session session = sessionRepository.findByTokenHash(tokenHash)
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.UNAUTHENTICATED, "No active session"));
        if (session.isRevoked()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.UNAUTHENTICATED, "Session revoked");
        }
        Instant now = Instant.now(clock);
        long idleMinutes = properties.getSession().getIdleTimeoutMinutes();
        Instant idleCutoff = session.getLastActivityAt().plus(Duration.ofMinutes(idleMinutes));
        if (!now.isBefore(idleCutoff)) {
            session.setRevokedAt(now);
            sessionRepository.save(session);
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.SESSION_EXPIRED, "Session expired due to inactivity");
        }
        session.setLastActivityAt(now);
        session.setExpiresAt(now.plus(Duration.ofMinutes(idleMinutes)));
        sessionRepository.save(session);

        User user = userRepository.findById(session.getUserId())
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.UNAUTHENTICATED, "User no longer exists"));
        user.setLastActivityAt(now);
        userRepository.save(user);
        return user;
    }

    @Transactional
    public void revoke(String rawToken) {
        String tokenHash = hash(rawToken);
        Optional<Session> maybe = sessionRepository.findByTokenHash(tokenHash);
        maybe.ifPresent(session -> {
            session.setRevokedAt(Instant.now(clock));
            sessionRepository.save(session);
        });
    }

    public String hash(String rawToken) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private String generateToken() {
        byte[] buf = new byte[32];
        rng.nextBytes(buf);
        // UUID prefix helps identify the token format; suffix is 32 bytes of entropy.
        return UUID.randomUUID() + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }
}
