package com.viewer.drawings.dto;

import java.util.List;

public record BatchImportResponse(
    List<FileImportResult> results,
    int acceptedCount,
    int rejectedCount
) {
    public static BatchImportResponse from(List<FileImportResult> results) {
        int accepted = (int) results.stream().filter(r -> r.status() == ImportStatus.ACCEPTED).count();
        return new BatchImportResponse(results, accepted, results.size() - accepted);
    }
}
