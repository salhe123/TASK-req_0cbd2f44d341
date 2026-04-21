package com.viewer.drawings.parse;

import com.viewer.drawings.NativeUnit;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Minimal ASCII-DXF parser that extracts just the metadata we need for
 * batch import: header presence, $SHEETNAME, $INSUNITS, and LAYER table.
 *
 * ASCII DXF is a flat stream of (group_code, value) pairs where each
 * token is on its own line. We parse pair-by-pair and walk the stream
 * looking for the markers we care about. No full semantic model is built.
 */
public final class DxfScanner {

    public record Pair(int code, String value) {}
    public record LayerInfo(String name, int colorRgb, boolean defaultVisible) {}

    private final List<Pair> pairs;

    public DxfScanner(byte[] bytes) {
        this(new String(bytes, StandardCharsets.UTF_8));
    }

    public DxfScanner(String content) {
        this.pairs = parsePairs(content);
    }

    private static List<Pair> parsePairs(String content) {
        String[] lines = content.split("\\r?\\n", -1);
        List<Pair> out = new ArrayList<>(Math.max(16, lines.length / 2));
        for (int i = 0; i + 1 < lines.length; i += 2) {
            String codeRaw = lines[i].trim();
            String value = lines[i + 1];
            if (codeRaw.isEmpty()) continue;
            try {
                int code = Integer.parseInt(codeRaw);
                out.add(new Pair(code, value.strip()));
            } catch (NumberFormatException ex) {
                // Not a valid DXF group code — stop parsing here.
                return out;
            }
        }
        return out;
    }

    /**
     * An ASCII DXF is considered well-formed for our purposes if it
     * contains the $ACADVER header marker and at least one ENDSEC close.
     */
    public boolean isValidAscii() {
        boolean hasAcadver = false;
        boolean hasEndsec = false;
        for (Pair p : pairs) {
            if (p.code() == 9 && "$ACADVER".equals(p.value())) hasAcadver = true;
            if (p.code() == 0 && "ENDSEC".equals(p.value())) hasEndsec = true;
            if (hasAcadver && hasEndsec) return true;
        }
        return false;
    }

    /**
     * Returns the header variable value immediately following the
     * given variable marker, or empty if not present.
     */
    public Optional<String> headerVariable(String name) {
        for (int i = 0; i < pairs.size() - 1; i++) {
            Pair p = pairs.get(i);
            if (p.code() == 9 && name.equals(p.value())) {
                return Optional.of(pairs.get(i + 1).value());
            }
        }
        return Optional.empty();
    }

    public Optional<Integer> intHeaderVariable(String name) {
        return headerVariable(name).flatMap(v -> {
            try { return Optional.of(Integer.parseInt(v.trim())); }
            catch (NumberFormatException ex) { return Optional.empty(); }
        });
    }

    public NativeUnit nativeUnit() {
        return NativeUnit.fromInsUnits(intHeaderVariable("$INSUNITS").orElse(null));
    }

    /**
     * Extract the authoritative drawing scale factor from the DXF header.
     * Prefers {@code $DIMSCALE} (dimensioning scale factor) because that's
     * the value AutoCAD uses to convert plot/paper-space coordinates to
     * model-space real-world distances. Falls back to {@code $CELTSCALE}
     * (linetype scale) when $DIMSCALE is absent, since some exporters only
     * emit one or the other. Returns {@link Optional#empty()} when neither
     * header is present or both are non-positive — the caller then leaves
     * the drawing's {@code scale_factor} at the column default (1.0).
     */
    public Optional<Double> scaleFactor() {
        Optional<Double> dim = doubleHeaderVariable("$DIMSCALE");
        if (dim.isPresent() && dim.get() > 0) return dim;
        Optional<Double> celt = doubleHeaderVariable("$CELTSCALE");
        if (celt.isPresent() && celt.get() > 0) return celt;
        return Optional.empty();
    }

    public Optional<Double> doubleHeaderVariable(String name) {
        return headerVariable(name).flatMap(v -> {
            try { return Optional.of(Double.parseDouble(v.trim())); }
            catch (NumberFormatException ex) { return Optional.empty(); }
        });
    }

    public Optional<String> sheetName() {
        return headerVariable("$SHEETNAME").map(String::trim).filter(s -> !s.isEmpty());
    }

    /**
     * Walk the stream picking up every occurrence of a code-0 "LAYER" entity
     * (inside the TABLES/LAYER table). The layer name is the next code-2,
     * and the colour is the next code-62 before a new code-0 appears.
     */
    public List<LayerInfo> layers() {
        List<LayerInfo> out = new ArrayList<>();
        int i = 0;
        while (i < pairs.size()) {
            Pair p = pairs.get(i);
            if (p.code() == 0 && "LAYER".equals(p.value())) {
                String name = null;
                int aci = 7; // ACI 7 = white on dark background, a sensible default
                int j = i + 1;
                while (j < pairs.size() && pairs.get(j).code() != 0) {
                    Pair q = pairs.get(j);
                    if (q.code() == 2 && name == null) {
                        name = q.value();
                    } else if (q.code() == 62) {
                        try { aci = Integer.parseInt(q.value()); }
                        catch (NumberFormatException ignored) {}
                    }
                    j++;
                }
                if (name != null && !name.isBlank()) {
                    out.add(new LayerInfo(name, aciToRgb(aci), true));
                }
                i = j;
            } else {
                i++;
            }
        }
        return out;
    }

    /**
     * Partial AutoCAD Color Index → RGB table. We only cover a handful of
     * common indices; anything outside the range resolves to a neutral gray.
     * A negative ACI means the layer is turned off — we still report the
     * colour but flip defaultVisible separately via the caller if required.
     */
    public static int aciToRgb(int aci) {
        int idx = Math.abs(aci);
        return switch (idx) {
            case 1 -> 0xFF0000;              // red
            case 2 -> 0xFFFF00;              // yellow
            case 3 -> 0x00FF00;              // green
            case 4 -> 0x00FFFF;              // cyan
            case 5 -> 0x0000FF;              // blue
            case 6 -> 0xFF00FF;              // magenta
            case 7 -> 0xFFFFFF;              // white
            case 8 -> 0x808080;              // 50% gray
            case 9 -> 0xC0C0C0;              // light gray
            default -> 0x999999;             // fallback
        };
    }
}
