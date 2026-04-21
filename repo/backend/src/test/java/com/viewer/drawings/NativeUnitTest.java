package com.viewer.drawings;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NativeUnitTest {

    @Test
    void nullIsUnitless() {
        assertEquals(NativeUnit.UNITLESS, NativeUnit.fromInsUnits(null));
    }

    @Test
    void codeZeroIsUnitless() {
        assertEquals(NativeUnit.UNITLESS, NativeUnit.fromInsUnits(0));
    }

    @Test
    void inchesAndFeetMapToFeetInches() {
        assertEquals(NativeUnit.FEET_INCHES, NativeUnit.fromInsUnits(1));
        assertEquals(NativeUnit.FEET_INCHES, NativeUnit.fromInsUnits(2));
    }

    @Test
    void millimetersAndCentimetersMapToMetricMm() {
        assertEquals(NativeUnit.METRIC_MM, NativeUnit.fromInsUnits(4));
        assertEquals(NativeUnit.METRIC_MM, NativeUnit.fromInsUnits(5));
    }

    @Test
    void metersAndKilometersMapToMetricM() {
        assertEquals(NativeUnit.METRIC_M, NativeUnit.fromInsUnits(6));
        assertEquals(NativeUnit.METRIC_M, NativeUnit.fromInsUnits(7));
    }

    @Test
    void unknownCodeFallsBackToUnitless() {
        assertEquals(NativeUnit.UNITLESS, NativeUnit.fromInsUnits(99));
    }
}
