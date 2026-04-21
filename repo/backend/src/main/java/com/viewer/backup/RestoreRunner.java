package com.viewer.backup;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;

/**
 * plan.md §9: "Restore is CLI-only (JAR must be stopped)":
 *   java -jar viewer.jar --restore=&lt;file&gt; --restored-by=&lt;username&gt;
 *
 * On restore boot: run pg_restore, write a marker file, exit.
 * On next normal boot: detect the marker, emit BACKUP_RESTORED, delete marker.
 */
@Component
@Profile("!test")
public class RestoreRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RestoreRunner.class);

    private final PgDumpRunner pgDump;
    private final AuditService auditService;
    private final RestoreEventRepository restoreEventRepository;
    private final ConfigurableApplicationContext context;
    private final Path backupDir;

    public RestoreRunner(PgDumpRunner pgDump,
                         AuditService auditService,
                         RestoreEventRepository restoreEventRepository,
                         ConfigurableApplicationContext context,
                         @Value("${viewer.backup-dir:/var/viewer/backups}") String backupDir) {
        this.pgDump = pgDump;
        this.auditService = auditService;
        this.restoreEventRepository = restoreEventRepository;
        this.context = context;
        this.backupDir = Paths.get(backupDir).toAbsolutePath().normalize();
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        String[] sourceArgs = args == null ? new String[0] : args.getSourceArgs();
        RestoreCli.Args parsed = RestoreCli.parse(sourceArgs);
        if (parsed.archive() != null) {
            performRestore(parsed);
            return;
        }
        consumePreviousRestoreMarker();
    }

    private void performRestore(RestoreCli.Args parsed) {
        log.info("Restore CLI: restoring from {} (by {})", parsed.archive(), parsed.restoredBy());
        int exitCode = 0;
        try {
            Path resolvedArchive = parsed.archive().toAbsolutePath().normalize();
            Files.createDirectories(backupDir);
            pgDump.restore(resolvedArchive);
            writeMarker(resolvedArchive, parsed.restoredBy());
            log.info("Restore CLI: complete. Restart without --restore to resume normally.");
        } catch (Exception ex) {
            log.error("Restore CLI failed", ex);
            exitCode = 1;
            // Persist a FAILED outcome so recovery drills have an auditable
            // record that a restore was attempted and did not succeed. We do
            // this on a best-effort basis — if the DB is also unreachable,
            // the log entry above is our only trace.
            try {
                RestoreEvent event = new RestoreEvent();
                event.setFinishedAt(Instant.now());
                event.setOutcome("FAILED");
                restoreEventRepository.save(event);
            } catch (Exception persistEx) {
                log.warn("Could not persist FAILED restore event", persistEx);
            }
        } finally {
            context.close();
            System.exit(exitCode);
        }
    }

    private void writeMarker(Path archive, String restoredBy) throws IOException {
        Path marker = RestoreCli.markerPath(backupDir, java.util.Map.of());
        String payload = "archive=" + archive + "\n"
            + "restoredBy=" + (restoredBy == null ? "" : restoredBy) + "\n"
            + "at=" + Instant.now() + "\n";
        Files.writeString(marker, payload, StandardCharsets.UTF_8);
    }

    void consumePreviousRestoreMarker() {
        Path marker = RestoreCli.markerPath(backupDir, java.util.Map.of());
        if (!Files.exists(marker)) return;
        try {
            String payload = Files.readString(marker, StandardCharsets.UTF_8);
            auditService.record(AuditAction.BACKUP_RESTORED, null, "restore-cli",
                "BackupArchive", null, null,
                "{\"marker\":" + escapeJson(payload) + "}");

            RestoreEvent event = new RestoreEvent();
            event.setFinishedAt(Instant.now());
            event.setOutcome("SUCCESS");
            restoreEventRepository.save(event);

            Files.deleteIfExists(marker);
        } catch (IOException ex) {
            log.error("Failed to consume restore marker", ex);
        }
    }

    private String escapeJson(String raw) {
        return "\"" + raw.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }
}
