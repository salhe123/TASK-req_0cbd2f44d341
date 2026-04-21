package com.viewer.config;

import com.viewer.auth.Role;
import com.viewer.auth.User;
import com.viewer.auth.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class DataInitializerTest {

    private UserRepository userRepository;
    private PasswordEncoder encoder;
    private DataInitializer initializer;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        encoder = mock(PasswordEncoder.class);
        when(encoder.encode(anyString())).thenAnswer(inv -> "hashed-" + inv.getArgument(0));
        initializer = new DataInitializer(userRepository, encoder);
    }

    @AfterEach
    void clearSystemProps() {
        // These tests use system-property overrides (DataInitializer.cfg falls
        // back from env vars). Clear them so cases stay independent.
        System.clearProperty("admin.password");
        System.clearProperty("admin.username");
        System.clearProperty("viewer.allow.default.admin");
    }

    @Test
    void seedsAdminWithExplicitPassword() {
        System.setProperty("admin.password", "strong-password-123");
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(0L);
        when(userRepository.existsByUsername(anyString())).thenReturn(false);

        initializer.run();

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User created = captor.getValue();
        assertEquals(Role.ADMIN, created.getRole());
        assertTrue(created.isActive());
        assertEquals("hashed-strong-password-123", created.getPasswordHash());
    }

    @Test
    void refusesToSeedDefaultAdminWithoutExplicitOptIn() {
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(0L);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> initializer.run());
        assertTrue(ex.getMessage().contains("ADMIN_PASSWORD"),
            "error must name the missing env var so the operator knows what to set");
        verify(userRepository, never()).save(any());
    }

    @Test
    void seedsDefaultAdminWhenExplicitOptInIsSet() {
        System.setProperty("viewer.allow.default.admin", "true");
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(0L);
        when(userRepository.existsByUsername(anyString())).thenReturn(false);

        initializer.run();

        verify(userRepository).save(any(User.class));
    }

    @Test
    void skipsWhenAdminAlreadyExists() {
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(3L);
        initializer.run();
        verify(userRepository, never()).save(any());
    }

    @Test
    void skipsWhenUsernameAlreadyTakenByNonAdmin() {
        System.setProperty("admin.password", "any-password");
        when(userRepository.countByRole(Role.ADMIN)).thenReturn(0L);
        when(userRepository.existsByUsername(anyString())).thenReturn(true);
        initializer.run();
        verify(userRepository, never()).save(any());
    }
}
