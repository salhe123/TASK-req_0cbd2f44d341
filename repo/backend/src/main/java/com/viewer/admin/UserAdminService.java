package com.viewer.admin;

import com.viewer.admin.dto.UserRequests;
import com.viewer.admin.dto.UserResponse;
import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.auth.UserRepository;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class UserAdminService {

    /**
     * Prompt requirement: the system holds no more than 50 user accounts in
     * total. Soft-deactivated users still count against the cap; deleting
     * (not just deactivating) is the way to free a slot.
     */
    public static final int MAX_USERS = 50;

    /** @deprecated kept for binary compat with older call sites. */
    @Deprecated
    public static final int MAX_ACTIVE_USERS = MAX_USERS;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public UserAdminService(UserRepository userRepository,
                            PasswordEncoder passwordEncoder,
                            AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> list() {
        return userRepository.findAll().stream()
            .map(UserResponse::from)
            .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID id) {
        return UserResponse.from(require(id));
    }

    @Transactional
    public UserResponse create(User actor, UserRequests.Create req, String sourceIp) {
        Role role = parseRole(req.role());
        if (userRepository.existsByUsername(req.username())) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.VALIDATION_FAILED,
                "Username already exists");
        }
        long totalCount = userRepository.count();
        if (totalCount >= MAX_USERS) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.USER_LIMIT_EXCEEDED,
                "Cannot create user; account cap of " + MAX_USERS + " reached");
        }

        User u = new User();
        u.setUsername(req.username());
        u.setPasswordHash(passwordEncoder.encode(req.password()));
        u.setRole(role);
        u.setActive(true);
        userRepository.save(u);
        auditService.record(AuditAction.USER_CREATED, actor.getId(), sourceIp,
            "User", u.getId(), null, null);
        return UserResponse.from(u);
    }

    @Transactional
    public UserResponse update(User actor, UUID id, UserRequests.Update req, String sourceIp) {
        User u = require(id);
        String beforeJson = "{\"username\":\"" + escapeJson(u.getUsername())
            + "\",\"role\":\"" + u.getRole() + "\",\"active\":" + u.isActive() + "}";
        if (req.username() != null) {
            if (!req.username().equals(u.getUsername()) && userRepository.existsByUsername(req.username())) {
                throw new ApiException(HttpStatus.CONFLICT, ErrorCodes.VALIDATION_FAILED,
                    "Username already exists");
            }
            u.setUsername(req.username());
        }
        if (req.role() != null) {
            u.setRole(parseRole(req.role()));
        }
        if (req.active() != null) {
            // Re-activation does not increase account count, so no cap check
            // is needed here. The total-account cap is enforced at create/delete.
            u.setActive(req.active());
        }
        userRepository.save(u);
        String afterJson = "{\"username\":\"" + escapeJson(u.getUsername())
            + "\",\"role\":\"" + u.getRole() + "\",\"active\":" + u.isActive() + "}";
        auditService.record(AuditAction.USER_UPDATED, actor.getId(), sourceIp,
            "User", u.getId(), beforeJson, afterJson);
        return UserResponse.from(u);
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    @Transactional
    public UserResponse unlock(User actor, UUID id, String sourceIp) {
        User u = require(id);
        u.setFailedAttempts(0);
        u.setFirstFailedAt(null);
        u.setLockedUntil(null);
        userRepository.save(u);
        auditService.record(AuditAction.USER_UNLOCKED, actor.getId(), sourceIp,
            "User", u.getId(), null, null);
        return UserResponse.from(u);
    }

    @Transactional
    public void resetPassword(User actor, UUID id, UserRequests.PasswordReset req, String sourceIp) {
        User u = require(id);
        u.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(u);
        auditService.record(AuditAction.USER_PASSWORD_RESET, actor.getId(), sourceIp,
            "User", u.getId(), null, null);
    }

    @Transactional
    public void delete(User actor, UUID id, String sourceIp) {
        if (actor.getId().equals(id)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "You cannot delete your own account");
        }
        if (!userRepository.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "User not found");
        }
        userRepository.deleteById(id);
        auditService.record(AuditAction.USER_DELETED, actor.getId(), sourceIp,
            "User", id, null, null);
    }

    private User require(UUID id) {
        return userRepository.findById(id)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, ErrorCodes.NOT_FOUND, "User not found"));
    }

    private Role parseRole(String value) {
        try {
            return Role.valueOf(value);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED,
                "role must be ADMIN or VIEWER");
        }
    }
}
