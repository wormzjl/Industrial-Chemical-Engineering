package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A built trickle-bed reactor's Overview figure (batch 2026-12-11-catalyst-trickle-bed, W4.6; CATALYST_SCREENS_PLAN.md 4.3, the
 * owner's option B): the vessel's strip ({@link ReactorElevation}, S2's) at the glass's left, and beside it on the same height
 * axis the live temperature profile, each thermowell's last reading a dot at its tick's height, the dots joined by a line that
 * breaks at each quench distributor (the quench steps the temperature there; no reading says by how much), each dot's value
 * written beside it. The zones' bands run faintly across the chart, so a kink lies beside the distributor that makes it.
 *
 * <p>Also the right glass's Bed page ({@link Bed}): a zone a band, its catalyst, its rise and its activity as a bar.
 *
 * <p>No Minecraft classes: the screen, the gates and the render tool place the same layout, and its hit tests are pure.
 */
public final class ReactorFigure {
    private ReactorFigure() {}

    /** The gap between the strip and the chart, and the chart's least width, px. */
    public static final int GAP = 3, LEAST_CHART = 30;
    /** A dot's hit half-size, px. */
    private static final int HIT = 3;

    /**
     * What the figure draws: the vessel; each zone's colour (an index into {@link ReactorElevation#stroke}, -1 for none); the
     * thermowells' tags; each thermowell's last reading in the player's unit (NaN: none yet) and that unit's symbol; a hover for
     * each thermowell and each zone; the line the chart shows before any reading.
     */
    public record Input(ReactorElevation.Spec spec, int[] colours, List<String> tags, double[] wells, String unit,
                        List<List<String>> wellTips, List<List<String>> zoneTips, String waiting) {
        public Input {
            colours = colours.clone();
            wells = wells.clone();
            tags = List.copyOf(tags);
            wellTips = wellTips.stream().map(List::copyOf).toList();
            zoneTips = zoneTips.stream().map(List::copyOf).toList();
            if (wells.length != spec.wells().length || tags.size() != wells.length) throw new IllegalArgumentException("one reading and one tag a thermowell");
        }

        @Override public int[] colours() { return colours.clone(); }

        @Override public double[] wells() { return wells.clone(); }

        /** Whether any thermowell has a reading. */
        public boolean read() {
            for (double w : wells) if (Double.isFinite(w)) return true;
            return false;
        }
    }

    /** A value's text on the chart, its box, and the thermowell it belongs to. */
    public record Label(Rect box, String text, int well) {}

    /**
     * The figure placed in {@code area}: the strip's layout, the chart beside it (null where the glass is too narrow), the
     * chart's range ({low, high, step}), each thermowell's dot (null where it has no reading) and the values' labels.
     */
    public record Layout(Rect area, Input input, ReactorElevation.Layout strip, @Nullable Rect chart, double[] range, List<int[]> dots,
                         List<Label> labels) {
        /** The hover under ({@code x}, {@code y}): a thermowell's (its tick, its tag, its dot or its value), else a zone's; empty elsewhere. */
        public List<String> tip(double x, double y) {
            if (!area.contains(x, y)) return List.of();
            int well = ReactorElevation.wellAt(strip, x, y);
            if (well < 0) for (int j = 0; j < dots.size(); j++) {
                var dot = dots.get(j);
                if (dot != null && Math.abs(x - dot[0]) <= HIT && Math.abs(y - dot[1]) <= HIT) well = j;
            }
            if (well < 0) for (var label : labels) if (label.box().contains(x, y)) well = label.well();
            if (well >= 0 && well < input.wellTips().size()) return input.wellTips().get(well);
            int zone = ReactorElevation.zoneAt(strip, x, y);
            return zone >= 0 && zone < input.zoneTips().size() ? input.zoneTips().get(zone) : List.of();
        }
    }

    /** The figure of {@code in} in the glass box {@code area}. */
    public static Layout layout(Rect area, Input in, Measure m) {
        var strip = ReactorElevation.of(in.spec(), new Rect(area.x(), area.y(), Math.min(ReactorElevation.STRIP, area.w()), area.h()));
        int x = area.x() + ReactorElevation.STRIP + GAP, w = area.right() - 2 - x;
        Rect chart = w < LEAST_CHART ? null : new Rect(x, area.y(), w, area.h());
        double[] range = {0, 1, 1};
        var dots = new ArrayList<int[]>();
        var labels = new ArrayList<Label>();
        double[] wells = in.wells();
        if (chart != null && in.read()) {
            double low = Double.NaN, high = Double.NaN;
            for (double v : wells)
                if (Double.isFinite(v)) {
                    low = Double.isNaN(low) ? v : Math.min(low, v);
                    high = Double.isNaN(high) ? v : Math.max(high, v);
                }
            range = ReactorElevation.nice(new double[]{low, high});
            // Each value's room at the chart's right: the widest value beside its dot.
            int widest = 0;
            for (double v : wells) if (Double.isFinite(v)) widest = Math.max(widest, m.width(number(v)));
            int x0 = chart.x() + 3, x1 = Math.max(x0 + 10, chart.right() - widest - 4);
            for (int j = 0; j < wells.length; j++) {
                double v = wells[j];
                dots.add(Double.isFinite(v) ? new int[]{(int) Math.round(x0 + (v - range[0]) / (range[1] - range[0]) * (x1 - x0)), strip.wells()[j]} : null);
            }
            // Each value at its dot's right, else at its left, clear of the value placed before it.
            for (int j : byDepth(strip)) {
                var dot = dots.get(j);
                if (dot == null) continue;
                String text = number(wells[j]);
                int tw = m.width(text);
                var right = new Rect(dot[0] + 3, dot[1] - 4, tw, 9);
                var left = new Rect(dot[0] - 3 - tw, dot[1] - 4, tw, 9);
                Rect at = right.right() <= chart.right() && clear(labels, right) ? right
                        : left.x() >= chart.x() && clear(labels, left) ? left : null;
                if (at != null) labels.add(new Label(at, text, j));
            }
        }
        return new Layout(area, in, strip, chart, range, List.copyOf(dots), List.copyOf(labels));
    }

    /** The figure as {@code l} places it: the strip, the bands across the chart, the profile, its values, its unit. */
    public static void draw(Canvas c, Layout l) {
        var in = l.input();
        ReactorElevation.draw(c, l.strip(), in.spec(), in.colours(), -1, -1, in.tags());
        var chart = l.chart();
        if (chart == null) return;
        var s = l.strip();
        int[] colours = in.colours();
        c.batch(() -> {
            c.fill(l.area().x() + ReactorElevation.STRIP, l.area().y() + 2, l.area().x() + ReactorElevation.STRIP + 1, l.area().bottom() - 2,
                    ReactorElevation.alpha(Palette.LINE, 0x80));
            for (int z = 0; z + 1 < s.bounds().length; z++)
                if (z < colours.length && colours[z] >= 0)
                    c.fill(chart.x(), s.bounds()[z], chart.right(), s.bounds()[z + 1], ReactorElevation.alpha(ReactorElevation.stroke(colours[z]), z % 2 == 0 ? 0x1C : 0x12));
            for (int d = 1; d + 1 < s.bounds().length; d++)
                for (int x = chart.x(); x < chart.right(); x += 4) c.fill(x, s.bounds()[d], Math.min(x + 2, chart.right()), s.bounds()[d] + 1, ReactorElevation.alpha(Palette.TEXT, 0x70));
            // The profile: dot to dot down the bed, broken where a quench distributor lies between two dots.
            int[] last = null;
            double lastDepth = 0;
            double[] depth = in.spec().wells();
            for (int j : byDepth(s)) {
                var dot = l.dots().size() > j ? l.dots().get(j) : null;
                if (dot == null) continue;
                if (last != null && !quenchBetween(in.spec(), lastDepth, depth[j])) ReactorElevation.line(c, last[0], last[1], dot[0], dot[1], Palette.ACCENT);
                last = dot;
                lastDepth = depth[j];
            }
            for (var dot : l.dots()) if (dot != null) c.fill(dot[0] - 1, dot[1] - 1, dot[0] + 2, dot[1] + 2, 0xFFFFFFFF);
        });
        var m = c.measure();
        if (!in.read()) {
            int y = chart.y() + 4;
            for (var line : m.wrap(in.waiting(), Math.max(1, chart.w() - 2))) {
                if (y + 9 > chart.bottom()) return;
                c.text(line, chart.x() + 1, y, Palette.MUTED);
                y += Measure.LINE;
            }
            return;
        }
        for (var label : l.labels()) c.text(label.text(), label.box().x(), label.box().y(), Palette.TEXT);
        // The unit under the bed's bottom at the chart's right.
        int y = Math.min(s.bedBottom() + 2, chart.bottom() - 9);
        c.text(in.unit(), chart.right() - m.width(in.unit()) - 1, y, Palette.MUTED);
    }

    /** Whether a quench distributor lies between depths {@code a} and {@code b} m from the bed's top. */
    static boolean quenchBetween(ReactorElevation.Spec spec, double a, double b) {
        double lo = Math.min(a, b), hi = Math.max(a, b);
        boolean[] quench = spec.quench();
        for (int k = 0; k < quench.length; k++) {
            double at = spec.top(k + 1);
            if (quench[k] && at > lo && at <= hi) return true;
        }
        return false;
    }

    /** The thermowells' indices from the top of the bed down (ties in their order). */
    static int[] byDepth(ReactorElevation.Layout s) {
        Integer[] order = new Integer[s.wells().length];
        for (int j = 0; j < order.length; j++) order[j] = j;
        java.util.Arrays.sort(order, (a, b) -> Integer.compare(s.wells()[a], s.wells()[b]));
        int[] out = new int[order.length];
        for (int j = 0; j < out.length; j++) out[j] = order[j];
        return out;
    }

    private static boolean clear(List<Label> placed, Rect r) {
        for (var label : placed) {
            var b = label.box();
            if (r.x() < b.right() + 2 && b.x() < r.right() + 2 && r.y() < b.bottom() && b.y() < r.bottom()) return false;
        }
        return true;
    }

    /** A reading as the chart writes it: one decimal. */
    static String number(double value) {
        return String.format(java.util.Locale.ROOT, "%.1f", value);
    }

    // ---- The right glass's Bed page ----

    /**
     * A zone's line on the Bed page: its name ("Zone 2"), its catalyst's name (or a dash) and colour, its rise as written ("13.2 K",
     * or a dash), its activity (0 to 1; null where it is not known) and that share as written.
     */
    public record BedZone(String zone, String catalyst, int colour, String rise, @Nullable Double activity, String activityText) {}

    /** The Bed page: its column heads (Rise, Activity) and its zones, top first. */
    public record Bed(String rise, String activity, List<BedZone> zones) {
        public Bed {
            zones = List.copyOf(zones);
        }
    }

    /** One zone's height on the Bed page: its name line, its catalyst's lines, its rise and bar line. */
    static int zoneHeight(BedZone z, int width, Measure m) {
        return Measure.LINE * (1 + Math.max(1, m.wrap(z.catalyst(), Math.max(1, width - 4)).size()) + 1) + 2;
    }

    /** The Bed page's height in a box {@code width} wide: its heads' line and its zones. */
    public static int bedHeight(Bed bed, int width, Measure m) {
        int h = Measure.LINE + 2;
        for (var z : bed.zones()) h += zoneHeight(z, width, m);
        return h;
    }

    /**
     * The Bed page in {@code box}, scrolled up by {@code offset} px: the heads' line, then a zone a band (every second on the
     * glass's faint band): its name, its catalyst in its colour (wrapped, never cut), its rise and its activity as a bar with its
     * value. The caller clips to the box.
     */
    public static void drawBed(Canvas c, Rect box, Bed bed, int offset) {
        var m = c.measure();
        int y = box.y() + 1 - offset;
        c.text(bed.rise(), box.x() + 2, y, Palette.MUTED);
        c.text(bed.activity(), box.right() - 2 - m.width(bed.activity()), y, Palette.MUTED);
        y += Measure.LINE + 2;
        for (int i = 0; i < bed.zones().size(); i++) {
            var z = bed.zones().get(i);
            int h = zoneHeight(z, box.w(), m);
            if (i % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + h - 2, DialogColumns.BAND);
            c.text(z.zone(), box.x() + 2, y, Palette.TEXT);
            int line = y + Measure.LINE;
            for (var part : m.wrap(z.catalyst(), Math.max(1, box.w() - 4))) {
                c.text(part, box.x() + 2, line, z.colour() < 0 ? Palette.MUTED : ReactorElevation.stroke(z.colour()));
                line += Measure.LINE;
            }
            c.text(z.rise(), box.x() + 2, line, Palette.TEXT);
            int valueWidth = m.width(z.activityText());
            int x0 = box.x() + 2 + m.width(z.rise()) + 6, x1 = box.right() - 2 - valueWidth - 3;
            if (x1 - x0 >= 12) bar(c, x0, line + 1, x1, z.activity());
            c.text(z.activityText(), box.right() - 2 - valueWidth, line, z.activity() == null ? Palette.MUTED : Palette.ACCENT);
            y += h;
        }
    }

    /** A bar from {@code x0} to {@code x1}, 7 px high, filled to {@code share} (empty where it is not known). */
    static void bar(Canvas c, int x0, int y, int x1, @Nullable Double share) {
        c.fill(x0, y, x1, y + 7, Palette.LINE);
        c.fill(x0 + 1, y + 1, x1 - 1, y + 6, 0xFF14202A);
        if (share != null) c.fill(x0 + 1, y + 1, x0 + 1 + (int) Math.round((x1 - x0 - 2) * Math.max(0, Math.min(1, share))), y + 6, Palette.ACCENT);
    }
}
