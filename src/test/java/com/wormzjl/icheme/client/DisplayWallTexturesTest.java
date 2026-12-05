package com.wormzjl.icheme.client;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.control.WallDetails;
import com.wormzjl.icheme.client.gui.control.WallPainter;
import com.wormzjl.icheme.science.control.WallShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DisplayWallTexturesTest {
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

    @Test
    void foregroundLabelsKeepTheirLogicalSizeAndClippedTextStaysInTheFramebuffer() {
        var detail = DisplayWallTextures.foregroundCapture("FLOWSHEET", 64);
        assertNotNull(detail);
        var font = Measure.fixed(6);
        var clip = new Rect(5, 8, 45, 20);
        assertTrue(detail.label("PT-1", 8, 10, 1, 0xffeeeeee, font, clip));
        assertFalse(detail.label("PT-2", 28, 10, 1, 0xffeeeeee, font, clip));
        assertFalse(detail.label("PT-3", 8, 23, 1, 0xffeeeeee, font, clip));
        detail.stroke(20, 40, 24, 52, 1, 0xff35c5a5);

        var picture = detail.finish();
        assertEquals(List.of(new WallDetails.Label("PT-1", 16, 20, 2, 0xffeeeeee)), picture.labels());
        assertEquals(List.of(new WallDetails.Stroke(20, 40, 24, 52, 2, 0xff35c5a5)), picture.strokes());
    }

    @Test
    void otherMirroredPagesStillUseTheForeground() {
        assertNotNull(DisplayWallTextures.foregroundCapture("TAGS", 128));
        assertNotNull(DisplayWallTextures.foregroundCapture("TRENDS", 128));
        assertNull(DisplayWallTextures.foregroundCapture("", 128));
    }

    @Test
    void flowReversalDoesNotInvalidateTheCachedScreenPicture() {
        var origin = new BlockPos(100, 20, -100);
        try {
            var picture = new CompoundTag();
            picture.putString("plant", "same plant");
            var signs = new CompoundTag();
            signs.putByte("charge", (byte) 1);
            picture.put("flowDirections", signs);
            DisplayWallViews.accept(origin, picture, 100);
            var first = DisplayWallViews.get(origin);
            assertNotNull(first);
            assertEquals(1, first.flowDirections().getByte("charge"));
            assertFalse(first.view().contains("flowDirections"));

            var reverse = picture.copy();
            reverse.getCompound("flowDirections").putByte("charge", (byte) -1);
            DisplayWallViews.accept(origin, reverse, 200);
            var next = DisplayWallViews.get(origin);
            assertNotNull(next);
            assertEquals(first.serial(), next.serial());
            assertEquals(-1, next.flowDirections().getByte("charge"));
            assertEquals(1, picture.getCompound("flowDirections").getByte("charge"));

            reverse.putString("plant", "new plant");
            DisplayWallViews.accept(origin, reverse, 300);
            var changed = DisplayWallViews.get(origin);
            assertNotNull(changed);
            assertTrue(changed.serial() > next.serial());
        } finally {
            DisplayWallViews.forget(origin);
        }
    }

    @Test
    void glyphCoverageBoundsKeepTheLastTexelButExcludeTheAtlasGutter() {
        int packed = WallText.packGlyphBounds(173.01f / 256, 249.01f / 256, 185.99f / 256, 255.99f / 256);
        assertEquals(173, packed & 255);
        assertEquals(185, packed >>> 8 & 255);
        assertEquals(249, packed >>> 16 & 255);
        assertEquals(255, packed >>> 24);
    }

    @Test
    void theDisplayAndItsLettersAreInFrontOfTheFullBlockForEveryFacing() {
        for (var facing : Direction.Plane.HORIZONTAL) {
            var face = DisplayWallRenderer.face(facing, 4);
            var backdrop = face.transformPosition(new Vector3f(7 * WallPainter.CELL / 2f, 2 * WallPainter.CELL, 0));
            var glyph = face.transformPosition(new Vector3f(7 * WallPainter.CELL / 2f, 2 * WallPainter.CELL, WallText.DEPTH));
            var normal = new Vector3f(facing.getStepX(), 0, facing.getStepZ());
            double distance = backdrop.sub(.5f, 0, .5f, new Vector3f()).dot(normal);
            assertEquals(.5 + DisplayWallRenderer.FRONT, distance, 1e-6, facing.name());
            assertEquals(WallText.DEPTH / WallPainter.CELL, glyph.sub(backdrop, new Vector3f()).dot(normal), 1e-6);
        }
    }

    @Test
    void repaintPrefersTheFocusedWallAndThenTheNearestWall() {
        assertTrue(DisplayWallTextures.takesPriority(true, 25, false, 4));
        assertFalse(DisplayWallTextures.takesPriority(false, 4, true, 25));
        assertTrue(DisplayWallTextures.takesPriority(false, 4, false, 25));
        assertFalse(DisplayWallTextures.takesPriority(false, 25, false, 4));
        assertFalse(DisplayWallTextures.takesPriority(false, 4, false, 4));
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
