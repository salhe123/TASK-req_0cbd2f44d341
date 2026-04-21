package com.viewer.markups;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.viewer.drawings.storage.ThumbnailRenderer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MarkupPngExporterTest {

    private MarkupPngExporter exporter;

    @BeforeEach
    void setUp() {
        exporter = new MarkupPngExporter(new ObjectMapper(), new ThumbnailRenderer());
    }

    @Test
    void exportsPngFromSvgSource(@TempDir Path tempDir) throws Exception {
        Path svg = tempDir.resolve("A-1.svg");
        Files.writeString(svg,
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"100\">" +
                "<rect width=\"200\" height=\"100\" fill=\"white\"/></svg>");
        byte[] png = exporter.export(svg, 100, 0, false, List.of());
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(img);
        assertTrue(img.getWidth() > 0);
    }

    @Test
    void dxfSourceUsesPlaceholder(@TempDir Path tempDir) throws Exception {
        Path dxf = tempDir.resolve("A-1.dxf");
        Files.writeString(dxf, "not a real dxf");
        byte[] png = exporter.export(dxf, 100, 0, false, List.of());
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(img);
    }

    @Test
    void rotationProduces90DegOutputLargerHeightThanWidth(@TempDir Path tempDir) throws Exception {
        Path svg = tempDir.resolve("wide.svg");
        Files.writeString(svg,
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"800\" height=\"100\">" +
                "<rect width=\"800\" height=\"100\" fill=\"white\"/></svg>");
        byte[] rotated = exporter.export(svg, 100, 90, false, List.of());
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(rotated));
        assertNotNull(img);
        assertTrue(img.getHeight() >= img.getWidth(), "90deg rotation should make the image taller than wide");
    }

    @Test
    void markupOverlayRendersWhenIncluded(@TempDir Path tempDir) throws Exception {
        Path svg = tempDir.resolve("plain.svg");
        Files.writeString(svg,
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"200\" height=\"100\">" +
                "<rect width=\"200\" height=\"100\" fill=\"white\"/></svg>");

        byte[] withoutMarkups = exporter.export(svg, 100, 0, false, List.of());
        byte[] withMarkups = exporter.export(svg, 100, 0, true, List.of(
            markup(MarkupType.HIGHLIGHT_RECT, MarkupColor.RED, "{\"x\":10,\"y\":10,\"width\":40,\"height\":30}"),
            markup(MarkupType.SKETCH, MarkupColor.BLUE, "{\"strokeWidth\":2,\"points\":[{\"x\":0,\"y\":0},{\"x\":50,\"y\":50}]}"),
            markup(MarkupType.PIN, MarkupColor.RED, "{\"x\":100,\"y\":50}")
        ));
        assertNotNull(withMarkups);
        assertNotEquals(withoutMarkups.length, withMarkups.length,
            "including markups must change the rendered bytes");
    }

    @Test
    void missingSourceFileFallsBackToPlaceholder(@TempDir Path tempDir) throws Exception {
        Path notThere = tempDir.resolve("ghost.svg");
        byte[] png = exporter.export(notThere, 100, 0, false, List.of());
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(img);
    }

    private Markup markup(MarkupType type, MarkupColor color, String geometryJson) {
        Markup m = new Markup();
        m.setId(UUID.randomUUID());
        m.setDrawingRevisionId(UUID.randomUUID());
        m.setType(type);
        m.setColor(color);
        m.setGeometryJson(geometryJson);
        return m;
    }
}
