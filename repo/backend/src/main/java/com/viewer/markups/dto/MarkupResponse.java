package com.viewer.markups.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.markups.Markup;

import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MarkupResponse(
    UUID id,
    UUID drawingRevisionId,
    UUID authorUserId,
    String type,
    JsonNode geometry,
    String noteText,
    String color,
    UUID copiedFromMarkupId,
    Instant createdAt,
    Instant updatedAt,
    Instant deletedAt
) {
    public static MarkupResponse from(Markup m, ObjectMapper mapper) {
        JsonNode geom;
        try { geom = mapper.readTree(m.getGeometryJson()); }
        catch (Exception ex) { geom = mapper.createObjectNode(); }
        return new MarkupResponse(
            m.getId(),
            m.getDrawingRevisionId(),
            m.getAuthorUserId(),
            m.getType().name(),
            geom,
            m.getNoteText(),
            m.getColor().name(),
            m.getCopiedFromMarkupId(),
            m.getCreatedAt(),
            m.getUpdatedAt(),
            m.getDeletedAt()
        );
    }
}
