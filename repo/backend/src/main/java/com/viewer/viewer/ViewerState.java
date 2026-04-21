package com.viewer.viewer;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "viewer_states")
@IdClass(ViewerStateId.class)
public class ViewerState {

    @Id
    @Column(name = "user_id", columnDefinition = "uuid")
    private UUID userId;

    @Id
    @Column(name = "drawing_id", columnDefinition = "uuid")
    private UUID drawingId;

    @Column(name = "zoom_percent", nullable = false)
    private int zoomPercent = 100;

    @Column(name = "pan_x", nullable = false)
    private double panX = 0;

    @Column(name = "pan_y", nullable = false)
    private double panY = 0;

    @Column(name = "rotation_degrees", nullable = false)
    private int rotationDegrees = 0;

    @Column(name = "hidden_layers", nullable = false, columnDefinition = "jsonb")
    private String hiddenLayersJson = "[]";

    @Column(name = "snap_enabled", nullable = false)
    private boolean snapEnabled = false;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public UUID getDrawingId() { return drawingId; }
    public void setDrawingId(UUID drawingId) { this.drawingId = drawingId; }

    public int getZoomPercent() { return zoomPercent; }
    public void setZoomPercent(int zoomPercent) { this.zoomPercent = zoomPercent; }

    public double getPanX() { return panX; }
    public void setPanX(double panX) { this.panX = panX; }

    public double getPanY() { return panY; }
    public void setPanY(double panY) { this.panY = panY; }

    public int getRotationDegrees() { return rotationDegrees; }
    public void setRotationDegrees(int rotationDegrees) { this.rotationDegrees = rotationDegrees; }

    public String getHiddenLayersJson() { return hiddenLayersJson; }
    public void setHiddenLayersJson(String hiddenLayersJson) { this.hiddenLayersJson = hiddenLayersJson; }

    public boolean isSnapEnabled() { return snapEnabled; }
    public void setSnapEnabled(boolean snapEnabled) { this.snapEnabled = snapEnabled; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
