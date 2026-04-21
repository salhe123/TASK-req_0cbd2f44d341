package com.viewer.admin.dto;

import com.viewer.auth.User;

import java.time.Instant;
import java.util.UUID;

/**
 * Intentionally omits password_hash. plan.md §3: "password-hash never
 * returned from any endpoint".
 */
public record UserResponse(
    UUID id,
    String username,
    String role,
    boolean active,
    boolean locked,
    Instant lockedUntil,
    Instant lastActivityAt,
    Instant createdAt
) {
    public static UserResponse from(User u) {
        return new UserResponse(
            u.getId(),
            u.getUsername(),
            u.getRole().name(),
            u.isActive(),
            u.getLockedUntil() != null && u.getLockedUntil().isAfter(Instant.now()),
            u.getLockedUntil(),
            u.getLastActivityAt(),
            u.getCreatedAt()
        );
    }
}
