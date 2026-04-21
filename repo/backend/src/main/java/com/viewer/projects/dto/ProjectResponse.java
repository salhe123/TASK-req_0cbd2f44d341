package com.viewer.projects.dto;

import com.viewer.projects.Project;

import java.time.Instant;
import java.util.UUID;

public record ProjectResponse(
    UUID id,
    String name,
    String description,
    String defaultUnit,
    int retentionDays,
    boolean retentionEnabled,
    Instant createdAt,
    UUID createdBy
) {
    public static ProjectResponse from(Project p) {
        return new ProjectResponse(
            p.getId(),
            p.getName(),
            p.getDescription(),
            p.getDefaultUnit(),
            p.getRetentionDays(),
            p.isRetentionEnabled(),
            p.getCreatedAt(),
            p.getCreatedBy()
        );
    }
}
