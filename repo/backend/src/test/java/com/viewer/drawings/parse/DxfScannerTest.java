package com.viewer.drawings.parse;

import com.viewer.drawings.NativeUnit;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DxfScannerTest {

    @Test
    void validDxfHeaderIsDetected() {
        DxfScanner s = new DxfScanner(sampleDxf("AC1021", null, "4", List.of()));
        assertTrue(s.isValidAscii());
    }

    @Test
    void missingAcadverIsRejected() {
        String content = "0\nSECTION\n2\nENTITIES\n0\nENDSEC\n0\nEOF\n";
        DxfScanner s = new DxfScanner(content);
        assertFalse(s.isValidAscii());
    }

    @Test
    void missingEndsecIsRejected() {
        String content = "0\nSECTION\n2\nHEADER\n9\n$ACADVER\n1\nAC1021\n0\nEOF\n";
        DxfScanner s = new DxfScanner(content);
        assertFalse(s.isValidAscii());
    }

    @Test
    void sheetNameHeaderIsExtracted() {
        DxfScanner s = new DxfScanner(sampleDxf("AC1021", "A-101", "4", List.of()));
        assertEquals("A-101", s.sheetName().orElseThrow());
    }

    @Test
    void scaleFactorFromDimScaleHeader() {
        String content = "0\nSECTION\n2\nHEADER\n"
            + "9\n$ACADVER\n1\nAC1021\n"
            + "9\n$DIMSCALE\n40\n50.0\n"
            + "0\nENDSEC\n0\nEOF\n";
        DxfScanner s = new DxfScanner(content);
        assertEquals(50.0, s.scaleFactor().orElseThrow(), 1e-9,
            "measurement scale must come from $DIMSCALE when present");
    }

    @Test
    void scaleFactorFallsBackToCeltScale() {
        String content = "0\nSECTION\n2\nHEADER\n"
            + "9\n$ACADVER\n1\nAC1021\n"
            + "9\n$CELTSCALE\n40\n2.5\n"
            + "0\nENDSEC\n0\nEOF\n";
        DxfScanner s = new DxfScanner(content);
        assertEquals(2.5, s.scaleFactor().orElseThrow(), 1e-9);
    }

    @Test
    void scaleFactorAbsentReturnsEmpty() {
        DxfScanner s = new DxfScanner(sampleDxf("AC1021", null, "4", List.of()));
        assertTrue(s.scaleFactor().isEmpty(),
            "scaleFactor must be empty so the import leaves the 1.0 default in place");
    }

    @Test
    void nonPositiveScaleIsRejected() {
        String content = "0\nSECTION\n2\nHEADER\n"
            + "9\n$ACADVER\n1\nAC1021\n"
            + "9\n$DIMSCALE\n40\n0\n"
            + "0\nENDSEC\n0\nEOF\n";
        DxfScanner s = new DxfScanner(content);
        assertTrue(s.scaleFactor().isEmpty(),
            "zero/negative scale must not propagate; callers should keep the default");
    }

    @Test
    void sheetNameAbsentReturnsEmpty() {
        DxfScanner s = new DxfScanner(sampleDxf("AC1021", null, "4", List.of()));
        assertTrue(s.sheetName().isEmpty());
    }

    @Test
    void insUnitsMappedToFeetInchesForCodes1And2() {
        assertEquals(NativeUnit.FEET_INCHES,
            new DxfScanner(sampleDxf("AC1021", null, "1", List.of())).nativeUnit());
        assertEquals(NativeUnit.FEET_INCHES,
            new DxfScanner(sampleDxf("AC1021", null, "2", List.of())).nativeUnit());
    }

    @Test
    void insUnitsMappedToMetricMm() {
        assertEquals(NativeUnit.METRIC_MM,
            new DxfScanner(sampleDxf("AC1021", null, "4", List.of())).nativeUnit());
    }

    @Test
    void insUnitsMappedToMetricM() {
        assertEquals(NativeUnit.METRIC_M,
            new DxfScanner(sampleDxf("AC1021", null, "6", List.of())).nativeUnit());
    }

    @Test
    void insUnitsMissingDefaultsToUnitless() {
        DxfScanner s = new DxfScanner(sampleDxf("AC1021", "X", null, List.of()));
        assertEquals(NativeUnit.UNITLESS, s.nativeUnit());
    }

    @Test
    void insUnitsWithNonNumericValueFailsSafeToUnitless() {
        String content = "0\nSECTION\n2\nHEADER\n9\n$ACADVER\n1\nAC1021\n9\n$INSUNITS\n70\nnotanumber\n0\nENDSEC\n0\nEOF\n";
        DxfScanner s = new DxfScanner(content);
        assertEquals(NativeUnit.UNITLESS, s.nativeUnit());
    }

    @Test
    void layerTableIsExtractedWithColor() {
        List<DxfScanner.LayerInfo> layers = new DxfScanner(
            sampleDxf("AC1021", null, "4", List.of(
                new LayerSpec("WALLS", 1),
                new LayerSpec("DOORS", 3)))).layers();

        assertEquals(2, layers.size());
        assertEquals("WALLS", layers.get(0).name());
        assertEquals(0xFF0000, layers.get(0).colorRgb(), "ACI 1 = red");
        assertEquals("DOORS", layers.get(1).name());
        assertEquals(0x00FF00, layers.get(1).colorRgb(), "ACI 3 = green");
    }

    @Test
    void layerWithoutColorFallsBackToDefault() {
        String content =
            "0\nSECTION\n2\nHEADER\n9\n$ACADVER\n1\nAC1021\n0\nENDSEC\n" +
            "0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLAYER\n" +
            "0\nLAYER\n2\nMINIMAL\n" +
            "0\nENDTAB\n0\nENDSEC\n0\nEOF\n";
        List<DxfScanner.LayerInfo> layers = new DxfScanner(content).layers();
        assertEquals(1, layers.size());
        assertEquals("MINIMAL", layers.get(0).name());
        assertEquals(0xFFFFFF, layers.get(0).colorRgb(), "ACI 7 default = white");
    }

    @Test
    void aciRgbMappingCoversCommonColors() {
        assertEquals(0xFF0000, DxfScanner.aciToRgb(1));
        assertEquals(0xFFFF00, DxfScanner.aciToRgb(2));
        assertEquals(0x00FF00, DxfScanner.aciToRgb(3));
        assertEquals(0x00FFFF, DxfScanner.aciToRgb(4));
        assertEquals(0x0000FF, DxfScanner.aciToRgb(5));
        assertEquals(0xFF00FF, DxfScanner.aciToRgb(6));
        assertEquals(0xFFFFFF, DxfScanner.aciToRgb(7));
        assertEquals(0x808080, DxfScanner.aciToRgb(8));
        assertEquals(0xC0C0C0, DxfScanner.aciToRgb(9));
    }

    @Test
    void unknownAciReturnsNeutralGray() {
        assertEquals(0x999999, DxfScanner.aciToRgb(42));
    }

    @Test
    void malformedGroupCodesAbortParsingSafely() {
        String content = "not-a-code\nvalue\n0\nSECTION\n2\nHEADER\n";
        DxfScanner s = new DxfScanner(content);
        assertFalse(s.isValidAscii(), "must not accept malformed DXF");
    }

    @Test
    void dxfScannerAcceptsByteArrayConstructor() {
        byte[] bytes = sampleDxf("AC1021", null, "4", List.of()).getBytes();
        assertTrue(new DxfScanner(bytes).isValidAscii());
    }

    // ---- helpers ----
    private record LayerSpec(String name, int aci) {}

    private static String sampleDxf(String acadver, String sheetName, String insUnits, List<LayerSpec> layers) {
        StringBuilder b = new StringBuilder();
        b.append("0\nSECTION\n2\nHEADER\n");
        if (acadver != null) b.append("9\n$ACADVER\n1\n").append(acadver).append('\n');
        if (sheetName != null) b.append("9\n$SHEETNAME\n1\n").append(sheetName).append('\n');
        if (insUnits != null) b.append("9\n$INSUNITS\n70\n").append(insUnits).append('\n');
        b.append("0\nENDSEC\n");
        if (!layers.isEmpty()) {
            b.append("0\nSECTION\n2\nTABLES\n0\nTABLE\n2\nLAYER\n");
            for (LayerSpec ls : layers) {
                b.append("0\nLAYER\n2\n").append(ls.name()).append("\n");
                b.append("62\n").append(ls.aci()).append("\n");
            }
            b.append("0\nENDTAB\n0\nENDSEC\n");
        }
        b.append("0\nEOF\n");
        return b.toString();
    }
}
