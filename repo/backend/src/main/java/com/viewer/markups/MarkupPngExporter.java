package com.viewer.markups;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.drawings.storage.ThumbnailRenderer;
import org.apache.batik.transcoder.TranscoderException;
import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.PNGTranscoder;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/**
 * Composite renderer — plan.md §6 step-by-step:
 *   1. Rasterise vector drawing at requested zoom + rotation.
 *   2. If includeMarkups, composite markups in z-order
 *      HIGHLIGHT_RECT &lt; SKETCH &lt; PIN.
 *   3. Return PNG bytes.
 */
@Component
public class MarkupPngExporter {

    private final ObjectMapper objectMapper;
    private final ThumbnailRenderer placeholderRenderer;

    public MarkupPngExporter(ObjectMapper objectMapper, ThumbnailRenderer placeholderRenderer) {
        this.objectMapper = objectMapper;
        this.placeholderRenderer = placeholderRenderer;
    }

    public byte[] export(Path sourceFile, int zoomPercent, int rotationDegrees,
                         boolean includeMarkups, List<Markup> markups) {
        BufferedImage rasterised = rasterise(sourceFile, zoomPercent);
        BufferedImage rotated = applyRotation(rasterised, rotationDegrees);

        if (includeMarkups && markups != null && !markups.isEmpty()) {
            drawMarkups(rotated, sortForZOrder(markups), zoomPercent / 100.0);
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(rotated, "PNG", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("failed to encode composite PNG", ex);
        }
    }

    // ---- internals ----

    private BufferedImage rasterise(Path file, int zoomPercent) {
        String name = file.getFileName().toString().toLowerCase();
        try {
            if (name.endsWith(".svg")) {
                byte[] svgBytes = Files.readAllBytes(file);
                int width = Math.max(64, Math.round(256f * zoomPercent / 100f));
                PNGTranscoder transcoder = new PNGTranscoder();
                transcoder.addTranscodingHint(PNGTranscoder.KEY_WIDTH, (float) width);
                try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    transcoder.transcode(new TranscoderInput(new ByteArrayInputStream(svgBytes)),
                                          new TranscoderOutput(out));
                    return ImageIO.read(new ByteArrayInputStream(out.toByteArray()));
                }
            }
            // DXF or unknown → placeholder card.
            byte[] png = placeholderRenderer.renderPlaceholder(file.getFileName().toString());
            return ImageIO.read(new ByteArrayInputStream(png));
        } catch (TranscoderException | IOException ex) {
            byte[] png = placeholderRenderer.renderPlaceholder(file.getFileName().toString());
            try { return ImageIO.read(new ByteArrayInputStream(png)); }
            catch (IOException e) { throw new IllegalStateException(e); }
        }
    }

    private BufferedImage applyRotation(BufferedImage source, int degrees) {
        int rot = ((degrees % 360) + 360) % 360;
        if (rot == 0) return source;
        int w = source.getWidth();
        int h = source.getHeight();
        int newW = (rot == 90 || rot == 270) ? h : w;
        int newH = (rot == 90 || rot == 270) ? w : h;
        BufferedImage rotated = new BufferedImage(newW, newH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = rotated.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            AffineTransform at = new AffineTransform();
            at.translate(newW / 2.0, newH / 2.0);
            at.rotate(Math.toRadians(rot));
            at.translate(-w / 2.0, -h / 2.0);
            g.drawImage(source, at, null);
        } finally { g.dispose(); }
        return rotated;
    }

    private List<Markup> sortForZOrder(List<Markup> markups) {
        // Plan §6: HIGHLIGHT_RECT < SKETCH < PIN (pins on top).
        return markups.stream()
            .sorted(Comparator.comparingInt(m -> zOrder(m.getType())))
            .toList();
    }

    private int zOrder(MarkupType type) {
        return switch (type) {
            case HIGHLIGHT_RECT -> 0;
            case SKETCH -> 1;
            case PIN -> 2;
        };
    }

    private void drawMarkups(BufferedImage image, List<Markup> markups, double scale) {
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            for (Markup m : markups) {
                JsonNode geometry = readTree(m.getGeometryJson());
                Color color = m.getColor().awtColor();
                switch (m.getType()) {
                    case HIGHLIGHT_RECT -> drawHighlightRect(g, color, geometry, scale);
                    case SKETCH -> drawSketch(g, color, geometry, scale);
                    case PIN -> drawPin(g, color, geometry, scale);
                }
            }
        } finally { g.dispose(); }
    }

    private void drawHighlightRect(Graphics2D g, Color color, JsonNode geom, double scale) {
        int x = (int) Math.round(geom.path("x").asDouble() * scale);
        int y = (int) Math.round(geom.path("y").asDouble() * scale);
        int w = (int) Math.round(geom.path("width").asDouble() * scale);
        int h = (int) Math.round(geom.path("height").asDouble() * scale);
        g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 80));
        g.fillRect(x, y, w, h);
        g.setColor(color);
        g.drawRect(x, y, w, h);
    }

    private void drawSketch(Graphics2D g, Color color, JsonNode geom, double scale) {
        JsonNode points = geom.path("points");
        if (!points.isArray() || points.size() < 2) return;
        int strokeWidth = Math.max(1, (int) Math.round(geom.path("strokeWidth").asDouble()));
        g.setColor(color);
        g.setStroke(new BasicStroke(strokeWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int prevX = (int) Math.round(points.get(0).path("x").asDouble() * scale);
        int prevY = (int) Math.round(points.get(0).path("y").asDouble() * scale);
        for (int i = 1; i < points.size(); i++) {
            int x = (int) Math.round(points.get(i).path("x").asDouble() * scale);
            int y = (int) Math.round(points.get(i).path("y").asDouble() * scale);
            g.drawLine(prevX, prevY, x, y);
            prevX = x;
            prevY = y;
        }
    }

    private void drawPin(Graphics2D g, Color color, JsonNode geom, double scale) {
        int x = (int) Math.round(geom.path("x").asDouble() * scale);
        int y = (int) Math.round(geom.path("y").asDouble() * scale);
        int radius = 6;
        g.setColor(color);
        g.fillOval(x - radius, y - radius, radius * 2, radius * 2);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1));
        g.drawOval(x - radius, y - radius, radius * 2, radius * 2);
    }

    private JsonNode readTree(String json) {
        try { return objectMapper.readTree(json); }
        catch (IOException e) { return objectMapper.createObjectNode(); }
    }
}
