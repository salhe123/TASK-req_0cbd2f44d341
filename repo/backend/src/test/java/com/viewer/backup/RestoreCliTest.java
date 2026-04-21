package com.viewer.backup;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class RestoreCliTest {

    @Test
    void parsesRestoreAndRestoredByFlags() {
        RestoreCli.Args args = RestoreCli.parse(new String[]{
            "--restore=/backups/x.dump", "--restored-by=alice"
        });
        assertEquals(Path.of("/backups/x.dump"), args.archive());
        assertEquals("alice", args.restoredBy());
    }

    @Test
    void absentFlagsYieldNulls() {
        RestoreCli.Args args = RestoreCli.parse(new String[]{"--other=flag"});
        assertNull(args.archive());
        assertNull(args.restoredBy());
    }

    @Test
    void blankValuesAreIgnored() {
        RestoreCli.Args args = RestoreCli.parse(new String[]{
            "--restore=", "--restored-by="
        });
        assertNull(args.archive());
        assertNull(args.restoredBy());
    }

    @Test
    void nullArgvSafelyHandled() {
        RestoreCli.Args args = RestoreCli.parse(null);
        assertNull(args.archive());
        assertNull(args.restoredBy());
    }

    @Test
    void hasRestoreFlagReflectsParsing() {
        assertTrue(RestoreCli.hasRestoreFlag(new String[]{"--restore=/x"}));
        assertFalse(RestoreCli.hasRestoreFlag(new String[]{"--restored-by=alice"}));
        assertFalse(RestoreCli.hasRestoreFlag(new String[0]));
    }

    @Test
    void markerPathIsUnderBackupDir() {
        Path marker = RestoreCli.markerPath(Path.of("/var/viewer/backups"), java.util.Map.of());
        assertEquals("/var/viewer/backups/.restored.marker", marker.toString());
    }
}
