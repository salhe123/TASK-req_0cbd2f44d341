package com.viewer.viewer.dto;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.viewer.ViewerState;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

public record ViewerStateResponse(
    UUID drawingId,
    int zoomPercent,
    double panX,
    double panY,
    int rotationDegrees,
    List<String> hiddenLayers,
    boolean snapEnabled,
    String updatedAt
) {
    public static ViewerStateResponse from(ViewerState state, ObjectMapper mapper) {
        List<String> layers = List.of();
        try {
            String json = state.getHiddenLayersJson();
            if (json != null && !json.isBlank()) {
                layers = mapper.readValue(json, new TypeReference<List<String>>() {});
            }
        } catch (IOException ignored) {}
        return new ViewerStateResponse(
            state.getDrawingId(),
            state.getZoomPercent(),
            state.getPanX(),
            state.getPanY(),
            state.getRotationDegrees(),
            layers,
            state.isSnapEnabled(),
            state.getUpdatedAt().toString()
        );
    }
}
