package com.viewer.markups.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

public final class MarkupRequests {

    public record Create(
        String type,
        JsonNode geometry,
        String noteText,
        String color
    ) {}

    public record Update(
        JsonNode geometry,
        String noteText,
        String color
    ) {}

    public record CopyToRevision(
        UUID targetRevisionId,
        List<UUID> markupIds
    ) {}

    public record ExportPng(
        List<String> visibleLayers,
        Boolean includeMarkups,
        Integer zoomPercent,
        Integer rotationDegrees
    ) {}

    private MarkupRequests() {}
}
