package com.viewer.viewer;

import com.viewer.drawings.NativeUnit;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * plan.md §5: "Use BigDecimal, never double."
 *
 * Computes Euclidean distance between two points in raw drawing units and
 * formats the result per the drawing's native_unit (or the project's
 * default_unit if native is UNITLESS).
 *
 * FEET_INCHES interprets the raw value as <em>inches</em> (the typical
 * convention for US construction drawings) and formats feet / inches /
 * sixteenths, rounded to the nearest 1/16".
 */
@Service
public class MeasurementService {

    private static final MathContext MC = new MathContext(40);

    public record Result(String distanceText, String unit, BigDecimal rawDistance) {}

    public Result measure(NativeUnit nativeUnit, NativeUnit projectDefaultUnit,
                          BigDecimal xA, BigDecimal yA, BigDecimal xB, BigDecimal yB) {
        return measure(nativeUnit, projectDefaultUnit, 1.0,
            xA, yA, xB, yB);
    }

    /**
     * Measure the distance between two points in drawing space, applying
     * the drawing's scale factor so real-world dimensions are returned
     * rather than raw CAD coordinates. A factor of 1.0 preserves the
     * legacy "raw coordinate delta" behaviour.
     */
    public Result measure(NativeUnit nativeUnit, NativeUnit projectDefaultUnit,
                          double scaleFactor,
                          BigDecimal xA, BigDecimal yA, BigDecimal xB, BigDecimal yB) {
        BigDecimal dx = xB.subtract(xA);
        BigDecimal dy = yB.subtract(yA);
        BigDecimal squaredSum = dx.multiply(dx, MC).add(dy.multiply(dy, MC), MC);
        BigDecimal rawDistance = squaredSum.sqrt(MC);

        BigDecimal effectiveScale = BigDecimal.valueOf(scaleFactor <= 0 ? 1.0 : scaleFactor);
        BigDecimal distance = rawDistance.multiply(effectiveScale, MC);

        NativeUnit effective = nativeUnit;
        if (effective == null || effective == NativeUnit.UNITLESS) {
            effective = projectDefaultUnit == null ? NativeUnit.UNITLESS : projectDefaultUnit;
        }

        return switch (effective) {
            case FEET_INCHES -> new Result(formatFeetInches(distance), "in", distance);
            case METRIC_MM   -> new Result(formatMillimeters(distance), "mm", distance);
            case METRIC_M    -> new Result(formatMeters(distance), "m",  distance);
            case UNITLESS    -> new Result(distance.setScale(3, RoundingMode.HALF_UP).toPlainString(), "units", distance);
        };
    }

    /**
     * Format raw inches as feet-inches-sixteenths (e.g. {@code 12' 3 1/2"}).
     * Negative distances are not expected (square root) but handled defensively.
     */
    public String formatFeetInches(BigDecimal distanceInInches) {
        if (distanceInInches.signum() < 0) distanceInInches = distanceInInches.abs();
        long totalSixteenths = distanceInInches
            .multiply(BigDecimal.valueOf(16))
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact();
        long feet = totalSixteenths / (12L * 16L);
        long remainderSixteenths = totalSixteenths % (12L * 16L);
        long inches = remainderSixteenths / 16L;
        long sixteenths = remainderSixteenths % 16L;

        StringBuilder sb = new StringBuilder();
        sb.append(feet).append("' ").append(inches);
        if (sixteenths != 0) {
            long g = gcd(sixteenths, 16L);
            sb.append(' ').append(sixteenths / g).append('/').append(16L / g);
        }
        sb.append('"');
        return sb.toString();
    }

    public String formatMillimeters(BigDecimal rawDistance) {
        return rawDistance.setScale(2, RoundingMode.HALF_UP).toPlainString() + " mm";
    }

    public String formatMeters(BigDecimal rawDistanceInMeters) {
        // Native unit is meters, so emit a meter value so Result.unit ("m")
        // and the rendered distanceText agree. Three fractional digits keeps
        // sub-millimetre precision without oversharing trailing zeros.
        BigDecimal m = rawDistanceInMeters.setScale(3, RoundingMode.HALF_UP);
        return m.toPlainString() + " m";
    }

    private static long gcd(long a, long b) {
        while (b != 0) {
            long t = b;
            b = a % b;
            a = t;
        }
        return a;
    }
}
