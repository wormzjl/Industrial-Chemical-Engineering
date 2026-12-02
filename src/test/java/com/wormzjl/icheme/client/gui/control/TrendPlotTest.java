package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A console's trend plot (batch 2026-12-01-control-system, brief 11 step 4): each line on its own scale, a flat line at mid
 * height, a gap where a point has no signal, the number at the oldest point, the cursor from the pointer, everything inside the box.
 */
class TrendPlotTest {
    private static final Measure M = Measure.fixed(6);
    private static final Rect BOX = new Rect(5, 91, 454, 96);

    /** Records the fills and texts, and whether they ran inside a batch. */
    private static final class Recording implements Canvas {
        final List<int[]> fills = new ArrayList<>();
        final List<String> texts = new ArrayList<>();
        final List<int[]> textAt = new ArrayList<>();
        int depth, outside;

        @Override
        public Measure measure() {
            return M;
        }

        @Override
        public void batch(Runnable body) {
            depth++;
            try {
                body.run();
            } finally {
                depth--;
            }
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            if (depth == 0) outside++;
            fills.add(new int[]{x0, y0, x1, y1, argb});
        }

        @Override
        public void text(String text, int x, int y, int argb) {
            if (depth == 0) outside++;
            texts.add(text);
            textAt.add(new int[]{x, y, argb});
        }

        @Override
        public void text(String text, float x, float y, float scale, int argb) {
            text(text, (int) x, (int) y, argb);
        }

        @Override
        public void clip(Rect area) {}

        @Override
        public void unclip() {}
    }

    @Test
    void eachLineTakesItsOwnScaleAndAFlatLineStandsAtMidHeight() {
        var a = TrendPlot.Area.of(BOX);
        assertEquals(a.y1(), TrendPlot.y(a, 50, 50, 60), "the least at the bottom level");
        assertEquals(a.y0(), TrendPlot.y(a, 60, 50, 60), "the most at the top level");
        assertEquals(a.y0(), TrendPlot.y(a, 5.5f, 3.5f, 5.5f), "another line's most at the same top");
        assertEquals((a.y0() + a.y1()) / 2, TrendPlot.y(a, 7, 7, 7), "flat: mid height");
        assertArrayEquals(new float[]{50, 60}, TrendPlot.range(new float[]{Float.NaN, 50, 60, Float.NaN}));
        assertNull(TrendPlot.range(new float[]{Float.NaN, Float.NaN}));
        assertEquals(a.x0(), TrendPlot.x(a, 0, 180));
        assertEquals(a.x1(), TrendPlot.x(a, 179, 180), "the right edge is now");
    }

    @Test
    void noTwoNumbersOrMarksCoverEachOther() {
        var a = TrendPlot.Area.of(BOX);
        // Three lines starting at the same place (their least), as lines on their own scales often do.
        var numbers = new int[][] {{a.x0(), a.y1()}, {a.x0(), a.y1()}, null, {a.x0(), a.y1() - 3}};
        var places = TrendPlot.numberPlaces(a, numbers, M);
        assertEquals(3, places.size());
        for (int i = 0; i < places.size(); i++)
            for (int j = 0; j < i; j++) {
                var p = places.get(i);
                var q = places.get(j);
                assertTrue(p[1] >= q[1] + M.width(String.valueOf(q[0] + 1)) + 2 || q[1] >= p[1] + M.width(String.valueOf(p[0] + 1)) + 2
                        || Math.abs(p[2] - q[2]) >= 9, "numbers " + (p[0] + 1) + " and " + (q[0] + 1) + " cover each other");
            }
        // A narrow plot keeps the oldest mark and now, and drops a third that would run into them.
        var narrow = TrendPlot.Area.of(new Rect(5, 91, 200, 96));
        var marks = List.of("30 minutes ago", "20 min", "10 min", "now");
        var kept = TrendPlot.markPlaces(narrow, marks, M);
        assertEquals(0, kept.getFirst()[0]);
        assertEquals(3, kept.getLast()[0]);
        for (int i = 1; i < kept.size(); i++)
            assertTrue(kept.get(i)[1] >= kept.get(i - 1)[1] + M.width(marks.get(kept.get(i - 1)[0])) + 4, "marks " + i + " apart");
        assertEquals(4, TrendPlot.markPlaces(a, marks, M).size(), "a wide plot keeps every mark");
    }

    @Test
    void thePointerGivesThePointUnderIt() {
        var a = TrendPlot.Area.of(BOX);
        assertEquals(0, TrendPlot.pointAt(BOX, 180, a.x0(), BOX.y() + 20));
        assertEquals(179, TrendPlot.pointAt(BOX, 180, a.x1(), BOX.y() + 20));
        assertEquals(179, TrendPlot.pointAt(BOX, 180, BOX.right() - 1, BOX.y() + 20), "the margin reads as its edge");
        assertEquals(90, TrendPlot.pointAt(BOX, 180, TrendPlot.x(a, 90, 180), BOX.bottom() - 1));
        assertEquals(-1, TrendPlot.pointAt(BOX, 180, BOX.x() - 1, BOX.y() + 20), "off the box");
        assertEquals(-1, TrendPlot.pointAt(BOX, 180, a.x0(), BOX.bottom()), "under the box");
        assertEquals(-1, TrendPlot.pointAt(BOX, 0, a.x0(), BOX.y() + 20), "no points");
        assertEquals(295, TrendPlot.age(0, 60, 300), "the oldest point of 5 minutes");
        assertEquals(0, TrendPlot.age(59, 60, 300));
        assertEquals(720, TrendPlot.age(180 - 1 - 72, 180, 1800), "12 minutes ago on 30 minutes");
    }

    @Test
    void theDrawingStaysInItsBoxInOneBatchWithGapsAndNumbers() {
        var flat = new float[180];
        Arrays.fill(flat, 4.2f);
        var gappy = new float[180];
        for (int i = 0; i < 180; i++) gappy[i] = i < 40 || (i >= 100 && i < 110) ? Float.NaN : (float) Math.sin(i / 9.0);
        var lines = List.of(new TrendPlot.Line(flat, 0xFF1D9E75), new TrendPlot.Line(gappy, 0xFFEF9F27), new TrendPlot.Line(new float[180], 0xFF5AA9E6));
        Arrays.fill(lines.get(2).points(), Float.NaN);
        var c = new Recording();
        TrendPlot.draw(c, BOX, lines, List.of("30 minutes ago", "20 min", "10 min", "now"), 108, "12 minutes ago", M);
        assertEquals(0, c.outside, "every fill and text inside the batch");
        for (var f : c.fills)
            assertTrue(f[0] >= BOX.x() && f[2] <= BOX.right() && f[1] >= BOX.y() && f[3] <= BOX.bottom(), "a fill outside the box: " + Arrays.toString(f));
        for (int i = 0; i < c.texts.size(); i++) {
            var at = c.textAt.get(i);
            assertTrue(at[0] >= BOX.x() && at[0] + M.width(c.texts.get(i)) <= BOX.right() && at[1] >= BOX.y() && at[1] + 8 <= BOX.bottom(),
                    "a text outside the box: " + c.texts.get(i));
        }
        var a = TrendPlot.Area.of(BOX);
        int mid = (a.y0() + a.y1()) / 2;
        assertTrue(c.fills.stream().filter(f -> f[4] == 0xFF1D9E75).allMatch(f -> f[1] <= mid && f[3] > mid), "the flat line at mid height");
        // The gap: no fill of the second line over its points 100 to 109.
        int gx0 = TrendPlot.x(a, 100, 180), gx1 = TrendPlot.x(a, 109, 180);
        assertTrue(c.fills.stream().filter(f -> f[4] == 0xFFEF9F27).noneMatch(f -> f[0] > gx0 && f[0] < gx1), "a gap where a point has no signal");
        assertTrue(c.fills.stream().noneMatch(f -> f[4] == 0xFF5AA9E6), "a line with no signal at all draws nothing");
        // Numbers 1 and 2 at their oldest points; none for the line with no point.
        assertTrue(c.texts.contains("1") && c.texts.contains("2") && !c.texts.contains("3"));
        int two = c.texts.indexOf("2");
        assertEquals(TrendPlot.x(a, 40, 180) + 2, c.textAt.get(two)[0], "the number at the oldest point with a signal");
        assertTrue(c.texts.contains("12 minutes ago") && c.texts.contains("now"));
        // The cursor at its point: a line from the top level to the bottom one.
        int cx = TrendPlot.x(a, 108, 180);
        assertTrue(c.fills.stream().anyMatch(f -> f[0] == cx && f[2] == cx + 1 && f[1] <= a.y0() && f[3] > a.y1()), "the cursor line");
        // The fills first, then the texts: one run of each.
        var none = new Recording();
        TrendPlot.draw(none, BOX, lines, List.of("30 minutes ago", "20 min", "10 min", "now"), -1, "", M);
        assertFalse(none.texts.contains(""), "no cursor, no cursor time");
    }
}
