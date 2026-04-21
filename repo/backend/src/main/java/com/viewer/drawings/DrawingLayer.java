package com.viewer.drawings;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "drawing_layers")
public class DrawingLayer {

    @Id
    @GeneratedValue
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(name = "drawing_revision_id", nullable = false, columnDefinition = "uuid")
    private UUID drawingRevisionId;

    @Column(name = "layer_name", nullable = false, length = 255)
    private String layerName;

    @Column(name = "color_rgb", nullable = false)
    private int colorRgb;

    @Column(name = "default_visible", nullable = false)
    private boolean defaultVisible = true;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public UUID getDrawingRevisionId() { return drawingRevisionId; }
    public void setDrawingRevisionId(UUID drawingRevisionId) { this.drawingRevisionId = drawingRevisionId; }

    public String getLayerName() { return layerName; }
    public void setLayerName(String layerName) { this.layerName = layerName; }

    public int getColorRgb() { return colorRgb; }
    public void setColorRgb(int colorRgb) { this.colorRgb = colorRgb; }

    public boolean isDefaultVisible() { return defaultVisible; }
    public void setDefaultVisible(boolean defaultVisible) { this.defaultVisible = defaultVisible; }
}
