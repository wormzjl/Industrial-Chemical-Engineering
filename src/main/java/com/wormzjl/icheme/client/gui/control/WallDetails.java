package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.FlowsheetPainter;

import java.util.ArrayList;
import java.util.List;

/** Text, data traces and arrow positions captured with a display wall's background, in the wall's logical coordinates. */
public record WallDetails(List<Label> labels, List<Stroke> strokes, List<Arrow> arrows) {
    public static final WallDetails EMPTY = new WallDetails(List.of(), List.of(), List.of());

    public WallDetails {
        labels = List.copyOf(labels);
        strokes = List.copyOf(strokes);
        arrows = List.copyOf(arrows);
    }

    public record Label(String text, float x, float y, float scale, int colour) {}

    public record Stroke(float x0, float y0, float x1, float y1, float width, int colour) {}

    public record Arrow(String stream, int direction, List<Rect> rows, int colour) {}

    /** Collects details during the paint that made the framebuffer picture, never during world rendering. */
    public static final class Capture {
        private final float logicalPerPixel;
        private final List<Label> labels = new ArrayList<>();
        private final List<Stroke> strokes = new ArrayList<>();
        private final List<Arrow> arrows = new ArrayList<>();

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

        public void arrow(String stream, int direction, FlowsheetPainter.Arrow head, Rect clip, int colour) {
            var rows = new ArrayList<Rect>();
            head.fill((x0, y0, x1, y1) -> {
                int left = Math.max(x0, clip.x()), top = Math.max(y0, clip.y());
                int right = Math.min(x1, clip.right()), bottom = Math.min(y1, clip.bottom());
                if (right > left && bottom > top) rows.add(new Rect(left, top, right - left, bottom - top));
            });
            if (!rows.isEmpty()) arrows.add(new Arrow(stream, direction, List.copyOf(rows), colour));
        }

        public WallDetails finish() {
            return new WallDetails(labels, strokes, arrows);
        }
    }
}
