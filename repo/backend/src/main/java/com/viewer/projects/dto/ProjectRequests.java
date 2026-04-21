package com.viewer.projects.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class ProjectRequests {

    public record Create(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 4000) String description,
        @Size(max = 20) String defaultUnit,
        @Min(30) @Max(3650) Integer retentionDays,
        Boolean retentionEnabled
    ) {}

    public record Update(
        @Size(max = 255) String name,
        @Size(max = 4000) String description,
        @Size(max = 20) String defaultUnit,
        @Min(30) @Max(3650) Integer retentionDays,
        Boolean retentionEnabled
    ) {}

    public record AssignmentCreate(
        @NotBlank String userId
    ) {}

    private ProjectRequests() {}
}
