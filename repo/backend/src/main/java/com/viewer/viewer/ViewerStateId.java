package com.viewer.viewer;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

public class ViewerStateId implements Serializable {

    private UUID userId;
    private UUID drawingId;

    public ViewerStateId() {}

    public ViewerStateId(UUID userId, UUID drawingId) {
        this.userId = userId;
        this.drawingId = drawingId;
    }

    public UUID getUserId() { return userId; }
    public void setUserId(UUID userId) { this.userId = userId; }

    public UUID getDrawingId() { return drawingId; }
    public void setDrawingId(UUID drawingId) { this.drawingId = drawingId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ViewerStateId that)) return false;
        return Objects.equals(userId, that.userId) && Objects.equals(drawingId, that.drawingId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(userId, drawingId);
    }
}
