package com.viewer.markups;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "markups")
public class Markup {

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(name = "drawing_revision_id", nullable = false, columnDefinition = "uuid")
    private UUID drawingRevisionId;

    @Column(name = "author_user_id", columnDefinition = "uuid")
    private UUID authorUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MarkupType type;

    @Column(name = "geometry_json", nullable = false, columnDefinition = "jsonb")
    private String geometryJson;

    @Column(name = "note_text", columnDefinition = "text")
    private String noteText;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MarkupColor color;

    @Column(name = "copied_from_markup_id", columnDefinition = "uuid")
    private UUID copiedFromMarkupId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getDrawingRevisionId() { return drawingRevisionId; }
    public void setDrawingRevisionId(UUID drawingRevisionId) { this.drawingRevisionId = drawingRevisionId; }

    public UUID getAuthorUserId() { return authorUserId; }
    public void setAuthorUserId(UUID authorUserId) { this.authorUserId = authorUserId; }

    public MarkupType getType() { return type; }
    public void setType(MarkupType type) { this.type = type; }

    public String getGeometryJson() { return geometryJson; }
    public void setGeometryJson(String geometryJson) { this.geometryJson = geometryJson; }

    public String getNoteText() { return noteText; }
    public void setNoteText(String noteText) { this.noteText = noteText; }

    public MarkupColor getColor() { return color; }
    public void setColor(MarkupColor color) { this.color = color; }

    public UUID getCopiedFromMarkupId() { return copiedFromMarkupId; }
    public void setCopiedFromMarkupId(UUID copiedFromMarkupId) { this.copiedFromMarkupId = copiedFromMarkupId; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public Instant getDeletedAt() { return deletedAt; }
    public void setDeletedAt(Instant deletedAt) { this.deletedAt = deletedAt; }

    public boolean isDeleted() { return deletedAt != null; }
}
