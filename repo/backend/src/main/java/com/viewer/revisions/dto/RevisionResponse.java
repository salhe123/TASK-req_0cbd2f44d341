package com.viewer.revisions.dto;

import com.viewer.drawings.DrawingRevision;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

public record RevisionResponse(
    UUID id,
    UUID drawingId,
    int revisionNumber,
    String fileSha256,
    Instant uploadedAt,
    String uploadedAtFormatted,
    UUID uploadedBy,
    String status,
    String fileUrl,
    String thumbnailUrl,
    Instant softDeletedAt
) {
    private static final DateTimeFormatter US_DATE =
        DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US).withZone(ZoneOffset.UTC);

    public static RevisionResponse from(DrawingRevision r) {
        String baseUrl = "/api/drawings/" + r.getDrawingId() + "/revisions/" + r.getId();
        String formatted = r.getUploadedAt() == null ? null : US_DATE.format(r.getUploadedAt());
        return new RevisionResponse(
            r.getId(), r.getDrawingId(), r.getRevisionNumber(),
            r.getFileSha256(), r.getUploadedAt(), formatted, r.getUploadedBy(),
            r.getStatus().name(),
            baseUrl + "/file",
            baseUrl + "/thumbnail",
            r.getSoftDeletedAt()
        );
    }
}
