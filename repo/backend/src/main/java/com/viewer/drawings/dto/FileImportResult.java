package com.viewer.drawings.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;
import java.util.UUID;

/**
 * Per-file result row returned by the batch-import endpoint. Null fields
 * are omitted from the JSON response (so an ACCEPTED row does not include
 * an empty "error" key, and a DUPLICATE_REVISION row does not include a
 * null "revisionNumber").
 *
 * {@code diagnostics} carries non-fatal observations — e.g. the count of
 * DXF entities the converter did not render ("SPLINE": 4, "INSERT": 12).
 * Operators see this in the import summary so they know when a file
 * contains geometry the current converter does not support.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FileImportResult(
    String filename,
    ImportStatus status,
    UUID drawingId,
    UUID revisionId,
    Integer revisionNumber,
    Integer existingRevisionNumber,
    String error,
    Map<String, Integer> diagnostics
) {
    public static FileImportResult accepted(String filename, UUID drawingId, UUID revisionId, int revisionNumber) {
        return new FileImportResult(filename, ImportStatus.ACCEPTED, drawingId, revisionId, revisionNumber, null, null, null);
    }

    public static FileImportResult accepted(String filename, UUID drawingId, UUID revisionId, int revisionNumber,
                                            Map<String, Integer> diagnostics) {
        Map<String, Integer> d = (diagnostics == null || diagnostics.isEmpty()) ? null : diagnostics;
        return new FileImportResult(filename, ImportStatus.ACCEPTED, drawingId, revisionId, revisionNumber, null, null, d);
    }

    public static FileImportResult duplicate(String filename, UUID drawingId, int existingRevisionNumber) {
        return new FileImportResult(filename, ImportStatus.DUPLICATE_REVISION, drawingId, null, null, existingRevisionNumber, null, null);
    }

    public static FileImportResult invalidFormat(String filename, String message) {
        return new FileImportResult(filename, ImportStatus.INVALID_FORMAT, null, null, null, null, message, null);
    }

    public static FileImportResult revisionLimit(String filename, UUID drawingId, String message) {
        return new FileImportResult(filename, ImportStatus.REVISION_LIMIT_EXCEEDED, drawingId, null, null, null, message, null);
    }

    public static FileImportResult error(String filename, String message) {
        return new FileImportResult(filename, ImportStatus.ERROR, null, null, null, null, message, null);
    }
}
