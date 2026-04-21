package com.viewer.drawings.dto;

import com.viewer.drawings.Drawing;
import com.viewer.drawings.DrawingRevision;

import java.util.UUID;

public record DrawingResponse(
    UUID id,
    UUID projectId,
    String sheetNumber,
    String title,
    String discipline,
    String sheetSize,
    String nativeUnit,
    double scaleFactor,
    UUID latestRevisionId,
    Integer latestRevisionNumber,
    String thumbnailUrl,
    String fileUrl
) {
    public static DrawingResponse from(Drawing d) {
        return from(d, null);
    }

    public static DrawingResponse from(Drawing d, DrawingRevision latest) {
        String title = d.getTitle() != null ? d.getTitle() : d.getSheetNumber();
        UUID revId = latest != null ? latest.getId() : null;
        Integer revNum = latest != null ? latest.getRevisionNumber() : null;
        String baseUrl = latest != null
            ? "/api/drawings/" + d.getId() + "/revisions/" + revId
            : null;
        return new DrawingResponse(
            d.getId(), d.getProjectId(), d.getSheetNumber(),
            title, d.getDiscipline(), d.getSheetSize(),
            d.getNativeUnit() != null ? d.getNativeUnit().name() : "UNITLESS",
            d.getScaleFactor(),
            revId, revNum,
            baseUrl == null ? null : baseUrl + "/thumbnail",
            baseUrl == null ? null : baseUrl + "/file"
        );
    }

    public record MetadataUpdate(String title, String discipline, String sheetSize, Double scaleFactor) {}
}
