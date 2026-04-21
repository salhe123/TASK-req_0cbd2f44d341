package com.viewer.markups;

import com.fasterxml.jackson.databind.JsonNode;
import com.viewer.common.ApiException;
import com.viewer.common.ErrorCodes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Enforces the type-specific rules in plan.md §6 table:
 *   PIN            — {x, y};   note ≤ 500;  color must be RED
 *   SKETCH         — {strokeWidth, points};  ≤ 2000 points; palette colour
 *   HIGHLIGHT_RECT — {x, y, width, height};  palette colour (width/height &gt; 0)
 */
@Component
public class MarkupValidator {

    public static final int MAX_PIN_NOTE_LENGTH = 500;
    public static final int MAX_SKETCH_POINTS = 2000;

    public void validate(MarkupType type, MarkupColor color, String noteText, JsonNode geometry) {
        if (type == null) throw bad("type is required");
        if (color == null) throw bad("color is required");
        if (geometry == null || geometry.isNull()) throw bad("geometry is required");

        switch (type) {
            case PIN -> validatePin(color, noteText, geometry);
            case SKETCH -> validateSketch(color, geometry);
            case HIGHLIGHT_RECT -> validateRect(color, geometry);
        }
    }

    private void validatePin(MarkupColor color, String noteText, JsonNode g) {
        if (color != MarkupColor.RED) {
            throw bad("PIN color must be RED");
        }
        if (noteText != null && noteText.length() > MAX_PIN_NOTE_LENGTH) {
            throw bad("PIN note must be <= " + MAX_PIN_NOTE_LENGTH + " characters");
        }
        if (!g.has("x") || !g.has("y") || !g.get("x").isNumber() || !g.get("y").isNumber()) {
            throw bad("PIN geometry requires numeric x and y");
        }
    }

    private void validateSketch(MarkupColor color, JsonNode g) {
        if (!MarkupColor.PALETTE.contains(color)) {
            throw bad("SKETCH color must be one of " + MarkupColor.PALETTE);
        }
        JsonNode strokeWidth = g.get("strokeWidth");
        if (strokeWidth == null || !strokeWidth.isNumber() || strokeWidth.doubleValue() <= 0) {
            throw bad("SKETCH strokeWidth must be a positive number");
        }
        JsonNode points = g.get("points");
        if (points == null || !points.isArray()) {
            throw bad("SKETCH points must be an array");
        }
        if (points.size() == 0) {
            throw bad("SKETCH points cannot be empty");
        }
        if (points.size() > MAX_SKETCH_POINTS) {
            throw bad("SKETCH cannot have more than " + MAX_SKETCH_POINTS + " points");
        }
        for (JsonNode p : points) {
            if (!p.has("x") || !p.has("y") || !p.get("x").isNumber() || !p.get("y").isNumber()) {
                throw bad("SKETCH point must have numeric x and y");
            }
        }
    }

    private void validateRect(MarkupColor color, JsonNode g) {
        if (!MarkupColor.PALETTE.contains(color)) {
            throw bad("HIGHLIGHT_RECT color must be one of " + MarkupColor.PALETTE);
        }
        for (String k : new String[]{"x", "y", "width", "height"}) {
            JsonNode v = g.get(k);
            if (v == null || !v.isNumber()) {
                throw bad("HIGHLIGHT_RECT geometry requires numeric " + k);
            }
        }
        if (g.get("width").doubleValue() <= 0 || g.get("height").doubleValue() <= 0) {
            throw bad("HIGHLIGHT_RECT width and height must be positive");
        }
    }

    private static ApiException bad(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCodes.VALIDATION_FAILED, message);
    }
}
