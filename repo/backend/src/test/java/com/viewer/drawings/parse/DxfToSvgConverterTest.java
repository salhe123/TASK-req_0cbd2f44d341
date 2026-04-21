package com.viewer.drawings.parse;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DxfToSvgConverterTest {

    @Test
    void convertsLineEntityIntoSvgLine() {
        String dxf = join(
            "0","SECTION", "2","ENTITIES",
            "0","LINE",
            "8","WALLS",
            "10","0",
            "20","0",
            "11","100",
            "21","50",
            "0","ENDSEC",
            "0","EOF"
        );
        DxfToSvgConverter.Result r = DxfToSvgConverter.convert(dxf);
        assertEquals(1, r.entityCount());
        assertTrue(r.svg().contains("<svg "));
        assertTrue(r.svg().contains("data-layer=\"WALLS\""));
        assertTrue(r.svg().contains("<line "));
    }

    @Test
    void convertsCircleEntity() {
        String dxf = join(
            "0","CIRCLE", "8","DOORS", "10","50", "20","50", "40","25",
            "0","EOF");
        DxfToSvgConverter.Result r = DxfToSvgConverter.convert(dxf);
        assertTrue(r.svg().contains("<circle"));
        assertTrue(r.svg().contains("data-layer=\"DOORS\""));
    }

    @Test
    void groupsEntitiesByLayerForToggleSupport() {
        String dxf = join(
            "0","LINE","8","WALLS","10","0","20","0","11","10","21","10",
            "0","LINE","8","DOORS","10","0","20","0","11","5","21","5",
            "0","EOF");
        String svg = DxfToSvgConverter.convert(dxf).svg();
        // One <g> per layer — this is what the SPA relies on to hide/show
        // layers without re-requesting the file.
        assertTrue(svg.contains("data-layer=\"WALLS\""));
        assertTrue(svg.contains("data-layer=\"DOORS\""));
        int gCount = svg.split("<g ", -1).length - 1;
        assertEquals(2, gCount, "expected one <g> per distinct layer");
    }

    @Test
    void ignoresUnsupportedEntitiesWithoutCrashingAndReportsSkippedCounts() {
        String dxf = join(
            "0","SPLINE","8","X","10","0","20","0",   // unsupported — counted as skipped
            "0","SPLINE","8","X","10","1","20","1",
            "0","HATCH","8","X","10","0","20","0",
            "0","LINE","8","WALLS","10","0","20","0","11","1","21","1",
            "0","EOF");
        DxfToSvgConverter.Result r = DxfToSvgConverter.convert(dxf);
        assertEquals(1, r.entityCount());
        assertTrue(r.svg().contains("<line "));
        // Operators need to see *what* got dropped so they can decide
        // whether to re-export the DXF or accept the subset.
        assertEquals(Integer.valueOf(2), r.skippedEntities().get("SPLINE"));
        assertEquals(Integer.valueOf(1), r.skippedEntities().get("HATCH"));
    }

    @Test
    void convertsTextEntity() {
        String dxf = join(
            "0","TEXT","8","NOTES","10","100","20","50","40","2.5","1","Section A",
            "0","EOF");
        DxfToSvgConverter.Result r = DxfToSvgConverter.convert(dxf);
        assertEquals(1, r.entityCount());
        assertTrue(r.svg().contains("<text "), "TEXT entity must render as an SVG <text> node");
        assertTrue(r.svg().contains("Section A"));
    }

    @Test
    void convertsEllipseEntity() {
        String dxf = join(
            "0","ELLIPSE","8","FIXTURES",
            "10","0","20","0","11","10","21","0","40","0.5","41","0","42","6.28318",
            "0","EOF");
        DxfToSvgConverter.Result r = DxfToSvgConverter.convert(dxf);
        assertEquals(1, r.entityCount());
        assertTrue(r.svg().contains("<ellipse"));
    }

    @Test
    void convertsSolidAsFilledPolygon() {
        String dxf = join(
            "0","SOLID","8","FLOOR",
            "10","0","20","0",
            "11","10","21","0",
            "12","10","22","10",
            "13","0","23","10",
            "0","EOF");
        DxfToSvgConverter.Result r = DxfToSvgConverter.convert(dxf);
        assertEquals(1, r.entityCount());
        assertTrue(r.svg().contains("<polygon"));
    }

    @Test
    void emptyDxfYieldsValidEmptySvg() {
        String svg = DxfToSvgConverter.convert("0\nEOF\n").svg();
        assertTrue(svg.startsWith("<svg "));
        assertTrue(svg.endsWith("</svg>"));
    }

    private static String join(String... tokens) {
        return String.join("\n", tokens) + "\n";
    }
}
