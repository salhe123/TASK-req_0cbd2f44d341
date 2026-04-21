package com.viewer.markups;

import java.awt.Color;
import java.util.Set;

public enum MarkupColor {
    RED(0xE53935),
    BLUE(0x1E88E5),
    GREEN(0x43A047),
    BLACK(0x111111);

    private final int rgb;

    MarkupColor(int rgb) { this.rgb = rgb; }

    public int rgb() { return rgb; }

    public Color awtColor() {
        return new Color(rgb);
    }

    public static final Set<MarkupColor> PALETTE = Set.of(RED, BLUE, GREEN, BLACK);
}
