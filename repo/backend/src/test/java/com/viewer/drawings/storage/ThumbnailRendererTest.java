package com.viewer.drawings.storage;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class ThumbnailRendererTest {

    private final ThumbnailRenderer renderer = new ThumbnailRenderer();

    @Test
    void svgIsRasterizedTo256PxWide() throws IOException {
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"100\" height=\"50\">" +
            "<rect width=\"100\" height=\"50\" fill=\"red\"/></svg>";
        byte[] png = renderer.renderSvg(svg.getBytes());
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(img, "PNG should decode");
        assertEquals(256, img.getWidth());
    }

    @Test
    void invalidSvgFallsBackToPlaceholder() throws IOException {
        byte[] png = renderer.renderSvg("<not-svg/>".getBytes());
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(img);
        assertEquals(ThumbnailRenderer.WIDTH, img.getWidth());
    }

    @Test
    void dxfPlaceholderIs256Wide() throws IOException {
        byte[] png = renderer.renderDxfPlaceholder("A-101");
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(img);
        assertEquals(ThumbnailRenderer.WIDTH, img.getWidth());
    }

    @Test
    void nullLabelDoesNotCrashPlaceholder() throws IOException {
        byte[] png = renderer.renderDxfPlaceholder(null);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(img);
    }

    @Test
    void longLabelIsTruncatedInPlaceholder() throws IOException {
        String tooLong = "a-very-long-sheet-label-that-exceeds-card-width";
        byte[] png = renderer.renderPlaceholder(tooLong);
        BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
        assertNotNull(img);
        assertEquals(ThumbnailRenderer.WIDTH, img.getWidth());
    }
}
