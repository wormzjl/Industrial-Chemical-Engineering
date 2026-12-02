package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;

import java.util.ArrayList;
import java.util.List;

/**
 * A console's trend plot on the glass (batch 2026-12-01-control-system, brief 11): the grid (four levels; a time line every
 * third of the span, its time under it; the right edge is now), each reading's line on its own scale from its least to its most
 * over the span (a flat line at mid height), a gap where a point has no signal, the line's number at its oldest point, and the
 * cursor with its time written out. Every fill and text draws inside one {@link Canvas#batch}, the fills first. No Minecraft class.
 */
public final class TrendPlot {
    private TrendPlot() {}

    /** One reading's line: its points, oldest first ({@code NaN} a gap), and its colour. */
    public record Line(float[] points, int colour) {}

    /** The room the plot keeps inside its box: above the top level, at the left and right, and under the bottom one for the times. */
    public static final int TOP = 4, LEFT = 2, RIGHT = 3, BOTTOM = 13;
    /** The plot's height on the glass, and the least it takes. */
    public static final int HEIGHT = 96, MIN_HEIGHT = 80;
    /** The grid's levels. */
    public static final int LEVELS = 4;
    /** The grid's lines. */
    public static final int GRID = 0xFF2C3A43;

    /** The plotting area inside box {@code box}: the lines run from {@code x0} (oldest) to {@code x1} (now), {@code y0} (most) to {@code y1} (least). */
    public record Area(int x0, int y0, int x1, int y1) {
        public static Area of(Rect box) {
            return new Area(box.x() + LEFT, box.y() + TOP, box.right() - RIGHT, box.bottom() - BOTTOM);
        }
    }

    /** The x of point {@code i} of {@code points}. */
    public static int x(Area a, int i, int points) {
        if (points < 2) return a.x1();
        return a.x0() + (int) Math.round((a.x1() - a.x0()) * i / (double) (points - 1));
    }

    /** The point of {@code points} under the pointer at {@code (mx, my)}, -1 where the pointer is off the box {@code box}. */
    public static int pointAt(Rect box, int points, int mx, int my) {
        var a = Area.of(box);
        if (points < 1 || mx < box.x() || mx >= box.right() || my < box.y() || my >= box.bottom()) return -1;
        if (points == 1) return 0;
        int at = (int) Math.round((Math.clamp(mx, a.x0(), a.x1()) - a.x0()) * (points - 1) / (double) (a.x1() - a.x0()));
        return Math.clamp(at, 0, points - 1);
    }

    /** The y of {@code v} on a line's scale from {@code least} to {@code most}; mid height where the two are one. */
    public static int y(Area a, float v, float least, float most) {
        if (!(most > least)) return (a.y0() + a.y1()) / 2;
        return (int) Math.round(a.y1() - (v - least) / (double) (most - least) * (a.y1() - a.y0()));
    }

    /** The least and most of {@code points} with a signal; null where none has one. */
    public static float[] range(float[] points) {
        float least = Float.POSITIVE_INFINITY, most = Float.NEGATIVE_INFINITY;
        for (float v : points) {
            if (Float.isNaN(v)) continue;
            least = Math.min(least, v);
            most = Math.max(most, v);
        }
        return least <= most ? new float[] {least, most} : null;
    }

    /** How long ago point {@code i} of {@code points} over a span of {@code seconds} is, seconds: the newest is now. */
    public static int age(int i, int points, int seconds) {
        return (int) Math.round((points - 1 - i) * (double) seconds / points);
    }

    /** A time {@code seconds} ago written out: "now", "40 seconds ago", "12 minutes 35 seconds ago", "1 hour 20 minutes ago". */
    public static String ago(int seconds, HeatControlColumn.Texts t) {
        if (seconds <= 0) return t.get("control.dcs.trends.now");
        return t.get("control.dcs.trends.ago", duration(seconds, t));
    }

    /** {@code seconds} written out in hours, minutes and seconds, the parts that are not 0, at most two. */
    public static String duration(int seconds, HeatControlColumn.Texts t) {
        int h = seconds / 3600, min = seconds % 3600 / 60, s = seconds % 60;
        var parts = new ArrayList<String>();
        if (h > 0) parts.add(part(h, "hour", t));
        if (min > 0) parts.add(part(min, "minute", t));
        if (s > 0 && h == 0) parts.add(part(s, "second", t));
        return String.join(" ", parts);
    }

    private static String part(int n, String unit, HeatControlColumn.Texts t) {
        return t.get("control.dcs.trends." + unit + (n == 1 ? "" : "s"), n);
    }

    /**
     * The times under the time lines of a span of {@code seconds}, oldest first: the span ago ("30 minutes ago"), its thirds in
     * minutes and seconds ("20 min", "3 min 20 s"), and "now".
     */
    public static List<String> marks(int seconds, HeatControlColumn.Texts t) {
        var marks = new ArrayList<String>();
        marks.add(t.get("control.dcs.trends.ago", duration(seconds, t)));
        for (int k = 2; k >= 1; k--) {
            int ago = seconds * k / 3, min = ago / 60, s = ago % 60;
            String mark = min > 0 ? t.get("control.dcs.trends.mark.min", min) : "";
            if (s > 0) mark = (mark + " " + t.get("control.dcs.trends.mark.s", s)).strip();
            marks.add(mark);
        }
        marks.add(t.get("control.dcs.trends.now"));
        return marks;
    }

    /**
     * Where the time marks stand under the bottom level: {@code {mark, x}} each, the oldest at the left edge and now at the
     * right always, a third's centred on its line only where it keeps 4 px from the marks beside it.
     */
    static List<int[]> markPlaces(Area a, List<String> marks, Measure m) {
        int n = marks.size();
        var xs = new int[n];
        for (int i = 0; i < n; i++) {
            int gx = a.x0() + (a.x1() - a.x0()) * i / (n - 1), w = m.width(marks.get(i));
            xs[i] = i == 0 ? gx + 2 : i == n - 1 ? gx - w - 1 : gx - w / 2;
        }
        var out = new ArrayList<int[]>();
        out.add(new int[] {0, xs[0]});
        int end = xs[0] + m.width(marks.getFirst());
        for (int i = 1; i < n - 1; i++)
            if (xs[i] >= end + 4 && xs[i] + m.width(marks.get(i)) + 4 <= xs[n - 1]) {
                out.add(new int[] {i, xs[i]});
                end = xs[i] + m.width(marks.get(i));
            }
        if (n > 1) out.add(new int[] {n - 1, xs[n - 1]});
        return out;
    }

    /**
     * Where the lines' numbers stand: {@code {line, x, y}} each, beside its oldest point with a signal ({@code numbers}, null
     * for a line with none), moved right past a number already there so no two cover each other.
     */
    static List<int[]> numberPlaces(Area a, int[][] numbers, Measure m) {
        var out = new ArrayList<int[]>();
        for (int l = 0; l < numbers.length; l++) {
            if (numbers[l] == null) continue;
            int w = m.width(String.valueOf(l + 1)), x = numbers[l][0] + 2, y = Math.clamp(numbers[l][1] - 9, a.y0(), a.y1() - 8);
            boolean moved = true;
            while (moved) {
                moved = false;
                for (var p : out) {
                    int pw = m.width(String.valueOf(p[0] + 1));
                    if (x < p[1] + pw + 2 && p[1] < x + w + 2 && Math.abs(y - p[2]) < 9) {
                        x = p[1] + pw + 3;
                        moved = true;
                    }
                }
            }
            out.add(new int[] {l, Math.min(x, a.x1() - w), y});
        }
        return out;
    }

    /**
     * Draws the plot in {@code box} (its glass drawn by the caller): {@code lines} numbered from 1 in their order, the time
     * marks {@code marks} ({@link #marks}), and the cursor at point {@code cursor} with its time {@code cursorTime} (none where
     * {@code cursor} is -1).
     */
    public static void draw(Canvas c, Rect box, List<Line> lines, List<String> marks, int cursor, String cursorTime, Measure m) {
        var a = Area.of(box);
        int points = lines.isEmpty() ? 0 : lines.getFirst().points().length;
        c.batch(() -> {
            for (int i = 0; i <= LEVELS; i++) c.hLine(a.x0(), a.x1(), a.y0() + (a.y1() - a.y0()) * i / LEVELS, i == LEVELS ? Palette.LINE : GRID);
            int n = marks.size();
            for (int i = 0; i < n; i++) c.vLine(a.x0() + (a.x1() - a.x0()) * i / (n - 1), a.y0() - 1, a.y1() + 1, GRID);
            var numbers = new int[lines.size()][];
            for (int l = 0; l < lines.size(); l++) {
                var line = lines.get(l);
                var range = range(line.points());
                if (range == null) continue;
                int lastX = Integer.MIN_VALUE, lastY = 0;
                var p = line.points();
                for (int i = 0; i < p.length; i++) {
                    if (Float.isNaN(p[i])) {
                        lastX = Integer.MIN_VALUE;
                        continue;
                    }
                    int px = x(a, i, p.length), py = y(a, p[i], range[0], range[1]);
                    if (numbers[l] == null) numbers[l] = new int[] {px, py};
                    if (lastX == Integer.MIN_VALUE) c.fill(px, py, px + 1, py + 1, line.colour());
                    else if (px == lastX) c.fill(px, Math.min(lastY, py), px + 1, Math.max(lastY, py) + 1, line.colour());
                    else
                        // Each pixel column from the last point to this one: a run from the line's height there to the next.
                        for (int x = lastX + 1, prev = lastY; x <= px; x++) {
                            int y = (int) Math.round(lastY + (py - lastY) * (x - lastX) / (double) (px - lastX));
                            c.fill(x, Math.min(prev, y), x + 1, Math.max(prev, y) + 1, line.colour());
                            prev = y;
                        }
                    lastX = px;
                    lastY = py;
                }
            }
            int cx = cursor < 0 || points == 0 ? -1 : x(a, cursor, points);
            if (cx >= 0) c.vLine(cx, a.y0() - 1, a.y1() + 1, Palette.TEXT);
            // The texts after every fill: one run of fills, one of texts.
            for (var mark : markPlaces(a, marks, m)) c.text(marks.get(mark[0]), mark[1], a.y1() + 3, Palette.MUTED);
            for (var place : numberPlaces(a, numbers, m)) c.text(String.valueOf(place[0] + 1), place[1], place[2], lines.get(place[0]).colour());
            if (cx >= 0) {
                int w = m.width(cursorTime);
                c.text(cursorTime, cx + 3 + w <= a.x1() ? cx + 3 : cx - 2 - w, a.y0(), Palette.TEXT);
            }
        });
    }
}
