package com.viewer.backup;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * plan.md §9: Scheduled backup at 01:00 local, cron-configurable.
 * Cron expression is read from {@code viewer.backup.cron}; default is daily @ 01:00.
 */
@Component
public class BackupScheduledJob {

    private static final Logger log = LoggerFactory.getLogger(BackupScheduledJob.class);

    private final BackupService service;

    public BackupScheduledJob(BackupService service) {
        this.service = service;
    }

    @Scheduled(cron = "${viewer.backup.cron:0 0 1 * * *}", zone = "${user.timezone:UTC}")
    public void runScheduled() {
        try {
            BackupArchive archive = service.runNow(null, "scheduler");
            log.info("Scheduled backup complete: {}", archive.getFilePath());
        } catch (RuntimeException ex) {
            log.error("Scheduled backup failed", ex);
        }
    }
}
