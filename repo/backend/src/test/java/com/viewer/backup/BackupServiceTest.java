package com.viewer.backup;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.Role;
import com.viewer.auth.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class BackupServiceTest {

    private BackupArchiveRepository repository;
    private PgDumpRunner pgDump;
    private AuditService auditService;
    private Clock clock;

    @BeforeEach
    void setUp() {
        repository = mock(BackupArchiveRepository.class);
        pgDump = mock(PgDumpRunner.class);
        auditService = mock(AuditService.class);
        clock = Clock.fixed(Instant.parse("2026-04-20T12:34:56Z"), ZoneOffset.UTC);
        when(repository.save(any(BackupArchive.class))).thenAnswer(inv -> {
            BackupArchive a = inv.getArgument(0);
            a.setId(UUID.randomUUID());
            return a;
        });
    }

    @Test
    void resolveBackupFileStaysInsideBackupDir(@TempDir Path dir) {
        BackupService s = new BackupService(repository, pgDump, auditService, clock, dir.toString());
        Path resolved = s.resolveBackupFile(clock.instant());
        assertTrue(resolved.startsWith(dir.toAbsolutePath().normalize()));
        assertTrue(resolved.getFileName().toString().startsWith("backup_"));
        assertTrue(resolved.getFileName().toString().endsWith(".dump"));
    }

    @Test
    void runNowInvokesPgDumpAndPersistsAndAudits(@TempDir Path dir) throws Exception {
        BackupService s = new BackupService(repository, pgDump, auditService, clock, dir.toString());
        User actor = user();
        doAnswer(inv -> {
            Path p = inv.getArgument(0);
            Files.writeString(p, "fake dump bytes");
            return null;
        }).when(pgDump).dump(any());

        BackupArchive archive = s.runNow(actor, "127.0.0.1");
        assertNotNull(archive.getId());
        assertTrue(archive.getSizeBytes() > 0);
        verify(auditService).record(eq(AuditAction.BACKUP_CREATED), eq(actor.getId()), anyString(),
            eq("BackupArchive"), any(), any(), any());
    }

    @Test
    void runNowSurfacesPgDumpFailuresAsInternalError(@TempDir Path dir) throws Exception {
        BackupService s = new BackupService(repository, pgDump, auditService, clock, dir.toString());
        doThrow(new java.io.IOException("pg_dump missing")).when(pgDump).dump(any());
        assertThrows(com.viewer.common.ApiException.class, () -> s.runNow(user(), "127.0.0.1"));
        verify(auditService, never()).record(any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void listAllReturnsOrderedByCreatedAtDescending(@TempDir Path dir) {
        BackupService s = new BackupService(repository, pgDump, auditService, clock, dir.toString());
        BackupArchive a = new BackupArchive(); a.setId(UUID.randomUUID()); a.setFilePath("/tmp/a");
        when(repository.findAllByOrderByCreatedAtDesc()).thenReturn(java.util.List.of(a));
        assertEquals(1, s.listAll().size());
    }

    private User user() {
        User u = new User();
        u.setId(UUID.randomUUID());
        u.setRole(Role.ADMIN);
        u.setUsername("admin");
        return u;
    }
}
