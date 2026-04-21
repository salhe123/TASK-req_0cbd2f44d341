package com.viewer.backup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface BackupArchiveRepository extends JpaRepository<BackupArchive, UUID> {
    List<BackupArchive> findAllByOrderByCreatedAtDesc();
}
