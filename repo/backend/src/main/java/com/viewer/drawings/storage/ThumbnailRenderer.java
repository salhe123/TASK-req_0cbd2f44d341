package com.viewer.drawings.storage;

import org.apache.batik.transcoder.TranscoderException;
import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.PNGTranscoder;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Produces a 256px-wide PNG thumbnail.
 * <ul>
 *   <li>SVG → rasterised via Apache Batik's PNGTranscoder.</li>
 *   <li>DXF → placeholder card with the sheet number, since real DXF
 *       rasterisation would require a full geometry engine.</li>
 * </ul>
 */
@Component
public class ThumbnailRenderer {

    public static final int WIDTH = 256;

    public byte[] renderSvg(byte[] svgBytes) {
        try {
            PNGTranscoder transcoder = new PNGTranscoder();
            transcoder.addTranscodingHint(PNGTranscoder.KEY_WIDTH, (float) WIDTH);
            TranscoderInput input = new TranscoderInput(new ByteArrayInputStream(svgBytes));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            transcoder.transcode(input, new TranscoderOutput(out));
            return out.toByteArray();
        } catch (TranscoderException ex) {
            return renderPlaceholder("SVG");
        }
    }

    public byte[] renderDxfPlaceholder(String sheetNumber) {
        return renderPlaceholder(sheetNumber != null ? sheetNumber : "DXF");
    }

    public byte[] renderPlaceholder(String label) {
        int height = 160;
        BufferedImage image = new BufferedImage(WIDTH, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(new Color(0x1E, 0x1E, 0x1E));
            g.fillRect(0, 0, WIDTH, height);
            g.setColor(new Color(0xE0, 0xE0, 0xE0));
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 18));
            String text = truncate(label, 24);
            int x = 16, y = height / 2 + 6;
            g.drawString(text, x, y);
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 11));
            g.setColor(new Color(0x9C, 0x9C, 0x9C));
            g.drawString("Preview not available", x, y + 24);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "PNG", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException("failed to render placeholder thumbnail", ex);
        } finally {
            g.dispose();
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
