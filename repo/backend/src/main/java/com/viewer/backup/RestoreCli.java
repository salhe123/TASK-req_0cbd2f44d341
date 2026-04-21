package com.viewer.backup;

import java.nio.file.Path;
import java.util.Map;

/**
 * Pure CLI arg parser — no Spring beans so it's easily unit-tested.
 * Supports {@code --restore=<file>} and {@code --restored-by=<username>}.
 */
public final class RestoreCli {

    public static final String RESTORE_FLAG = "--restore=";
    public static final String RESTORED_BY_FLAG = "--restored-by=";

    private RestoreCli() {}

    public record Args(Path archive, String restoredBy) {}

    public static Args parse(String[] argv) {
        Path archive = null;
        String restoredBy = null;
        if (argv == null) return new Args(null, null);
        for (String a : argv) {
            if (a == null) continue;
            if (a.startsWith(RESTORE_FLAG)) {
                String value = a.substring(RESTORE_FLAG.length());
                if (!value.isBlank()) archive = Path.of(value);
            } else if (a.startsWith(RESTORED_BY_FLAG)) {
                String value = a.substring(RESTORED_BY_FLAG.length());
                if (!value.isBlank()) restoredBy = value;
            }
        }
        return new Args(archive, restoredBy);
    }

    public static boolean hasRestoreFlag(String[] argv) {
        return parse(argv).archive() != null;
    }

    /** Build the on-disk marker filename — used by both the CLI and the boot audit step. */
    public static Path markerPath(Path backupDir, Map<String, Object> ignored) {
        return backupDir.resolve(".restored.marker");
    }
}
