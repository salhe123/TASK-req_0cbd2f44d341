package com.viewer.backup.dto;

import com.viewer.backup.BackupArchive;

import java.time.Instant;
import java.util.UUID;

public record BackupArchiveResponse(UUID id, String filePath, long sizeBytes, Instant createdAt) {
    public static BackupArchiveResponse from(BackupArchive a) {
        return new BackupArchiveResponse(a.getId(), a.getFilePath(), a.getSizeBytes(), a.getCreatedAt());
    }
}
