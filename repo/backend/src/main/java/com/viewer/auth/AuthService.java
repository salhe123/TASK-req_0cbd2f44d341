package com.viewer.auth;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import com.viewer.config.AuthProperties;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionService sessionService;
    private final AuditService auditService;
    private final AuthProperties properties;
    private final Clock clock;

    public AuthService(UserRepository userRepository,
                       PasswordEncoder passwordEncoder,
                       SessionService sessionService,
                       AuditService auditService,
                       AuthProperties properties,
                       Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessionService = sessionService;
        this.auditService = auditService;
        this.properties = properties;
        this.clock = clock;
    }

    public record LoginResult(User user, SessionService.IssuedSession session) {}

    @Transactional
    public LoginResult login(String username, String password, String sourceIp) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                ErrorCodes.VALIDATION_FAILED, "username and password are required");
        }
        User user = userRepository.findByUsername(username).orElse(null);
        Instant now = Instant.now(clock);

        if (user != null && user.isCurrentlyLocked(now)) {
            auditService.record(AuditAction.USER_LOGIN_FAILED, user.getId(), sourceIp);
            throw new ApiException(HttpStatus.LOCKED,
                ErrorCodes.ACCOUNT_LOCKED, "Account is temporarily locked");
        }

        if (user == null || !user.isActive() || !passwordEncoder.matches(password, user.getPasswordHash())) {
            if (user != null) {
                registerFailedAttempt(user, sourceIp, now);
            }
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.INVALID_CREDENTIALS, "Invalid username or password");
        }

        user.setFailedAttempts(0);
        user.setFirstFailedAt(null);
        user.setLockedUntil(null);
        user.setLastActivityAt(now);
        userRepository.save(user);

        SessionService.IssuedSession issued = sessionService.issue(user, sourceIp);
        auditService.record(AuditAction.USER_LOGIN, user.getId(), sourceIp);
        return new LoginResult(user, issued);
    }

    private void registerFailedAttempt(User user, String sourceIp, Instant now) {
        Duration window = Duration.ofMinutes(properties.getLockout().getWindowMinutes());
        Instant windowStart = now.minus(window);
        if (user.getFirstFailedAt() == null || user.getFirstFailedAt().isBefore(windowStart)) {
            user.setFirstFailedAt(now);
            user.setFailedAttempts(1);
        } else {
            user.setFailedAttempts(user.getFailedAttempts() + 1);
        }
        auditService.record(AuditAction.USER_LOGIN_FAILED, user.getId(), sourceIp);
        if (user.getFailedAttempts() >= properties.getLockout().getMaxFailedAttempts()) {
            user.setLockedUntil(now.plus(Duration.ofMinutes(properties.getLockout().getDurationMinutes())));
            auditService.record(AuditAction.USER_LOCKED, user.getId(), sourceIp);
        }
        userRepository.save(user);
    }

    @Transactional
    public void logout(User actor, String rawToken, String sourceIp) {
        sessionService.revoke(rawToken);
        if (actor != null) {
            auditService.record(AuditAction.USER_LOGOUT, actor.getId(), sourceIp);
        }
    }

    @Transactional
    public void changePassword(User actor, String currentPassword, String newPassword, String sourceIp) {
        if (newPassword == null || newPassword.length() < 8) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                ErrorCodes.VALIDATION_FAILED, "New password must be at least 8 characters");
        }
        if (!passwordEncoder.matches(currentPassword, actor.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED,
                ErrorCodes.INVALID_CREDENTIALS, "Current password is incorrect");
        }
        actor.setPasswordHash(passwordEncoder.encode(newPassword));
        userRepository.save(actor);
        auditService.record(AuditAction.USER_PASSWORD_CHANGED, actor.getId(), sourceIp);
    }
}
