package com.viewer.drawings.parse;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Lightweight ASCII-DXF → SVG converter. Handles the entity subset that
 * covers the large majority of construction-site drawings:
 * <ul>
 *   <li>LINE</li>
 *   <li>CIRCLE</li>
 *   <li>ARC</li>
 *   <li>ELLIPSE (full + partial)</li>
 *   <li>LWPOLYLINE / POLYLINE (sequence of VERTEX)</li>
 *   <li>SOLID / 3DFACE (triangle / quad, rendered as polygon)</li>
 *   <li>TEXT and MTEXT (primary value, no multi-line formatting parsing)</li>
 * </ul>
 *
 * Output is an SVG document with one {@code <g data-layer="NAME">} per DXF
 * layer so the Angular viewer can honour per-layer visibility toggles
 * without re-parsing the DXF source. Coordinates are re-framed into a
 * canvas-friendly box (Y axis flipped so positive-Y points down in screen
 * space).
 *
 * Entities outside the supported set are counted by type and reported via
 * {@link Result#skippedEntities()} — operators receive the tally in the
 * import response so they can see what was dropped rather than silently
 * losing geometry (CONTRACT_CHANGES.md CC-02).
 */
public final class DxfToSvgConverter {

    public record Entity(String type, String layer, double[] params, List<double[]> vertices, String text) {
        static Entity line(String layer, double x1, double y1, double x2, double y2) {
            return new Entity("LINE", layer, new double[]{x1, y1, x2, y2}, List.of(), null);
        }
        static Entity circle(String layer, double cx, double cy, double r) {
            return new Entity("CIRCLE", layer, new double[]{cx, cy, r}, List.of(), null);
        }
        static Entity arc(String layer, double cx, double cy, double r, double startDeg, double endDeg) {
            return new Entity("ARC", layer, new double[]{cx, cy, r, startDeg, endDeg}, List.of(), null);
        }
        static Entity ellipse(String layer, double cx, double cy, double majorX, double majorY, double ratio,
                              double startParam, double endParam) {
            return new Entity("ELLIPSE", layer,
                new double[]{cx, cy, majorX, majorY, ratio, startParam, endParam}, List.of(), null);
        }
        static Entity polyline(String layer, List<double[]> verts) {
            return new Entity("POLYLINE", layer, new double[0], List.copyOf(verts), null);
        }
        static Entity polygon(String layer, List<double[]> verts) {
            return new Entity("POLYGON", layer, new double[0], List.copyOf(verts), null);
        }
        static Entity text(String layer, double x, double y, double height, double rotationDeg, String value) {
            return new Entity("TEXT", layer, new double[]{x, y, height, rotationDeg}, List.of(), value);
        }
    }

    public record Result(String svg, int entityCount, Map<String, Integer> skippedEntities) {}

    private DxfToSvgConverter() {}

    public static Result convert(byte[] bytes) {
        return convert(new String(bytes, StandardCharsets.UTF_8));
    }

    public static Result convert(String content) {
        List<DxfScanner.Pair> pairs = DxfScannerAccess.pairs(content);
        Map<String, Integer> skipped = new TreeMap<>();
        List<Entity> entities = extractEntities(pairs, skipped);
        double[] box = boundingBox(entities);
        return new Result(renderSvg(entities, box), entities.size(), skipped);
    }

    // ---- entity extraction ----------------------------------------------

    private static List<Entity> extractEntities(List<DxfScanner.Pair> pairs, Map<String, Integer> skipped) {
        List<Entity> out = new ArrayList<>();
        int i = 0;
        while (i < pairs.size()) {
            DxfScanner.Pair p = pairs.get(i);
            if (p.code() != 0) { i++; continue; }
            String type = p.value();
            switch (type) {
                case "LINE"       -> i = readLine(pairs, i + 1, out);
                case "CIRCLE"     -> i = readCircle(pairs, i + 1, out);
                case "ARC"        -> i = readArc(pairs, i + 1, out);
                case "ELLIPSE"    -> i = readEllipse(pairs, i + 1, out);
                case "LWPOLYLINE" -> i = readLwPolyline(pairs, i + 1, out);
                case "POLYLINE"   -> i = readPolyline(pairs, i + 1, out);
                case "SOLID"      -> i = readSolidOr3dFace(pairs, i + 1, out);
                case "3DFACE"     -> i = readSolidOr3dFace(pairs, i + 1, out);
                case "TEXT"       -> i = readText(pairs, i + 1, out);
                case "MTEXT"      -> i = readMText(pairs, i + 1, out);
                // Section/block keywords have no entity payload of their own.
                case "SECTION", "ENDSEC", "TABLE", "ENDTAB", "BLOCK", "ENDBLK",
                     "SEQEND", "LAYER", "VPORT", "VIEW", "STYLE", "LTYPE",
                     "DIMSTYLE", "APPID", "UCS", "CLASS", "EOF" -> i = skipEntity(pairs, i + 1);
                default -> {
                    skipped.merge(type, 1, Integer::sum);
                    i = skipEntity(pairs, i + 1);
                }
            }
        }
        return out;
    }

    private static int readLine(List<DxfScanner.Pair> pairs, int i, List<Entity> out) {
        Map<Integer, String> vals = new HashMap<>();
        String layer = "0";
        while (i < pairs.size() && pairs.get(i).code() != 0) {
            DxfScanner.Pair q = pairs.get(i);
            if (q.code() == 8) layer = q.value();
            else vals.put(q.code(), q.value());
            i++;
        }
        Double x1 = num(vals, 10), y1 = num(vals, 20);
        Double x2 = num(vals, 11), y2 = num(vals, 21);
        if (x1 != null && y1 != null && x2 != null && y2 != null) {
            out.add(Entity.line(layer, x1, y1, x2, y2));
        }
        return i;
    }

    private static int readCircle(List<DxfScanner.Pair> pairs, int i, List<Entity> out) {
        Map<Integer, String> vals = new HashMap<>();
        String layer = "0";
        while (i < pairs.size() && pairs.get(i).code() != 0) {
            DxfScanner.Pair q = pairs.get(i);
            if (q.code() == 8) layer = q.value();
            else vals.put(q.code(), q.value());
            i++;
        }
        Double cx = num(vals, 10), cy = num(vals, 20), r = num(vals, 40);
        if (cx != null && cy != null && r != null && r > 0) {
            out.add(Entity.circle(layer, cx, cy, r));
        }
        return i;
    }

    private static int readArc(List<DxfScanner.Pair> pairs, int i, List<Entity> out) {
        Map<Integer, String> vals = new HashMap<>();
        String layer = "0";
        while (i < pairs.size() && pairs.get(i).code() != 0) {
            DxfScanner.Pair q = pairs.get(i);
            if (q.code() == 8) layer = q.value();
            else vals.put(q.code(), q.value());
            i++;
        }
        Double cx = num(vals, 10), cy = num(vals, 20), r = num(vals, 40),
               s = num(vals, 50), e = num(vals, 51);
        if (cx != null && cy != null && r != null && s != null && e != null && r > 0) {
            out.add(Entity.arc(layer, cx, cy, r, s, e));
        }
        return i;
    }

    private static int readEllipse(List<DxfScanner.Pair> pairs, int i, List<Entity> out) {
        Map<Integer, String> vals = new HashMap<>();
        String layer = "0";
        while (i < pairs.size() && pairs.get(i).code() != 0) {
            DxfScanner.Pair q = pairs.get(i);
            if (q.code() == 8) layer = q.value();
            else vals.put(q.code(), q.value());
            i++;
        }
        Double cx = num(vals, 10), cy = num(vals, 20);
        // 11 / 21 — endpoint of the major axis relative to the centre.
        Double majorX = num(vals, 11), majorY = num(vals, 21);
        Double ratio = num(vals, 40);
        Double startParam = num(vals, 41);
        Double endParam = num(vals, 42);
        if (cx != null && cy != null && majorX != null && majorY != null && ratio != null && ratio > 0) {
            out.add(Entity.ellipse(layer, cx, cy, majorX, majorY, ratio,
                startParam == null ? 0 : startParam,
                endParam == null ? Math.PI * 2 : endParam));
        }
        return i;
    }

    private static int readLwPolyline(List<DxfScanner.Pair> pairs, int i, List<Entity> out) {
        String layer = "0";
        List<double[]> verts = new ArrayList<>();
        Double x = null;
        while (i < pairs.size() && pairs.get(i).code() != 0) {
            DxfScanner.Pair q = pairs.get(i);
            switch (q.code()) {
                case 8 -> layer = q.value();
                case 10 -> x = tryNum(q.value());
                case 20 -> {
                    Double y = tryNum(q.value());
                    if (x != null && y != null) verts.add(new double[]{x, y});
                    x = null;
                }
                default -> { /* ignore bulge/width */ }
            }
            i++;
        }
        if (verts.size() >= 2) out.add(Entity.polyline(layer, verts));
        return i;
    }

    private static int readPolyline(List<DxfScanner.Pair> pairs, int i, List<Entity> out) {
        String layer = "0";
        while (i < pairs.size() && pairs.get(i).code() != 0) {
            if (pairs.get(i).code() == 8) layer = pairs.get(i).value();
            i++;
        }
        List<double[]> verts = new ArrayList<>();
        while (i < pairs.size()) {
            DxfScanner.Pair p = pairs.get(i);
            if (p.code() != 0) { i++; continue; }
            if ("SEQEND".equals(p.value())) { i++; break; }
            if ("VERTEX".equals(p.value())) {
                Double vx = null, vy = null;
                String vlayer = layer;
                i++;
                while (i < pairs.size() && pairs.get(i).code() != 0) {
                    DxfScanner.Pair q = pairs.get(i);
                    switch (q.code()) {
                        case 8  -> vlayer = q.value();
                        case 10 -> vx = tryNum(q.value());
                        case 20 -> vy = tryNum(q.value());
                        default -> { /* ignore */ }
                    }
                    i++;
                }
                if (vx != null && vy != null) verts.add(new double[]{vx, vy});
                if (!vlayer.equals(layer) && layer.equals("0")) layer = vlayer;
            } else {
                i++;
            }
        }
        if (verts.size() >= 2) out.add(Entity.polyline(layer, verts));
        return i;
    }

    private static int readSolidOr3dFace(List<DxfScanner.Pair> pairs, int i, List<Entity> out) {
        Map<Integer, String> vals = new HashMap<>();
        String layer = "0";
        while (i < pairs.size() && pairs.get(i).code() != 0) {
            DxfScanner.Pair q = pairs.get(i);
            if (q.code() == 8) layer = q.value();
            else vals.put(q.code(), q.value());
            i++;
        }
        List<double[]> verts = new ArrayList<>();
        // DXF SOLID/3DFACE use corner groups (10/20), (11/21), (12/22), (13/23).
        // The 4th corner is optional (triangle if absent).
        for (int c = 0; c < 4; c++) {
            Double vx = num(vals, 10 + c), vy = num(vals, 20 + c);
            if (vx == null || vy == null) continue;
            verts.add(new double[]{vx, vy});
        }
        if (verts.size() >= 3) out.add(Entity.polygon(layer, verts));
        return i;
    }

    private static int readText(List<DxfScanner.Pair> pairs, int i, List<Entity> out) {
        Map<Integer, String> vals = new HashMap<>();
        String layer = "0";
        String textValue = null;
        while (i < pairs.size() && pairs.get(i).code() != 0) {
            DxfScanner.Pair q = pairs.get(i);
            if (q.code() == 8) layer = q.value();
            else if (q.code() == 1) textValue = q.value();
            else vals.put(q.code(), q.value());
            i++;
        }
        Double x = num(vals, 10), y = num(vals, 20);
        Double h = num(vals, 40);
        Double rotation = num(vals, 50);
        if (x != null && y != null && textValue != null && !textValue.isBlank()) {
            out.add(Entity.text(layer, x, y,
                h == null || h <= 0 ? 2.5 : h,
                rotation == null ? 0 : rotation,
                textValue));
        }
        return i;
    }

    private static int readMText(List<DxfScanner.Pair> pairs, int i, List<Entity> out) {
        Map<Integer, String> vals = new HashMap<>();
        StringBuilder textValue = new StringBuilder();
        String layer = "0";
        while (i < pairs.size() && pairs.get(i).code() != 0) {
            DxfScanner.Pair q = pairs.get(i);
            // MTEXT primary text is code 1; continuation chunks use code 3.
            if (q.code() == 8) layer = q.value();
            else if (q.code() == 1) textValue.append(q.value());
            else if (q.code() == 3) textValue.insert(0, q.value());
            else vals.put(q.code(), q.value());
            i++;
        }
        Double x = num(vals, 10), y = num(vals, 20);
        Double h = num(vals, 40);
        Double rotation = num(vals, 50);
        String plain = stripMtextFormatting(textValue.toString());
        if (x != null && y != null && !plain.isBlank()) {
            out.add(Entity.text(layer, x, y,
                h == null || h <= 0 ? 2.5 : h,
                rotation == null ? 0 : rotation,
                plain));
        }
        return i;
    }

    /** Drop common AutoCAD MTEXT inline formatting codes (e.g. {@code \pxqc;}, {@code \f...;}). */
    private static String stripMtextFormatting(String raw) {
        if (raw == null) return "";
        return raw
            .replaceAll("\\\\[fFpPhHqQcC][^;]*;", "")
            .replace("\\P", " ")
            .replace("{", "")
            .replace("}", "")
            .trim();
    }

    private static int skipEntity(List<DxfScanner.Pair> pairs, int i) {
        while (i < pairs.size() && pairs.get(i).code() != 0) i++;
        return i;
    }

    // ---- rendering ------------------------------------------------------

    private static double[] boundingBox(List<Entity> entities) {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (Entity e : entities) {
            switch (e.type()) {
                case "LINE" -> {
                    minX = Math.min(minX, Math.min(e.params()[0], e.params()[2]));
                    minY = Math.min(minY, Math.min(e.params()[1], e.params()[3]));
                    maxX = Math.max(maxX, Math.max(e.params()[0], e.params()[2]));
                    maxY = Math.max(maxY, Math.max(e.params()[1], e.params()[3]));
                }
                case "CIRCLE", "ARC" -> {
                    double cx = e.params()[0], cy = e.params()[1], r = e.params()[2];
                    minX = Math.min(minX, cx - r); minY = Math.min(minY, cy - r);
                    maxX = Math.max(maxX, cx + r); maxY = Math.max(maxY, cy + r);
                }
                case "ELLIPSE" -> {
                    double cx = e.params()[0], cy = e.params()[1];
                    double majorX = e.params()[2], majorY = e.params()[3];
                    double ratio = e.params()[4];
                    double major = Math.hypot(majorX, majorY);
                    double minor = major * ratio;
                    minX = Math.min(minX, cx - major); minY = Math.min(minY, cy - major);
                    maxX = Math.max(maxX, cx + major); maxY = Math.max(maxY, cy + major);
                    // ratio <=1 usually — but guard anyway.
                    minX = Math.min(minX, cx - minor); maxX = Math.max(maxX, cx + minor);
                    minY = Math.min(minY, cy - minor); maxY = Math.max(maxY, cy + minor);
                }
                case "POLYLINE", "POLYGON" -> {
                    for (double[] v : e.vertices()) {
                        minX = Math.min(minX, v[0]); minY = Math.min(minY, v[1]);
                        maxX = Math.max(maxX, v[0]); maxY = Math.max(maxY, v[1]);
                    }
                }
                case "TEXT" -> {
                    double x = e.params()[0], y = e.params()[1];
                    double h = e.params()[2];
                    double approxWidth = Math.max(1, e.text() == null ? 0 : e.text().length()) * h * 0.6;
                    minX = Math.min(minX, x); minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x + approxWidth); maxY = Math.max(maxY, y + h);
                }
                default -> { /* ignore */ }
            }
        }
        if (!Double.isFinite(minX)) {
            return new double[]{0, 0, 1000, 700};
        }
        double pad = Math.max(10, 0.02 * Math.max(maxX - minX, maxY - minY));
        return new double[]{minX - pad, minY - pad, maxX + pad, maxY + pad};
    }

    private static String renderSvg(List<Entity> entities, double[] box) {
        double minX = box[0], minY = box[1], maxX = box[2], maxY = box[3];
        double width = Math.max(1.0, maxX - minX);
        double height = Math.max(1.0, maxY - minY);

        Map<String, List<Entity>> byLayer = new LinkedHashMap<>();
        for (Entity e : entities) {
            byLayer.computeIfAbsent(e.layer(), k -> new ArrayList<>()).add(e);
        }

        StringBuilder svg = new StringBuilder(2048);
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" ")
           .append("viewBox=\"0 0 ").append(fmt(width)).append(' ').append(fmt(height)).append("\" ")
           .append("width=\"").append(fmt(Math.min(2000, Math.max(400, width)))).append("\" ")
           .append("height=\"").append(fmt(Math.min(2000, Math.max(400, height)))).append("\">")
           .append("<rect width=\"100%\" height=\"100%\" fill=\"#ffffff\"/>");

        for (Map.Entry<String, List<Entity>> entry : byLayer.entrySet()) {
            String layer = entry.getKey();
            svg.append("<g data-layer=\"").append(xmlEscape(layer))
               .append("\" stroke=\"#111111\" stroke-width=\"1\" fill=\"none\">");
            for (Entity e : entry.getValue()) {
                renderEntity(svg, e, minX, minY, height);
            }
            svg.append("</g>");
        }
        svg.append("</svg>");
        return svg.toString();
    }

    private static void renderEntity(StringBuilder svg, Entity e, double minX, double minY, double height) {
        switch (e.type()) {
            case "LINE" -> {
                double[] p = e.params();
                svg.append("<line x1=\"").append(fmt(p[0] - minX))
                   .append("\" y1=\"").append(fmt(flip(p[1], minY, height)))
                   .append("\" x2=\"").append(fmt(p[2] - minX))
                   .append("\" y2=\"").append(fmt(flip(p[3], minY, height)))
                   .append("\"/>");
            }
            case "CIRCLE" -> {
                double[] p = e.params();
                svg.append("<circle cx=\"").append(fmt(p[0] - minX))
                   .append("\" cy=\"").append(fmt(flip(p[1], minY, height)))
                   .append("\" r=\"").append(fmt(p[2]))
                   .append("\"/>");
            }
            case "ARC" -> {
                double[] p = e.params();
                double cx = p[0] - minX, cy = flip(p[1], minY, height), r = p[2];
                double s = Math.toRadians(p[3]), f = Math.toRadians(p[4]);
                double sx = cx + r * Math.cos(s);
                double sy = cy - r * Math.sin(s);
                double fx = cx + r * Math.cos(f);
                double fy = cy - r * Math.sin(f);
                double sweep = ((p[4] - p[3]) % 360 + 360) % 360;
                int largeArc = sweep > 180 ? 1 : 0;
                svg.append("<path d=\"M ").append(fmt(sx)).append(' ').append(fmt(sy))
                   .append(" A ").append(fmt(r)).append(' ').append(fmt(r))
                   .append(" 0 ").append(largeArc).append(" 0 ")
                   .append(fmt(fx)).append(' ').append(fmt(fy)).append("\"/>");
            }
            case "ELLIPSE" -> {
                double[] p = e.params();
                double cx = p[0] - minX, cy = flip(p[1], minY, height);
                double majorX = p[2], majorY = p[3];
                double ratio = p[4];
                double rMajor = Math.hypot(majorX, majorY);
                double rMinor = rMajor * ratio;
                // Rotation of the major axis relative to drawing X; flip because
                // we mirrored Y for screen space.
                double rotDeg = Math.toDegrees(Math.atan2(-majorY, majorX));
                svg.append("<ellipse cx=\"").append(fmt(cx))
                   .append("\" cy=\"").append(fmt(cy))
                   .append("\" rx=\"").append(fmt(rMajor))
                   .append("\" ry=\"").append(fmt(rMinor))
                   .append("\" transform=\"rotate(").append(fmt(rotDeg))
                   .append(' ').append(fmt(cx)).append(' ').append(fmt(cy))
                   .append(")\"/>");
            }
            case "POLYLINE" -> {
                svg.append("<polyline points=\"");
                boolean first = true;
                for (double[] v : e.vertices()) {
                    if (!first) svg.append(' ');
                    svg.append(fmt(v[0] - minX)).append(',').append(fmt(flip(v[1], minY, height)));
                    first = false;
                }
                svg.append("\"/>");
            }
            case "POLYGON" -> {
                svg.append("<polygon fill=\"#111111\" fill-opacity=\"0.25\" points=\"");
                boolean first = true;
                for (double[] v : e.vertices()) {
                    if (!first) svg.append(' ');
                    svg.append(fmt(v[0] - minX)).append(',').append(fmt(flip(v[1], minY, height)));
                    first = false;
                }
                svg.append("\"/>");
            }
            case "TEXT" -> {
                double[] p = e.params();
                double x = p[0] - minX;
                double y = flip(p[1], minY, height);
                double h = p[2];
                double rot = -p[3]; // flip rotation with Y axis
                svg.append("<text x=\"").append(fmt(x))
                   .append("\" y=\"").append(fmt(y))
                   .append("\" font-size=\"").append(fmt(h))
                   .append("\" fill=\"#111111\" stroke=\"none\"")
                   .append(" font-family=\"sans-serif\"");
                if (Math.abs(rot) > 0.001) {
                    svg.append(" transform=\"rotate(").append(fmt(rot))
                       .append(' ').append(fmt(x)).append(' ').append(fmt(y)).append(")\"");
                }
                svg.append('>').append(xmlEscape(e.text())).append("</text>");
            }
            default -> { /* ignored */ }
        }
    }

    private static double flip(double y, double minY, double height) {
        // DXF Y grows up; SVG Y grows down. Mirror inside the computed box.
        return height - (y - minY);
    }

    private static Double num(Map<Integer, String> vals, int key) {
        String v = vals.get(key);
        return v == null ? null : tryNum(v);
    }

    private static Double tryNum(String v) {
        try { return Double.parseDouble(v.trim()); } catch (Exception e) { return null; }
    }

    private static String fmt(double d) {
        if (d == Math.rint(d) && !Double.isInfinite(d) && Math.abs(d) < 1e9) {
            return Long.toString((long) d);
        }
        return String.format(Locale.ROOT, "%.3f", d);
    }

    private static String xmlEscape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
