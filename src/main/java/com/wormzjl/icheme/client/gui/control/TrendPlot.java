package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.DoubleUnaryOperator;
import org.jetbrains.annotations.Nullable;

/**
 * A console's trend plot on the glass (batch 2026-12-01-control-system, brief 11): the grid (four levels; a time line every
 * third of the span, its time under it; the right edge is now), each reading's line on its own scale from its least to its most
 * over the span (a flat line at mid height), gaps where there is no signal, and a ruler for the active reading. The cursor
 * shows the sampled reading, its value in display units, and its time. Fills and text are batched. No Minecraft class.
 */
public final class TrendPlot {
    private TrendPlot() {}

    /** Draws a sample segment in plot coordinates. Coincident endpoints draw a single point. */
    @FunctionalInterface
    public interface Trace {
        void draw(float x0, float y0, float x1, float y1, float width, int colour);
    }

    /** A reading's samples in SI, oldest first, with its own display conversion or two alarm state labels. */
    public record Line(float[] points, int colour, String id, String unit, DoubleUnaryOperator display, List<String> states) {
        public Line(float[] points, int colour) {
            this(points, colour, "", "", DoubleUnaryOperator.identity(), List.of());
        }

        private String state(double value) {
            return states.get(value == 0 ? 0 : 1);
        }

        private float plotValue(float sample) {
            return states.isEmpty() || !Float.isFinite(sample) || sample == 0 ? sample : 1;
        }

        String value(float sample) {
            if (!Float.isFinite(sample)) return "—";
            if (!states.isEmpty()) return state(sample);
            String value = ProgramUnits.number(display.applyAsDouble(sample));
            return unit.isEmpty() ? value : value + " " + unit;
        }
    }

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

    private static int sampleAt(Area a, int points, int mx) {
        if (points < 1 || a.x1() <= a.x0()) return -1;
        if (points == 1) return 0;
        int at = (int) Math.round((Math.clamp(mx, a.x0(), a.x1()) - a.x0()) * (points - 1) / (double) (a.x1() - a.x0()));
        return Math.clamp(at, 0, points - 1);
    }

    /** The y of {@code v} on a line's scale from {@code least} to {@code most}; mid height where the two are one. */
    public static int y(Area a, float v, float least, float most) {
        if (!(most > least)) return (a.y0() + a.y1()) / 2;
        return (int) Math.round(a.y1() - (v - (double) least) / (most - (double) least) * (a.y1() - a.y0()));
    }

    /** The least and most of {@code points} with a signal; null where none has one. */
    public static float @Nullable [] range(float[] points) {
        return range(points, null);
    }

    private static float @Nullable [] range(float[] points, @Nullable Line line) {
        float least = Float.POSITIVE_INFINITY, most = Float.NEGATIVE_INFINITY;
        for (float v : points) {
            if (!Float.isFinite(v)) continue;
            if (line != null) v = line.plotValue(v);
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

    /** Sample time for the instrument panel, using the time axis's compact unit symbols. */
    public static String compactAgo(int seconds, HeatControlColumn.Texts t) {
        return seconds <= 0 ? t.get("control.dcs.trends.now") : t.get("control.dcs.trends.ago", timeMark(seconds, t));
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
        for (int k = 2; k >= 1; k--) marks.add(timeMark(seconds * k / 3, t));
        marks.add(t.get("control.dcs.trends.now"));
        return marks;
    }

    private static String timeMark(int seconds, HeatControlColumn.Texts t) {
        int min = seconds / 60, s = seconds % 60;
        String mark = min > 0 ? t.get("control.dcs.trends.mark.min", min) : "";
        return s > 0 ? (mark + " " + t.get("control.dcs.trends.mark.s", s)).strip() : mark;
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
        if (n > 1 && xs[n - 1] >= a.x0()) {
            if (xs[n - 1] < end + 4) out.clear();
            out.add(new int[] {n - 1, xs[n - 1]});
        }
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

    /** The series closest to the pointer at one plotted sample. A missing sample stays a gap. */
    public record Hover(int sample, int pen, int mouseY) {}

    record Tick(float value, String text) {}

    private record Scale(float least, float most, List<Tick> ticks) {}

    /** The chart geometry shared by drawing and pointer lookup. All pens share one time axis. */
    public static final class Layout {
        private final Rect box;
        private final List<Line> lines;
        private final List<Scale> scales = new ArrayList<>();
        private final Measure m;
        private final Area area;
        private final int points;
        private final boolean ruler;

        private Layout(Rect box, List<Line> lines, Measure m) {
            this.box = box;
            this.lines = lines;
            this.m = m;
            points = lines.isEmpty() ? 0 : lines.getFirst().points().length;
            int width = 0;
            for (var line : lines) {
                var scale = scale(line);
                scales.add(scale);
                if (scale != null) for (var tick : scale.ticks()) width = Math.max(width, m.width(tick.text()));
            }
            int bottom = Math.max(BOTTOM, m.height() + 4);
            ruler = width > 0 && width + 8 <= box.w() - 52 && box.h() >= 2 * m.height() + bottom + 8;
            area = new Area(box.x() + (ruler ? width + 8 : LEFT), box.y() + (ruler ? m.height() + 7 : TOP),
                    box.right() - RIGHT, box.bottom() - bottom);
        }

        public Area area() {
            return area;
        }

        List<Tick> ticks(int pen) {
            return scales.get(pen) == null ? List.of() : scales.get(pen).ticks();
        }

        private int active(int preferred) {
            if (preferred >= 0 && preferred < scales.size() && scales.get(preferred) != null) return preferred;
            for (int i = 0; i < scales.size(); i++) if (scales.get(i) != null) return i;
            return -1;
        }

        public @Nullable Hover hover(int mx, int my, int preferred) {
            if (mx < area.x0() || mx > area.x1() || my < area.y0() || my > area.y1()) return null;
            int sample = sampleAt(area, points, mx);
            if (sample < 0) return null;
            int chosen = active(preferred), distance = Integer.MAX_VALUE;
            for (int i = 0; i < lines.size(); i++) {
                var line = lines.get(i);
                var scale = scales.get(i);
                if (scale == null || sample >= line.points().length || !Float.isFinite(line.points()[sample])) continue;
                int d = Math.abs(py(scale, line.plotValue(line.points()[sample])) - my);
                if (d < distance || d == distance && i == preferred) {
                    chosen = i;
                    distance = d;
                }
            }
            if (chosen < 0) chosen = preferred >= 0 && preferred < lines.size() ? preferred : 0;
            return new Hover(sample, chosen, my);
        }

        private int py(Scale scale, float value) {
            return y(area, value, scale.least(), scale.most());
        }

        private String tag(int pen) {
            var line = lines.get(pen);
            if (line.id().isEmpty()) return lines.size() == 1 ? "" : String.valueOf(pen + 1);
            return lines.size() == 1 ? line.id() : (pen + 1) + "  " + line.id();
        }

        public void draw(Canvas c, List<String> marks, int preferred, @Nullable Hover hover, String cursorTime, Rect visible) {
            draw(c, marks, preferred, hover, cursorTime, visible, null);
        }

        /** Lets a non-interactive display draw the samples on its own layer. */
        public void draw(Canvas c, List<String> marks, int preferred, @Nullable Hover hover, String cursorTime, Rect visible,
                         @Nullable Trace trace) {
            if (area.x1() <= area.x0() || area.y1() - area.y0() < m.height()) return;
            int active = active(hover == null ? preferred : hover.pen());
            int cursor = hover == null ? -1 : hover.sample();
            int x = cursor < 0 ? -1 : TrendPlot.x(area, cursor, points);
            var hint = hover == null ? null : hint(hover, x, cursorTime, visible);
            c.batch(() -> {
                var numbers = drawLines(c, area, lines, scales, marks, hover == null ? trace : null);
                if (ruler && active >= 0) c.vLine(area.x0() - 2, area.y0() - 1, area.y1() + 1, lines.get(active).colour());
                if (x >= 0) {
                    c.vLine(x, area.y0() - 1, area.y1() + 1, Palette.TEXT);
                    var line = lines.get(hover.pen());
                    if (cursor < line.points().length && Float.isFinite(line.points()[cursor])) {
                        int y = py(scales.get(hover.pen()), line.plotValue(line.points()[cursor]));
                        c.fill(x - 1, y - 1, x + 2, y + 2, line.colour());
                    }
                }
                if (hint != null) {
                    var r = hint.rect();
                    c.fill(r.x(), r.y(), r.right(), r.bottom(), Palette.PANEL);
                    c.outline(r.x(), r.y(), r.w(), r.h(), Palette.LINE);
                }
                drawMarks(c, area, lines, marks, numbers, hint == null ? null : hint.rect(), m);
                if (ruler && active >= 0) drawScale(c, active);
                if (hint != null) {
                    var r = hint.rect();
                    c.text(hint.value(), r.x() + 4, r.y() + 2, lines.get(hover.pen()).colour());
                    if (!hint.time().isEmpty()) c.text(hint.time(), r.x() + 4, r.y() + m.height() + 3, Palette.TEXT);
                }
            });
        }

        private void drawScale(Canvas c, int active) {
            var line = lines.get(active);
            String heading = tag(active);
            if (!line.unit().isEmpty()) heading = heading.isEmpty() ? line.unit() : heading + " (" + line.unit() + ")";
            c.text(m.cut(heading, box.w() - 6), box.x() + 3, box.y() + 2, line.colour());
            int lastY = Integer.MIN_VALUE / 2;
            var scale = scales.get(active);
            var ticks = scale.ticks();
            for (int i = 0; i < ticks.size(); i++) {
                var tick = ticks.get(i);
                int y = py(scale, tick.value()) - m.height() / 2;
                int bottomLabel = py(scale, ticks.getLast().value()) - m.height() / 2;
                if (y < lastY + m.height() + 1 || i < ticks.size() - 1 && bottomLabel - y < m.height() + 1) continue;
                c.text(tick.text(), area.x0() - 6 - m.width(tick.text()), y, line.colour());
                lastY = y;
            }
        }

        private record Hint(Rect rect, String value, String time) {}

        private @Nullable Hint hint(Hover hover, int x, String time, Rect visible) {
            int left = Math.max(area.x0(), visible.x()) + 1, right = Math.min(area.x1() + 1, visible.right());
            int top = Math.max(area.y0(), visible.y()), bottom = Math.min(area.y1() + 1, visible.bottom());
            int lineHeight = m.height();
            if (right - left < 24 || bottom - top < lineHeight + 4) return null;
            var series = lines.get(hover.pen());
            String value = series.value(hover.sample() < series.points().length ? series.points()[hover.sample()] : Float.NaN);
            String name = tag(hover.pen());
            int available = right - left - 8;
            int nameRoom = available - m.width(value) - m.width("  ");
            if (nameRoom > 0 && !name.isEmpty()) value = m.cut(name, nameRoom) + "  " + value;
            value = m.cut(value, available);
            if (bottom - top < 2 * lineHeight + 5 || m.width(time) > available) time = "";
            int width = Math.max(m.width(value), m.width(time)) + 8;
            int height = lineHeight + 4 + (time.isEmpty() ? 0 : lineHeight + 1);
            int px = Math.clamp(x + 6 + width <= right ? x + 6 : x - 6 - width, left, right - width);
            int py = Math.clamp(hover.mouseY() + height + 5 <= bottom ? hover.mouseY() + 5 : hover.mouseY() - height - 5, top, bottom - height);
            return new Hint(new Rect(px, py, width, height), value, time);
        }
    }

    public static Layout layout(Rect box, List<Line> lines, Measure m) {
        return new Layout(box, lines, m);
    }

    private static @Nullable Scale scale(Line line) {
        var minMax = range(line.points(), line);
        if (minMax == null) return null;
        float least = minMax[0], most = minMax[1];
        int divisions = least == most ? 0 : line.states().isEmpty() ? LEVELS : 1;
        double low = line.display().applyAsDouble(least), high = line.display().applyAsDouble(most);
        double step = Math.abs(high - low) / Math.max(divisions, 1);
        var ticks = new ArrayList<Tick>();
        for (int i = 0; i <= divisions; i++) {
            float raw = divisions == 0 ? most : (float) (most - (most - (double) least) * i / divisions);
            String text = line.states().isEmpty() ? axisNumber(line.display().applyAsDouble(raw), step) : line.state(raw);
            if (ticks.isEmpty() || !ticks.getLast().text().equals(text)) ticks.add(new Tick(raw, text));
        }
        return new Scale(least, most, List.copyOf(ticks));
    }

    private static String axisNumber(double value, double step) {
        if (!Double.isFinite(value) || value == 0 || step == 0) return ProgramUnits.number(value);
        double magnitude = Math.abs(value);
        if (magnitude >= 1e7 || magnitude < .001 && step < .001) {
            int decimals = Math.clamp((int) Math.ceil(Math.log10(magnitude / step)) + 1, 2, 8);
            return String.format(Locale.ROOT, "%." + decimals + "e", value);
        }
        int decimals = Math.clamp((int) Math.ceil(-Math.log10(step)) + 1, 0, 12);
        return BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static int[][] drawLines(Canvas c, Area a, List<Line> lines, List<Scale> scales, List<String> marks, @Nullable Trace trace) {
        for (int i = 0; i <= LEVELS; i++)
            c.hLine(a.x0(), a.x1(), a.y0() + (a.y1() - a.y0()) * i / LEVELS, i == LEVELS ? Palette.LINE : GRID);
        int n = marks.size();
        for (int i = 0; i < n; i++) c.vLine(a.x0() + (a.x1() - a.x0()) * i / Math.max(1, n - 1), a.y0() - 1, a.y1() + 1, GRID);
        var numbers = new int[lines.size()][];
        for (int l = 0; l < lines.size(); l++) {
            var line = lines.get(l);
            var scale = scales.get(l);
            if (scale == null) continue;
            if (trace != null) {
                numbers[l] = drawTrace(trace, a, line, scale);
                continue;
            }
            int lastX = Integer.MIN_VALUE, lastY = 0;
            var p = line.points();
            for (int i = 0; i < p.length; i++) {
                if (!Float.isFinite(p[i])) {
                    lastX = Integer.MIN_VALUE;
                    continue;
                }
                int px = x(a, i, p.length), py = y(a, line.plotValue(p[i]), scale.least(), scale.most());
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
        return numbers;
    }

    private static int @Nullable [] drawTrace(Trace trace, Area a, Line line, Scale scale) {
        int[] first = null;
        int startX = 0, startY = 0, lastX = 0, lastY = 0;
        boolean open = false;
        var samples = line.points();
        for (int i = 0; i < samples.length; i++) {
            if (!Float.isFinite(samples[i])) {
                if (open) stroke(trace, startX, startY, lastX, lastY, line.colour());
                open = false;
                continue;
            }
            int px = x(a, i, samples.length), py = y(a, line.plotValue(samples[i]), scale.least(), scale.most());
            if (first == null) first = new int[] {px, py};
            if (!open) {
                startX = px;
                startY = py;
                open = true;
            } else if (startY != lastY || py != lastY) {
                // Flush the preceding segment when the line changes height. Flat runs stay one segment.
                if (startX != lastX || startY != lastY) stroke(trace, startX, startY, lastX, lastY, line.colour());
                startX = lastX;
                startY = lastY;
            }
            lastX = px;
            lastY = py;
        }
        if (open) stroke(trace, startX, startY, lastX, lastY, line.colour());
        return first;
    }

    private static void stroke(Trace trace, int x0, int y0, int x1, int y1, int colour) {
        trace.draw(x0 + 0.5f, y0 + 0.5f, x1 + 0.5f, y1 + 0.5f, 1.0f, colour);
    }

    private static void drawMarks(Canvas c, Area a, List<Line> lines, List<String> marks, int[][] numbers, @Nullable Rect hint, Measure m) {
        if (marks.size() > 1) for (var mark : markPlaces(a, marks, m)) {
            String text = marks.get(mark[0]);
            if (!text.isEmpty() && mark[1] + m.width(text) <= a.x1()) c.text(text, mark[1], a.y1() + 3, Palette.MUTED);
        }
        if (lines.size() <= 1) return;
        for (var place : numberPlaces(a, numbers, m)) {
            String number = String.valueOf(place[0] + 1);
            var label = new Rect(place[1], place[2], m.width(number), m.height());
            if (hint == null || label.right() <= hint.x() || label.x() >= hint.right() || label.bottom() <= hint.y() || label.y() >= hint.bottom())
                c.text(number, label.x(), label.y(), lines.get(place[0]).colour());
        }
    }
}
