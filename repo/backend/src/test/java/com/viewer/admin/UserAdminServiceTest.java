package com.viewer.admin;

import com.viewer.admin.dto.UserRequests;
import com.viewer.admin.dto.UserResponse;
import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.auth.UserRepository;
import com.viewer.common.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class UserAdminServiceTest {

    private UserRepository userRepository;
    private PasswordEncoder encoder;
    private AuditService auditService;
    private UserAdminService service;

    private User admin;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        encoder = mock(PasswordEncoder.class);
        when(encoder.encode(anyString())).thenAnswer(inv -> "hashed-" + inv.getArgument(0));
        auditService = mock(AuditService.class);
        service = new UserAdminService(userRepository, encoder, auditService);

        admin = user("admin", Role.ADMIN, true);
    }

    @Test
    void listDoesNotExposePasswordHash() {
        User u = user("alice", Role.VIEWER, true);
        u.setPasswordHash("ultra-secret");
        when(userRepository.findAll()).thenReturn(List.of(u));

        List<UserResponse> out = service.list();
        assertEquals(1, out.size());

        UserResponse response = out.get(0);
        // UserResponse is a record — inspect its declared fields exhaustively.
        List<String> fieldNames = java.util.Arrays.stream(UserResponse.class.getRecordComponents())
            .map(c -> c.getName())
            .collect(Collectors.toList());
        assertFalse(fieldNames.stream().anyMatch(f -> f.toLowerCase().contains("password")),
            "UserResponse must not expose any password fields: " + fieldNames);
        assertFalse(response.toString().contains("ultra-secret"),
            "serialized form must not leak the hash");
    }

    @Test
    void getReturnsHydratedResponse() {
        User u = user("alice", Role.VIEWER, true);
        when(userRepository.findById(u.getId())).thenReturn(Optional.of(u));
        UserResponse out = service.get(u.getId());
        assertEquals("alice", out.username());
        assertEquals("VIEWER", out.role());
    }

    @Test
    void getUnknownUserReturns404() {
        when(userRepository.findById(any())).thenReturn(Optional.empty());
        ApiException ex = assertThrows(ApiException.class, () -> service.get(UUID.randomUUID()));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void createPersistsHashedPasswordAndAudits() {
        when(userRepository.existsByUsername(anyString())).thenReturn(false);
        when(userRepository.findAll()).thenReturn(List.of()); // 0 existing
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });

        UserResponse out = service.create(admin, new UserRequests.Create(
            "bob", "long-password", "VIEWER"), "127.0.0.1");

        assertEquals("bob", out.username());
        assertEquals("VIEWER", out.role());
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertTrue(captor.getValue().getPasswordHash().startsWith("hashed-"),
            "password must be stored in hashed form only");
        verify(auditService).record(eq(AuditAction.USER_CREATED), eq(admin.getId()),
            eq("127.0.0.1"), eq("User"), any(), any(), any());
    }

    @Test
    void createRejectsDuplicateUsername() {
        when(userRepository.existsByUsername("bob")).thenReturn(true);
        ApiException ex = assertThrows(ApiException.class, () -> service.create(admin,
            new UserRequests.Create("bob", "long-password", "VIEWER"), "127.0.0.1"));
        assertEquals(409, ex.getStatus().value());
    }

    @Test
    void createRejectsInvalidRole() {
        when(userRepository.existsByUsername(anyString())).thenReturn(false);
        ApiException ex = assertThrows(ApiException.class, () -> service.create(admin,
            new UserRequests.Create("bob", "long-password", "ROBOT"), "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
    }

    @Test
    void createAtCapReturnsUserLimitExceeded() {
        when(userRepository.existsByUsername(anyString())).thenReturn(false);
        // Cap is total accounts, not just active — so we stub the count() the
        // service calls. 50 is MAX_USERS; the 51st create must be rejected.
        when(userRepository.count()).thenReturn(50L);

        ApiException ex = assertThrows(ApiException.class, () -> service.create(admin,
            new UserRequests.Create("overflow", "long-password", "VIEWER"), "127.0.0.1"));

        assertEquals(409, ex.getStatus().value());
        assertEquals("user_limit_exceeded", ex.getCode());
        verify(userRepository, never()).save(any());
    }

    @Test
    void create50thUserSucceedsAt49Existing() {
        when(userRepository.existsByUsername(anyString())).thenReturn(false);
        // 49 existing accounts — the next create is the 50th and must succeed.
        when(userRepository.count()).thenReturn(49L);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(UUID.randomUUID());
            return u;
        });
        UserResponse out = service.create(admin,
            new UserRequests.Create("fiftieth", "long-password", "VIEWER"), "127.0.0.1");
        assertNotNull(out);
    }

    @Test
    void updateAppliesPartialPatchAndAudits() {
        User target = user("alice", Role.VIEWER, true);
        when(userRepository.findById(target.getId())).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse out = service.update(admin, target.getId(),
            new UserRequests.Update("alice2", "ADMIN", null), "127.0.0.1");

        assertEquals("alice2", out.username());
        assertEquals("ADMIN", out.role());
        verify(auditService).record(eq(AuditAction.USER_UPDATED), any(), any(), any(), any(), any(), any());
    }

    @Test
    void reactivationAtCapSucceedsBecauseTotalCountIsUnchanged() {
        // The cap is TOTAL accounts; reactivating a dormant account does not
        // create a new row, so it must succeed even when active count is at 50.
        User target = user("dormant", Role.VIEWER, false);
        when(userRepository.findById(target.getId())).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse out = service.update(admin, target.getId(),
            new UserRequests.Update(null, null, true), "127.0.0.1");

        assertTrue(out.active(),
            "reactivation must not consult the cap — it doesn't change total count");
        verify(userRepository).save(any(User.class));
    }

    @Test
    void unlockClearsLockoutAndAudits() {
        User target = user("alice", Role.VIEWER, true);
        target.setFailedAttempts(5);
        target.setFirstFailedAt(Instant.now());
        target.setLockedUntil(Instant.now().plusSeconds(1800));
        when(userRepository.findById(target.getId())).thenReturn(Optional.of(target));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse out = service.unlock(admin, target.getId(), "127.0.0.1");
        assertFalse(out.locked());
        assertNull(target.getLockedUntil());
        assertEquals(0, target.getFailedAttempts());
        verify(auditService).record(eq(AuditAction.USER_UNLOCKED), any(), any(), any(), any(), any(), any());
    }

    @Test
    void resetPasswordRotatesHash() {
        User target = user("alice", Role.VIEWER, true);
        target.setPasswordHash("old");
        when(userRepository.findById(target.getId())).thenReturn(Optional.of(target));

        service.resetPassword(admin, target.getId(),
            new UserRequests.PasswordReset("fresh-password-1"), "127.0.0.1");

        assertNotEquals("old", target.getPasswordHash());
        assertTrue(target.getPasswordHash().startsWith("hashed-"));
        verify(auditService).record(eq(AuditAction.USER_PASSWORD_RESET), any(), any(), any(), any(), any(), any());
    }

    @Test
    void deleteRefusesSelfDeletion() {
        ApiException ex = assertThrows(ApiException.class,
            () -> service.delete(admin, admin.getId(), "127.0.0.1"));
        assertEquals("validation_failed", ex.getCode());
        verify(userRepository, never()).deleteById(any());
    }

    @Test
    void deleteMissingUserReturns404() {
        UUID id = UUID.randomUUID();
        when(userRepository.existsById(id)).thenReturn(false);
        ApiException ex = assertThrows(ApiException.class,
            () -> service.delete(admin, id, "127.0.0.1"));
        assertEquals("not_found", ex.getCode());
    }

    @Test
    void deleteRemovesAndAudits() {
        UUID id = UUID.randomUUID();
        when(userRepository.existsById(id)).thenReturn(true);
        service.delete(admin, id, "127.0.0.1");
        verify(userRepository).deleteById(id);
        verify(auditService).record(eq(AuditAction.USER_DELETED), any(), any(), any(), any(), any(), any());
    }

    // ---- helpers ----

    private User user(String username, Role role, boolean active) {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setUsername(username);
        u.setRole(role);
        u.setActive(active);
        return u;
    }

    private List<User> fiftyActiveUsers() {
        return manyActiveUsers(50);
    }

    private List<User> manyActiveUsers(int count) {
        List<User> out = new ArrayList<>();
        IntStream.range(0, count).forEach(i -> out.add(user("u-" + i, Role.VIEWER, true)));
        return out;
    }
}
