package com.viewer.viewer.dto;

import java.math.BigDecimal;

public record MeasureResponse(String distanceText, String unit, BigDecimal rawDistance) {}
