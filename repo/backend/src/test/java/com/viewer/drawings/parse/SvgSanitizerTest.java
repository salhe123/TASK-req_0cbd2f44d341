package com.viewer.drawings.parse;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards the active-content stripping rules in {@link SvgSanitizer}.
 * Regressions here would open a stored-XSS vector on the compare / viewer
 * panes, so the assertions are deliberately strict about what must NOT
 * appear in the output.
 */
class SvgSanitizerTest {

    @Test
    void stripsScriptElements() {
        String input = "<svg xmlns=\"http://www.w3.org/2000/svg\">"
            + "<script>alert(1)</script>"
            + "<rect width=\"10\" height=\"10\"/></svg>";
        String out = asString(SvgSanitizer.sanitize(input.getBytes(StandardCharsets.UTF_8)));
        assertFalse(out.toLowerCase().contains("<script"), "script element must be removed");
        assertTrue(out.contains("<rect"), "benign geometry must survive");
    }

    @Test
    void stripsOnEventAttributes() {
        String input = "<svg xmlns=\"http://www.w3.org/2000/svg\">"
            + "<rect onclick=\"alert(1)\" onmouseover=\"evil()\" width=\"10\" height=\"10\"/>"
            + "</svg>";
        String out = asString(SvgSanitizer.sanitize(input.getBytes(StandardCharsets.UTF_8)));
        assertFalse(out.toLowerCase().contains("onclick"));
        assertFalse(out.toLowerCase().contains("onmouseover"));
        assertTrue(out.contains("<rect"));
    }

    @Test
    void stripsJavascriptHref() {
        String input = "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">"
            + "<a xlink:href=\"javascript:alert(1)\"><rect width=\"10\" height=\"10\"/></a>"
            + "</svg>";
        String out = asString(SvgSanitizer.sanitize(input.getBytes(StandardCharsets.UTF_8)));
        assertFalse(out.toLowerCase().contains("javascript:"));
    }

    @Test
    void stripsExternalHref() {
        String input = "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">"
            + "<image xlink:href=\"https://evil.example/payload.svg\" width=\"10\" height=\"10\"/>"
            + "</svg>";
        String out = asString(SvgSanitizer.sanitize(input.getBytes(StandardCharsets.UTF_8)));
        assertFalse(out.contains("evil.example"),
            "external href must be stripped so the render pane never fetches off-origin content");
    }

    @Test
    void preservesSameDocumentFragmentHref() {
        String input = "<svg xmlns=\"http://www.w3.org/2000/svg\" xmlns:xlink=\"http://www.w3.org/1999/xlink\">"
            + "<defs><rect id=\"r1\" width=\"10\" height=\"10\"/></defs>"
            + "<use xlink:href=\"#r1\"/></svg>";
        String out = asString(SvgSanitizer.sanitize(input.getBytes(StandardCharsets.UTF_8)));
        assertTrue(out.contains("#r1"),
            "same-document fragment references are safe and must survive sanitisation");
    }

    @Test
    void stripsForeignObject() {
        String input = "<svg xmlns=\"http://www.w3.org/2000/svg\">"
            + "<foreignObject width=\"10\" height=\"10\">"
            + "<div xmlns=\"http://www.w3.org/1999/xhtml\"><iframe src=\"javascript:alert(1)\"/></div>"
            + "</foreignObject></svg>";
        String out = asString(SvgSanitizer.sanitize(input.getBytes(StandardCharsets.UTF_8)));
        assertFalse(out.toLowerCase().contains("foreignobject"));
        assertFalse(out.toLowerCase().contains("<iframe"));
    }

    @Test
    void preservesDataLayerGroupingForViewerToggles() {
        String input = "<svg xmlns=\"http://www.w3.org/2000/svg\">"
            + "<g data-layer=\"WALLS\"><rect width=\"10\" height=\"10\"/></g>"
            + "</svg>";
        String out = asString(SvgSanitizer.sanitize(input.getBytes(StandardCharsets.UTF_8)));
        assertTrue(out.contains("data-layer=\"WALLS\""),
            "layer grouping the Angular viewer uses for toggles must be preserved");
    }

    @Test
    void malformedInputYieldsSafePlaceholder() {
        String out = asString(SvgSanitizer.sanitize("not-xml".getBytes(StandardCharsets.UTF_8)));
        assertTrue(out.contains("<svg"), "placeholder must still be a valid SVG");
        assertFalse(out.toLowerCase().contains("<script"));
    }

    private static String asString(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }
}
