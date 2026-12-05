package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;

import java.util.ArrayList;
import java.util.List;

/** Text and data traces captured with a display wall's background, in the wall's logical coordinates. */
public record WallDetails(List<Label> labels, List<Stroke> strokes) {
    public static final WallDetails EMPTY = new WallDetails(List.of(), List.of());

    public WallDetails {
        labels = List.copyOf(labels);
        strokes = List.copyOf(strokes);
    }

    public record Label(String text, float x, float y, float scale, int colour) {}

    public record Stroke(float x0, float y0, float x1, float y1, float width, int colour) {}

    /** Collects details during the paint that made the framebuffer picture, never during world rendering. */
    public static final class Capture {
        private final float logicalPerPixel;
        private final List<Label> labels = new ArrayList<>();
        private final List<Stroke> strokes = new ArrayList<>();

        public Capture(int pixelsPerPanel) {
            logicalPerPixel = (float) WallPainter.CELL / pixelsPerPanel;
        }

        /**
         * The text arrives in target pixels. Let the target handle any label that may be clipped, including its glyph overhang.
         */
        public boolean label(String text, float x, float y, float scale, int colour, Measure font, Rect clip) {
            if (text.isEmpty()) return true;
            if (x - 1 < clip.x() || y - 1 < clip.y()
                    || x + font.width(text) * scale + 1 > clip.right()
                    || y + font.height() * scale + 1 > clip.bottom()) return false;
            labels.add(new Label(text, x * logicalPerPixel, y * logicalPerPixel, scale * logicalPerPixel, colour));
            return true;
        }

        /** The chart already supplies its logical coordinates. Keep the weight of at least one framebuffer pixel. */
        public void stroke(float x0, float y0, float x1, float y1, float width, int colour) {
            strokes.add(new Stroke(x0, y0, x1, y1, Math.max(logicalPerPixel, width), colour));
        }

        public WallDetails finish() {
            return new WallDetails(labels, strokes);
        }
    }
}
