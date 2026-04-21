package com.viewer.viewer.dto;

import java.math.BigDecimal;
import java.util.List;

public final class ViewerStateRequests {

    public record Update(
        Integer zoomPercent,
        Double panX,
        Double panY,
        Integer rotationDegrees,
        List<String> hiddenLayers,
        Boolean snapEnabled
    ) {}

    public record Point(BigDecimal x, BigDecimal y) {}

    public record Measure(Point pointA, Point pointB) {}

    private ViewerStateRequests() {}
}
