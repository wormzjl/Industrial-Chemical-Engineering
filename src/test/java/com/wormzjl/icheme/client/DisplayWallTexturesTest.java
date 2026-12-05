package com.wormzjl.icheme.client;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.science.control.WallShapes;
import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DisplayWallTexturesTest {
    @Test
    void wallFontPackagesTheEngineeringGlyphsAndKeepsMinecraftFallback() throws Exception {
        String folder = "/assets/icheme/font/";
        try (var definition = getClass().getResourceAsStream(folder + "display_wall.json")) {
            assertNotNull(definition);
            var providers = JsonParser.parseReader(new InputStreamReader(definition, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("providers");
            var first = providers.get(0).getAsJsonObject();
            assertEquals("ttf", first.get("type").getAsString());
            assertEquals("icheme:lato_semibold.ttf", first.get("file").getAsString());
            var fallback = providers.get(1).getAsJsonObject();
            assertEquals("reference", fallback.get("type").getAsString());
            assertEquals("minecraft:default", fallback.get("id").getAsString());
        }
        try (var face = getClass().getResourceAsStream(folder + "lato_semibold.ttf")) {
            assertNotNull(face);
            var font = Font.createFont(Font.TRUETYPE_FONT, face);
            assertEquals(-1, font.canDisplayUpTo("Débit, presión, 26.5 °C, m³/h, ΔP, µm"));
        }
    }

    @Test
    void allWallSizesKeepTheOriginalFramebufferBudget() {
        for (int cols = WallShapes.MIN_COLS; cols <= WallShapes.MAX_COLS; cols++) {
            for (int rows = WallShapes.MIN_ROWS; rows <= WallShapes.MAX_ROWS; rows++) {
                int density = DisplayWallTextures.targetPixelsPerPanel(cols, rows);
                assertTrue(density > 0 && density <= WallPainter.CELL);
                assertTrue(cols * rows * density * density <= 1024 * 640);
                assertTrue(density == WallPainter.CELL || cols * rows * (density + 1) * (density + 1) > 1024 * 640);
            }
        }
        assertEquals(128, DisplayWallTextures.targetPixelsPerPanel(8, 5));
        assertEquals(64, DisplayWallTextures.targetPixelsPerPanel(16, 10));
    }

    @Test
    void reducedDensityScalesClipsAndKeepsThinLinesVisible() {
        var target = new Recording(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        assertSame(target, DisplayWallTextures.paintCanvas(target, 128));
        var wall = DisplayWallTextures.paintCanvas(target, 64);
        wall.clip(new Rect(0, 0, 2048, 1280));
        wall.clip(new Rect(5, 13, 6, 9));
        wall.hLine(5, 12, 12, 0);
        wall.hLine(5, 12, 15, 0);
        wall.vLine(8, 12, 23, 0);
        wall.vLine(11, 12, 23, 0);

        assertEquals(List.of(new Rect(0, 0, 1024, 640), new Rect(2, 6, 3, 5)), target.clips());
        assertEquals(List.of(new Rect(2, 6, 4, 1), new Rect(2, 7, 4, 1),
                new Rect(4, 6, 1, 5), new Rect(5, 6, 1, 5)), target.fills());
    }

    @Test
    void reducedDensityUsesNativeFontMetricsAndPixelAlignedGlyphs() {
        var target = new Recording(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        var wall = DisplayWallTextures.paintCanvas(target, 64);
        assertEquals(36, wall.measure().width("123"));
        assertEquals(18, wall.measure().height());
        assertEquals("12", wall.measure().cut("123", 35));
        wall.text("123", 17.5f, 23.25f, 1, 0);
        assertEquals(List.of(new Text("123", 8, 11, 1)), target.texts());
    }

    private record Text(String text, float x, float y, float scale) {}

    private record Recording(List<Rect> fills, List<Rect> clips, List<Text> texts) implements Canvas {
        @Override public Measure measure() { return Measure.fixed(6); }

        @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
            fills.add(new Rect(x0, y0, x1 - x0, y1 - y0));
        }

        @Override public void text(String text, int x, int y, int argb) {}
        @Override public void text(String text, float x, float y, float scale, int argb) { texts.add(new Text(text, x, y, scale)); }
        @Override public void clip(Rect area) { clips.add(area); }
        @Override public void unclip() {}
    }
}
