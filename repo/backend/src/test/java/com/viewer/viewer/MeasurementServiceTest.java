package com.viewer.viewer;

import com.viewer.drawings.NativeUnit;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class MeasurementServiceTest {

    private final MeasurementService svc = new MeasurementService();

    @Test
    void pythagoreanTripleThreeFourFiveInInches() {
        MeasurementService.Result r = svc.measure(
            NativeUnit.FEET_INCHES, NativeUnit.FEET_INCHES,
            bd(0), bd(0), bd(3), bd(4));
        assertEquals("0' 5\"", r.distanceText());
        assertEquals("in", r.unit());
    }

    @Test
    void oneHundredFortySevenInchesFormatsAsTwelveFeetThreeInches() {
        String out = svc.formatFeetInches(bd(147));
        assertEquals("12' 3\"", out);
    }

    @Test
    void exampleFromPlanTwelveFeetThreeAndAHalfInches() {
        // 12' 3 1/2" = 147.5"
        String out = svc.formatFeetInches(bd("147.5"));
        assertEquals("12' 3 1/2\"", out);
    }

    @Test
    void oneSixteenthRoundingPushesUp() {
        // 0.03125" rounds to 1/16" (nearest)
        String out = svc.formatFeetInches(bd("0.0625"));
        assertEquals("0' 0 1/16\"", out);
    }

    @Test
    void halfInchFractionSimplifies() {
        assertEquals("0' 0 1/2\"", svc.formatFeetInches(bd("0.5")));
    }

    @Test
    void quarterInchFractionSimplifies() {
        assertEquals("0' 0 1/4\"", svc.formatFeetInches(bd("0.25")));
    }

    @Test
    void exactlyOneFootHasNoFraction() {
        assertEquals("1' 0\"", svc.formatFeetInches(bd(12)));
    }

    @Test
    void oneMmMeasurementFormatsAsMillimeters() {
        MeasurementService.Result r = svc.measure(
            NativeUnit.METRIC_MM, NativeUnit.METRIC_MM,
            bd(0), bd(0), bd(3), bd(4));
        assertEquals("5.00 mm", r.distanceText());
        assertEquals("mm", r.unit());
    }

    @Test
    void metersFormattedAsMeters() {
        MeasurementService.Result r = svc.measure(
            NativeUnit.METRIC_M, NativeUnit.METRIC_M,
            bd(0), bd(0), bd("1.5"), bd(2));
        // distance = sqrt(1.5^2 + 2^2) = 2.5 m. Unit label and distanceText
        // must agree (previously the service reported meters in the unit
        // field but millimetres in distanceText — confusing on screen).
        assertEquals("2.500 m", r.distanceText());
        assertEquals("m", r.unit());
    }

    @Test
    void unitlessFallsBackToProjectDefaultUnit() {
        MeasurementService.Result r = svc.measure(
            NativeUnit.UNITLESS, NativeUnit.METRIC_MM,
            bd(0), bd(0), bd(3), bd(4));
        assertEquals("5.00 mm", r.distanceText(),
            "UNITLESS drawing must defer to project default_unit");
    }

    @Test
    void bothNullDefaultsToUnitless() {
        MeasurementService.Result r = svc.measure(
            NativeUnit.UNITLESS, NativeUnit.UNITLESS,
            bd(0), bd(0), bd(3), bd(4));
        assertEquals("units", r.unit());
    }

    @Test
    void nullProjectDefaultIsSafe() {
        MeasurementService.Result r = svc.measure(
            NativeUnit.UNITLESS, null,
            bd(0), bd(0), bd(3), bd(4));
        assertEquals("units", r.unit());
    }

    @Test
    void negativeDeltaBecomesAbsolute() {
        MeasurementService.Result r = svc.measure(
            NativeUnit.METRIC_MM, NativeUnit.METRIC_MM,
            bd(10), bd(10), bd(0), bd(0));
        assertEquals("14.14 mm", r.distanceText());
    }

    @Test
    void formatFeetInchesHandlesNegativeDefensively() {
        assertEquals("0' 6\"", svc.formatFeetInches(bd(-6)));
    }

    @Test
    void highPrecisionRawDistanceIsRetained() {
        MeasurementService.Result r = svc.measure(
            NativeUnit.METRIC_MM, NativeUnit.METRIC_MM,
            bd(0), bd(0), bd(1), bd(1));
        // rawDistance = sqrt(2) computed in BigDecimal at MC40
        assertTrue(r.rawDistance().toPlainString().startsWith("1.41421"));
    }

    private static BigDecimal bd(int v) { return BigDecimal.valueOf(v); }
    private static BigDecimal bd(String v) { return new BigDecimal(v); }
}
