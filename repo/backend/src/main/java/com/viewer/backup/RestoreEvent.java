package com.viewer.backup;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "restore_events")
public class RestoreEvent {

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(name = "archive_id", columnDefinition = "uuid")
    private UUID archiveId;

    @Column(name = "administrator_user_id", columnDefinition = "uuid")
    private UUID administratorUserId;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(length = 20)
    private String outcome;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getArchiveId() { return archiveId; }
    public void setArchiveId(UUID archiveId) { this.archiveId = archiveId; }

    public UUID getAdministratorUserId() { return administratorUserId; }
    public void setAdministratorUserId(UUID administratorUserId) { this.administratorUserId = administratorUserId; }

    public Instant getStartedAt() { return startedAt; }
    public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }

    public Instant getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Instant finishedAt) { this.finishedAt = finishedAt; }

    public String getOutcome() { return outcome; }
    public void setOutcome(String outcome) { this.outcome = outcome; }
}
