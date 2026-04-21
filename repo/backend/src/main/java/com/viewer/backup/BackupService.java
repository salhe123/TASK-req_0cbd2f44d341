package com.viewer.backup;

import com.viewer.audit.AuditAction;
import com.viewer.audit.AuditService;
import com.viewer.auth.User;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class BackupService {

    private static final DateTimeFormatter TS = DateTimeFormatter
        .ofPattern("yyyyMMdd_HHmmss").withZone(ZoneId.systemDefault());

    private final BackupArchiveRepository archiveRepository;
    private final PgDumpRunner pgDump;
    private final AuditService auditService;
    private final Clock clock;
    private final Path backupDir;

    public BackupService(BackupArchiveRepository archiveRepository,
                         PgDumpRunner pgDump,
                         AuditService auditService,
                         Clock clock,
                         @Value("${viewer.backup-dir:/var/viewer/backups}") String backupDir) {
        this.archiveRepository = archiveRepository;
        this.pgDump = pgDump;
        this.auditService = auditService;
        this.clock = clock;
        this.backupDir = Paths.get(backupDir).toAbsolutePath().normalize();
    }

    public List<BackupArchive> listAll() {
        return archiveRepository.findAllByOrderByCreatedAtDesc();
    }

    @Transactional
    public BackupArchive runNow(User actor, String sourceIp) {
        try {
            Files.createDirectories(backupDir);
            Path target = resolveBackupFile(Instant.now(clock));
            pgDump.dump(target);
            BackupArchive record = persistRecord(target);
            auditService.record(AuditAction.BACKUP_CREATED, actor == null ? null : actor.getId(), sourceIp,
                "BackupArchive", record.getId(), null,
                "{\"filePath\":\"" + record.getFilePath() + "\",\"size\":" + record.getSizeBytes() + "}");
            return record;
        } catch (ApiException ae) {
            throw ae;
        } catch (IOException | InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCodes.INTERNAL_ERROR,
                "Backup failed: " + ex.getMessage());
        }
    }

    /**
     * Package-private so tests can exercise path-traversal defences directly
     * without spawning a real pg_dump.
     */
    Path resolveBackupFile(Instant now) {
        String filename = "backup_" + TS.format(now) + ".dump";
        Path candidate = backupDir.resolve(filename).normalize();
        if (!candidate.startsWith(backupDir)) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCodes.INTERNAL_ERROR,
                "Backup path escapes BACKUP_DIR");
        }
        return candidate;
    }

    public Path getBackupDir() { return backupDir; }

    @Transactional
    BackupArchive persistRecord(Path file) {
        long size = 0;
        try { size = Files.size(file); } catch (IOException ignored) {}
        BackupArchive record = new BackupArchive();
        record.setFilePath(file.toString());
        record.setSizeBytes(size);
        return archiveRepository.save(record);
    }
}
