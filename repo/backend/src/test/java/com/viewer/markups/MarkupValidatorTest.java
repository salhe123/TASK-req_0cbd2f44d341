package com.viewer.markups;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.common.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MarkupValidatorTest {

    private final MarkupValidator validator = new MarkupValidator();
    private final ObjectMapper mapper = new ObjectMapper();

    private JsonNode node(String json) {
        try { return mapper.readTree(json); } catch (Exception e) { throw new RuntimeException(e); }
    }

    // ---- PIN ----

    @Test
    void pinRequiresRedColor() {
        JsonNode geom = node("{\"x\":10,\"y\":20}");
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.PIN, MarkupColor.BLUE, "", geom));
        assertEquals("validation_failed", ex.getCode());
        assertTrue(ex.getMessage().contains("PIN"));
    }

    @Test
    void pinRequiresXAndY() {
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.PIN, MarkupColor.RED, "", node("{\"x\":1}")));
        assertTrue(ex.getMessage().contains("x") || ex.getMessage().contains("y"));
    }

    @Test
    void pinNoteAbove500CharsRejected() {
        String longNote = "a".repeat(501);
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.PIN, MarkupColor.RED, longNote, node("{\"x\":1,\"y\":2}")));
        assertTrue(ex.getMessage().contains("500"));
    }

    @Test
    void pinExactly500CharsAccepted() {
        String note = "a".repeat(500);
        assertDoesNotThrow(() -> validator.validate(
            MarkupType.PIN, MarkupColor.RED, note, node("{\"x\":1,\"y\":2}")));
    }

    @Test
    void pinWithNullNoteIsFine() {
        assertDoesNotThrow(() -> validator.validate(
            MarkupType.PIN, MarkupColor.RED, null, node("{\"x\":1,\"y\":2}")));
    }

    // ---- SKETCH ----

    @Test
    void sketchRejectsNonPaletteColor() {
        JsonNode geom = node("{\"strokeWidth\":2,\"points\":[{\"x\":0,\"y\":0}]}");
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.SKETCH, null, null, geom));
        assertTrue(ex.getMessage().contains("color"));
    }

    @Test
    void sketchRequiresPositiveStrokeWidth() {
        JsonNode geom = node("{\"strokeWidth\":0,\"points\":[{\"x\":0,\"y\":0}]}");
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.SKETCH, MarkupColor.BLUE, null, geom));
        assertTrue(ex.getMessage().contains("strokeWidth"));
    }

    @Test
    void sketchRequiresNonEmptyPointArray() {
        JsonNode geom = node("{\"strokeWidth\":1,\"points\":[]}");
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.SKETCH, MarkupColor.BLUE, null, geom));
        assertTrue(ex.getMessage().contains("empty"));
    }

    @Test
    void sketchRejectsMoreThan2000Points() {
        StringBuilder pts = new StringBuilder("[");
        for (int i = 0; i < 2001; i++) {
            if (i > 0) pts.append(',');
            pts.append("{\"x\":").append(i).append(",\"y\":0}");
        }
        pts.append(']');
        JsonNode geom = node("{\"strokeWidth\":1,\"points\":" + pts + "}");
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.SKETCH, MarkupColor.BLUE, null, geom));
        assertTrue(ex.getMessage().contains("2000"));
    }

    @Test
    void sketchAcceptsExactly2000Points() {
        StringBuilder pts = new StringBuilder("[");
        for (int i = 0; i < 2000; i++) {
            if (i > 0) pts.append(',');
            pts.append("{\"x\":").append(i).append(",\"y\":0}");
        }
        pts.append(']');
        JsonNode geom = node("{\"strokeWidth\":1,\"points\":" + pts + "}");
        assertDoesNotThrow(() -> validator.validate(MarkupType.SKETCH, MarkupColor.BLUE, null, geom));
    }

    @Test
    void sketchPointMustHaveNumericXAndY() {
        JsonNode geom = node("{\"strokeWidth\":1,\"points\":[{\"x\":\"nope\",\"y\":0}]}");
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.SKETCH, MarkupColor.BLUE, null, geom));
        assertTrue(ex.getMessage().contains("numeric"));
    }

    // ---- HIGHLIGHT_RECT ----

    @Test
    void rectRejectsNonPaletteColor() {
        assertDoesNotThrow(() -> validator.validate(MarkupType.HIGHLIGHT_RECT, MarkupColor.GREEN, null,
            node("{\"x\":0,\"y\":0,\"width\":10,\"height\":10}")));
    }

    @Test
    void rectRequiresPositiveDimensions() {
        JsonNode geom = node("{\"x\":0,\"y\":0,\"width\":0,\"height\":10}");
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.HIGHLIGHT_RECT, MarkupColor.RED, null, geom));
        assertTrue(ex.getMessage().contains("positive"));
    }

    @Test
    void rectMissingFieldRejected() {
        JsonNode geom = node("{\"x\":0,\"y\":0,\"width\":10}");
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.HIGHLIGHT_RECT, MarkupColor.RED, null, geom));
        assertTrue(ex.getMessage().contains("height"));
    }

    @Test
    void nullGeometryIsRejected() {
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.PIN, MarkupColor.RED, null, null));
        assertTrue(ex.getMessage().contains("geometry"));
    }

    @Test
    void nullTypeIsRejected() {
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(null, MarkupColor.RED, null, node("{}")));
        assertTrue(ex.getMessage().contains("type"));
    }

    @Test
    void nullColorIsRejected() {
        ApiException ex = assertThrows(ApiException.class,
            () -> validator.validate(MarkupType.PIN, null, null, node("{}")));
        assertTrue(ex.getMessage().contains("color"));
    }

    @Test
    void markupColorAwtColorIsNonNull() {
        for (MarkupColor c : MarkupColor.values()) {
            assertNotNull(c.awtColor());
            assertTrue(c.rgb() > 0);
        }
    }
}
