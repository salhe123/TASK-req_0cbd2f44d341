package com.viewer.viewer.dto;

import com.viewer.drawings.DrawingLayer;

import java.util.UUID;

public record LayerResponse(
    UUID id,
    String name,
    int colorRgb,
    boolean defaultVisible
) {
    public static LayerResponse from(DrawingLayer l) {
        return new LayerResponse(l.getId(), l.getLayerName(), l.getColorRgb(), l.isDefaultVisible());
    }
}
