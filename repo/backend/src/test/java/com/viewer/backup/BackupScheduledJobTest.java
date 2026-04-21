package com.viewer.backup;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BackupScheduledJobTest {

    @Test
    void scheduledWrapperInvokesBackupService() {
        BackupService svc = mock(BackupService.class);
        BackupArchive a = new BackupArchive();
        a.setId(UUID.randomUUID());
        a.setFilePath("/tmp/x");
        when(svc.runNow(any(), any())).thenReturn(a);

        new BackupScheduledJob(svc).runScheduled();

        verify(svc).runNow(any(), any());
    }

    @Test
    void scheduledWrapperSwallowsRuntimeFailures() {
        BackupService svc = mock(BackupService.class);
        when(svc.runNow(any(), any())).thenThrow(new RuntimeException("boom"));
        // Must NOT propagate — scheduled jobs should never crash the scheduler thread.
        new BackupScheduledJob(svc).runScheduled();
        verify(svc).runNow(any(), any());
    }
}
