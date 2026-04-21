package com.viewer.projects.dto;

import java.util.UUID;

public record AssignmentResponse(
    UUID projectId,
    UUID userId,
    String username,
    String role
) {}
