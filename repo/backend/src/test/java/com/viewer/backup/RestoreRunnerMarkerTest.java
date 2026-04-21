package com.viewer.backup;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ConfigurableApplicationContext;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class RestoreRunnerMarkerTest {

    @Test
    void markerBootAuditIsWrittenAndMarkerDeleted(@TempDir Path backupDir) throws Exception {
        PgDumpRunner pgDump = mock(PgDumpRunner.class);
        AuditService audit = mock(AuditService.class);
        RestoreEventRepository restoreEventRepo = mock(RestoreEventRepository.class);
        ConfigurableApplicationContext ctx = mock(ConfigurableApplicationContext.class);

        Path marker = RestoreCli.markerPath(backupDir, java.util.Map.of());
        Files.writeString(marker, "archive=/tmp/x.dump\nrestoredBy=alice\nat=now\n");

        RestoreRunner runner = new RestoreRunner(pgDump, audit, restoreEventRepo, ctx, backupDir.toString());
        runner.consumePreviousRestoreMarker();

        verify(audit).record(eq(AuditAction.BACKUP_RESTORED), any(), any(),
            eq("BackupArchive"), any(), any(), any());
        ArgumentCaptor<RestoreEvent> captor = ArgumentCaptor.forClass(RestoreEvent.class);
        verify(restoreEventRepo).save(captor.capture());
        // Outcome must be a value allowed by the CK_RESTORE_OUTCOME CHECK constraint in V1__initial_schema.sql.
        assertTrue(Set.of("SUCCESS", "FAILED", "IN_PROGRESS").contains(captor.getValue().getOutcome()),
            "persisted outcome '" + captor.getValue().getOutcome() + "' violates ck_restore_outcome");
        assertFalse(Files.exists(marker), "marker must be removed after audit is written");
    }

    @Test
    void missingMarkerIsNoop(@TempDir Path backupDir) {
        PgDumpRunner pgDump = mock(PgDumpRunner.class);
        AuditService audit = mock(AuditService.class);
        RestoreEventRepository restoreEventRepo = mock(RestoreEventRepository.class);
        ConfigurableApplicationContext ctx = mock(ConfigurableApplicationContext.class);

        RestoreRunner runner = new RestoreRunner(pgDump, audit, restoreEventRepo, ctx, backupDir.toString());
        runner.consumePreviousRestoreMarker();

        verify(audit, never()).record(any(), any(), any(), any(), any(), any(), any());
        verify(restoreEventRepo, never()).save(any());
    }
}
