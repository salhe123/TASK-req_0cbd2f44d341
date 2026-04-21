package com.viewer.drawings;

public enum NativeUnit {
    FEET_INCHES,
    METRIC_MM,
    METRIC_M,
    UNITLESS;

    /**
     * Maps a DXF $INSUNITS integer value to our four-way enum.
     * See ACAD DXF reference: 0=unitless, 1=inches, 2=feet, 4=mm, 5=cm,
     * 6=m, 7=km. Anything else → UNITLESS (fail-safe).
     */
    public static NativeUnit fromInsUnits(Integer insUnits) {
        if (insUnits == null) return UNITLESS;
        return switch (insUnits) {
            case 1, 2 -> FEET_INCHES;
            case 4, 5 -> METRIC_MM;
            case 6, 7 -> METRIC_M;
            default -> UNITLESS;
        };
    }
}
