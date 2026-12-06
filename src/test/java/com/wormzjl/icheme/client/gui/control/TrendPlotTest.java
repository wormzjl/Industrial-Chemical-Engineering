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
        var a = TrendPlot.layout(BOX, List.of(), M).area();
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
        var a = TrendPlot.layout(BOX, List.of(), M).area();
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
        var narrow = TrendPlot.layout(new Rect(5, 91, 200, 96), List.of(), M).area();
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
        var layout = TrendPlot.layout(BOX, List.of(new TrendPlot.Line(new float[180], 0xFF1D9E75)), M);
        var a = layout.area();
        assertEquals(0, layout.hover(a.x0(), a.y0(), -1).sample());
        assertEquals(179, layout.hover(a.x1(), a.y0(), -1).sample());
        assertEquals(90, layout.hover(TrendPlot.x(a, 90, 180), a.y1(), -1).sample());
        assertNull(layout.hover(a.x0() - 1, a.y0(), -1), "the axis gutter cannot select a sample");
        assertNull(layout.hover(a.x0(), BOX.bottom(), -1), "under the box");
        assertNull(TrendPlot.layout(BOX, List.of(), M).hover(a.x0(), a.y0(), -1), "no points");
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
        var layout = TrendPlot.layout(BOX, lines, M);
        var a = layout.area();
        var c = new Recording();
        var marks = List.of("30 minutes ago", "20 min", "10 min", "now");
        layout.draw(c, marks, -1, layout.hover(TrendPlot.x(a, 108, 180), a.y0(), -1), "12 minutes ago", BOX);
        assertEquals(0, c.outside, "every fill and text inside the batch");
        for (var f : c.fills)
            assertTrue(f[0] >= BOX.x() && f[2] <= BOX.right() && f[1] >= BOX.y() && f[3] <= BOX.bottom(), "a fill outside the box: " + Arrays.toString(f));
        for (int i = 0; i < c.texts.size(); i++) {
            var at = c.textAt.get(i);
            assertTrue(at[0] >= BOX.x() && at[0] + M.width(c.texts.get(i)) <= BOX.right() && at[1] >= BOX.y() && at[1] + 8 <= BOX.bottom(),
                    "a text outside the box: " + c.texts.get(i));
        }
        int mid = (a.y0() + a.y1()) / 2;
        assertTrue(c.fills.stream().filter(f -> f[4] == 0xFF1D9E75 && f[0] >= a.x0()).allMatch(f -> f[1] <= mid && f[3] > mid),
                "the flat line at mid height");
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
        layout.draw(none, marks, -1, null, "", BOX);
        assertFalse(none.texts.contains(""), "no cursor, no cursor time");
    }

    @Test
    void theSeparateTraceLayerPreservesRunsGapsAndPlotLabels() {
        int blue = 0xFF5AA9E6, green = 0xFF1D9E75;
        var samples = new float[]{0, 0, 0, 2, Float.NaN, 1};
        var layout = TrendPlot.layout(BOX, List.of(new TrendPlot.Line(samples, blue), new TrendPlot.Line(new float[]{4}, green)), M);
        var marks = List.of("5 min", "now");
        var raster = new Recording();
        var layered = new Recording();
        record Stroke(float x0, float y0, float x1, float y1, float width, int colour) {}
        var strokes = new ArrayList<Stroke>();
        layout.draw(raster, marks, 0, null, "", BOX);
        layout.draw(layered, marks, 0, null, "", BOX,
                (x0, y0, x1, y1, width, colour) -> strokes.add(new Stroke(x0, y0, x1, y1, width, colour)));

        var area = layout.area();
        float bottom = area.y1() + 0.5f, top = area.y0() + 0.5f, right = area.x1() + 0.5f;
        float flatEnd = TrendPlot.x(area, 2, samples.length) + 0.5f, peak = TrendPlot.x(area, 3, samples.length) + 0.5f;
        float isolated = TrendPlot.y(area, 1, 0, 2) + 0.5f, flat = TrendPlot.y(area, 4, 4, 4) + 0.5f;
        assertEquals(List.of(new Stroke(area.x0() + 0.5f, bottom, flatEnd, bottom, 1, blue),
                new Stroke(flatEnd, bottom, peak, top, 1, blue),
                new Stroke(right, isolated, right, isolated, 1, blue),
                new Stroke(right, flat, right, flat, 1, green)), strokes);
        assertTrue(raster.fills.stream().anyMatch(f -> f[4] == blue && f[0] >= area.x0()));
        assertTrue(layered.fills.stream().noneMatch(f -> (f[4] == blue || f[4] == green) && f[0] >= area.x0()));
        assertEquals(raster.texts, layered.texts);
        for (int i = 0; i < raster.textAt.size(); i++) assertArrayEquals(raster.textAt.get(i), layered.textAt.get(i));
    }

    @Test
    void theRulerAndHoverIdentifyThePenInItsDisplayUnits() {
        var pressure = new TrendPlot.Line(new float[]{100_000, 125_000, 200_000}, 0xFF1D9E75, "PT-101", "bar", pa -> pa / 100_000, List.of());
        var temperature = new TrendPlot.Line(new float[]{273.15f, 348.15f, 373.15f}, 0xFFEF9F27, "TT-101", "°C",
                kelvin -> kelvin - 273.15, List.of());
        var layout = TrendPlot.layout(BOX, List.of(pressure, temperature), M);
        var a = layout.area();
        int x = TrendPlot.x(a, 1, 3);
        assertEquals(List.of("2", "1.75", "1.5", "1.25", "1"), layout.ticks(0).stream().map(TrendPlot.Tick::text).toList());
        assertEquals(List.of("100", "75", "50", "25", "0"), layout.ticks(1).stream().map(TrendPlot.Tick::text).toList());
        var hover = layout.hover(x, a.y0() + 4, 0);
        assertEquals(1, hover.sample());
        assertEquals(1, hover.pen(), "the temperature trace lies closest to the pointer");
        var c = new Recording();
        layout.draw(c, List.of("30 minutes ago", "now"), 0, hover, "10 seconds ago", BOX);
        assertTrue(c.texts.contains("2  TT-101 (°C)"));
        assertTrue(c.texts.contains("2  TT-101  75.00 °C"));
        assertTrue(c.texts.contains("10 seconds ago"));
        var idle = new Recording();
        layout.draw(idle, List.of("30 minutes ago", "now"), 0, null, "", BOX);
        assertTrue(idle.texts.contains("1  PT-101 (bar)"));
    }

    @Test
    void aMissingSampleStaysMissingAndTheCompactCursorStillShowsAValue() {
        var box = new Rect(20, 15, 168, 43);
        var pressure = new TrendPlot.Line(new float[]{100_000, Float.NaN, 100_000}, 0xFF1D9E75, "PT-101", "bar",
                pa -> pa / 100_000, List.of());
        var layout = TrendPlot.layout(box, List.of(pressure), M);
        var a = layout.area();
        assertEquals(List.of("1.00"), layout.ticks(0).stream().map(TrendPlot.Tick::text).toList());
        var c = new Recording();
        int pointerY = (a.y0() + a.y1()) / 2;
        layout.draw(c, List.of("30 minutes ago", "now"), -1,
                layout.hover(TrendPlot.x(a, 1, 3), pointerY, -1), "10 seconds ago", box);
        assertTrue(c.texts.stream().anyMatch(text -> text.endsWith("—")));
        var available = new Recording();
        layout.draw(available, List.of("30 minutes ago", "now"), -1, layout.hover(a.x1(), pointerY, -1), "now", box);
        assertTrue(available.texts.stream().anyMatch(text -> text.endsWith("1.00 bar")));
        for (int i = 0; i < available.texts.size(); i++) {
            var at = available.textAt.get(i);
            assertTrue(at[0] >= box.x() && at[0] + M.width(available.texts.get(i)) <= box.right()
                    && at[1] >= box.y() && at[1] + M.height() <= box.bottom());
        }
    }

    @Test
    void aNarrowRangeKeepsDistinctLabelsAndAnAlarmOnlyShowsItsStates() {
        var precise = new TrendPlot.Line(new float[]{100_000, 100_001}, 0xFF1D9E75, "PT-101", "bar", pa -> pa / 100_000, List.of());
        var alarm = new TrendPlot.Line(new float[]{0, .5f, 1}, 0xFFEF9F27, "PA-101", "", x -> x, List.of("Clear", "Raised"));
        var layout = TrendPlot.layout(BOX, List.of(precise, alarm), M);
        assertEquals(5, layout.ticks(0).stream().map(TrendPlot.Tick::text).distinct().count());
        assertEquals(List.of("Raised", "Clear"), layout.ticks(1).stream().map(TrendPlot.Tick::text).toList());
        assertEquals("Raised", alarm.value(.5f));
    }
}
