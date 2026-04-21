package com.viewer.drawings.parse;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SvgInspectorTest {

    @Test
    void validSvgWithTitleIsAccepted() {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"100\">" +
            "<title>A-102</title><rect width=\"10\" height=\"10\"/></svg>";
        SvgInspector.SvgMetadata out = SvgInspector.inspect(svg);
        assertTrue(out.valid());
        assertEquals("A-102", out.title());
    }

    @Test
    void validSvgWithoutTitleHasNullTitle() {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\" height=\"10\"/>";
        SvgInspector.SvgMetadata out = SvgInspector.inspect(svg);
        assertTrue(out.valid());
        assertNull(out.title());
    }

    @Test
    void nonSvgRootIsRejected() {
        String html = "<html><body><svg/></body></html>";
        SvgInspector.SvgMetadata out = SvgInspector.inspect(html);
        assertFalse(out.valid());
    }

    @Test
    void malformedXmlIsRejected() {
        SvgInspector.SvgMetadata out = SvgInspector.inspect("this is not xml");
        assertFalse(out.valid());
    }

    @Test
    void doctypeBasedXxeIsBlocked() {
        String xxe = "<?xml version=\"1.0\"?>" +
            "<!DOCTYPE svg [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>" +
            "<svg xmlns=\"http://www.w3.org/2000/svg\"><title>&xxe;</title></svg>";
        SvgInspector.SvgMetadata out = SvgInspector.inspect(xxe);
        assertFalse(out.valid(), "DOCTYPE-based XXE must be rejected");
    }

    @Test
    void byteArrayInputIsSupported() {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><title>X</title></svg>";
        SvgInspector.SvgMetadata out = SvgInspector.inspect(svg.getBytes());
        assertTrue(out.valid());
        assertEquals("X", out.title());
    }

    @Test
    void emptyInputIsRejected() {
        assertFalse(SvgInspector.inspect(new byte[0]).valid());
    }
}
