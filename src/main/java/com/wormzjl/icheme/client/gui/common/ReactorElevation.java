package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * A trickle-bed reactor's elevation as a standing strip (batch 2026-12-11-catalyst-trickle-bed, S2.3; CATALYST_SCREENS_PLAN.md
 * 2.3, the owner's option B): heads at both ends, a layer of inert packing above the first zone and under the last (drawn only:
 * it has no number and counts in no axis), a band a zone, a distributor's line under each zone but the last with a valve outside
 * the shell where it quenches, and the thermowells as ticks at the shell's left with their tags. The bed's height is to scale; its
 * width at twice that scale, held between {@link #NARROWEST} and {@link #WIDEST} px, so a tall thin bed still reads.
 *
 * <p>Minecraft-free and fed plain values ({@link Spec}), never a sheet's unit: the simulator's designer (S2) and the built
 * reactor's Overview (W4.6) draw one vessel with it. Its places and hit tests are pure, so a test can click it.
 */
public final class ReactorElevation {
    private ReactorElevation() {
    }

    /** The strip's width: the tags, the shell and the valve beside it. */
    public static final int STRIP = 70;
    /** The shell's least and most drawn width, px. */
    public static final int NARROWEST = 20, WIDEST = 28;
    /** The shell's centre, px from the strip's left: the tags' room at its left. */
    public static final int CENTRE = 40;
    /** A thermowell's hit, px above and under its tick. */
    public static final int WELL_HIT = 4;

    /**
     * The vessel as the player set it up.
     *
     * @param diameter the inside diameter, m
     * @param zones    each zone's height, m, top first
     * @param quench   by distributor (one under each zone but the last), whether it injects a quench
     * @param wells    each thermowell's depth from the top of the first zone, m
     */
    public record Spec(double diameter, double[] zones, boolean[] quench, double[] wells) {
        public Spec {
            zones = zones.clone();
            quench = quench.clone();
            wells = wells.clone();
        }

        /** The bed's height, m: its zones' together. */
        public double bed() {
            double bed = 0;
            for (double z : zones) bed += Math.max(0, z);
            return bed;
        }

        /** The depth of zone {@code zone}'s top from the bed's top, m; {@code zones().length} gives the bed's bottom. */
        public double top(int zone) {
            double depth = 0;
            for (int i = 0; i < zone && i < zones.length; i++) depth += Math.max(0, zones[i]);
            return depth;
        }
    }

    /**
     * A profile against depth, from the solve's results: each point's depth from the bed's top (m, not falling) and its value. Two
     * points at one depth make a step (a quench under a distributor); a NaN value breaks the line.
     */
    public record Profile(double[] depth, double[] value) {
        public Profile {
            if (depth.length != value.length) throw new IllegalArgumentException("one value a depth");
            depth = depth.clone();
            value = value.clone();
        }

        /** The least and the most value, NaN where it holds none. */
        public double[] range() {
            double low = Double.NaN, high = Double.NaN;
            for (double v : value) {
                if (!Double.isFinite(v)) continue;
                low = Double.isNaN(low) ? v : Math.min(low, v);
                high = Double.isNaN(high) ? v : Math.max(high, v);
            }
            return new double[]{low, high};
        }
    }

    /**
     * Where the strip stands in {@code strip}: the shell's left and right, the bed's top and bottom (px), px a metre of height, a
     * head's and an inert layer's depth (px), each zone's top and the bed's bottom ({@code bounds}, one more than the zones), each
     * distributor's y and each thermowell's.
     */
    public record Layout(Rect strip, int left, int right, int bedTop, int bedBottom, double scale, int head, int inert, int[] bounds, int[] wells) {
        /** The y of depth {@code depth} m from the bed's top. */
        public int y(double depth) {
            return bedTop + (int) Math.round(depth * scale);
        }

        public int cx() {
            return (left + right) / 2;
        }

        /** The vessel's top (the top head's crown) and its bottom. */
        public int top() {
            return bedTop - inert - head;
        }

        public int bottom() {
            return bedBottom + inert + head;
        }
    }

    /**
     * The layout of {@code spec} in {@code strip}: 3 px kept over the top nozzle and under the bottom one; the bed to scale between
     * the heads (each a hemisphere, half the diameter deep, no deeper than half the drawn width) and the inert layers (8 % of the
     * drawn vessel each, at least 3 px).
     */
    public static Layout of(Spec spec, Rect strip) {
        double bed = spec.bed() > 0 ? spec.bed() : 1;
        double head = spec.diameter() > 0 ? spec.diameter() / 2 : bed / 10, inert = .08 / .84 * (bed + 2 * head);
        int room = Math.max(10, strip.h() - 6);
        double s0 = room / (bed + 2 * head + 2 * inert);
        int width = (int) Math.max(NARROWEST, Math.min(WIDEST, Math.round(2 * Math.max(spec.diameter(), 0) * s0)));
        int headPx = (int) Math.max(2, Math.min(width / 2.0, Math.round(head * s0))), inertPx = (int) Math.max(3, Math.round(inert * s0));
        double s = Math.max(0, room - 2 * headPx - 2 * inertPx) / bed;
        int cx = strip.x() + CENTRE;
        int top = strip.y() + 3 + headPx + inertPx;
        int left = cx - width / 2;
        int[] bounds = new int[spec.zones().length + 1];
        for (int i = 0; i < bounds.length; i++) bounds[i] = top + (int) Math.round(spec.top(i) * s);
        int[] wells = new int[spec.wells().length];
        for (int j = 0; j < wells.length; j++) wells[j] = top + (int) Math.round(Math.max(0, Math.min(bed, spec.wells()[j])) * s);
        return new Layout(strip, left, left + width, top, top + (int) Math.round(bed * s), s, headPx, inertPx, bounds, wells);
    }

    /** The zone at ({@code x}, {@code y}): inside the shell (2 px round it) between the zone's top and bottom; -1 where none. */
    public static int zoneAt(Layout l, double x, double y) {
        if (x < l.left() - 2 || x >= l.right() + 2) return -1;
        for (int z = 0; z + 1 < l.bounds().length; z++) if (y >= l.bounds()[z] && y < l.bounds()[z + 1]) return z;
        return -1;
    }

    /** The thermowell whose tick or tag is nearest ({@code x}, {@code y}), within {@link #WELL_HIT} px of its tick and left of the shell; -1 where none. */
    public static int wellAt(Layout l, double x, double y) {
        if (x < l.strip().x() || x >= l.left()) return -1;
        int best = -1;
        double nearest = WELL_HIT + .5;
        for (int j = 0; j < l.wells().length; j++) {
            double d = Math.abs(y - (l.wells()[j] + .5));
            if (d < nearest) {
                nearest = d;
                best = j;
            }
        }
        return best;
    }

    /**
     * The tags' tops: each tag level with its tick, a tag that would touch the one under it moved up, so tags stand a line apart;
     * a stack that would rise over the strip's top moves down again under it. Where the strip is too short for a line each, every
     * second thermowell down the bed has its tag, or third, and so on, the selected one ({@code selected}, -1: none) among them,
     * and the others stand at {@link #UNTAGGED}: a hover on their tick names them.
     */
    public static int[] tagTops(Layout l, int selected) {
        int[] at = new int[l.wells().length];
        Integer[] order = new Integer[at.length];
        for (int j = 0; j < at.length; j++) order[j] = j;
        Arrays.sort(order, (a, b) -> Integer.compare(l.wells()[a], l.wells()[b]));
        int step = Math.ceilDiv(at.length, Math.max(1, l.strip().h() / TAG)), first = step < 2 ? 0 : Math.max(0, Arrays.asList(order).indexOf(selected)) % step;
        Arrays.fill(at, UNTAGGED);
        for (int k = first; k < order.length; k += step) at[order[k]] = l.wells()[order[k]] - 4;
        int last = at.length == 0 ? 0 : first + (at.length - 1 - first) / step * step;
        for (int k = last; k > first; k -= step) at[order[k - step]] = Math.min(at[order[k - step]], at[order[k]] - TAG);
        if (order.length > 0) at[order[first]] = Math.max(at[order[first]], l.strip().y());
        for (int k = first + step; k < order.length; k += step) at[order[k]] = Math.max(at[order[k]], at[order[k - step]] + TAG);
        return at;
    }

    /** The line a tag takes, px. */
    private static final int TAG = 9;
    /** The top of a thermowell's tag that has no room ({@link #tagTops}). */
    public static final int UNTAGGED = Integer.MIN_VALUE;

    /** A catalyst's colour on the strip and the chart: by its place in the library, one of six; a zone with no catalyst is {@link Palette#LINE}. */
    public static int stroke(int index) {
        if (index < 0) return Palette.LINE;
        return STROKES[index % STROKES.length];
    }

    /** A zone's dark fill for its catalyst: its stroke a quarter over the glass's background. */
    public static int fill(int index) {
        if (index < 0) return 0xFF2A3036;
        return blend(Palette.BG, stroke(index), .28);
    }

    private static final int[] STROKES = {Palette.TEAL, Palette.YELLOW, 0xFF6FA8DC, Palette.RED, 0xFFB48EDB, Palette.ACCENT};

    /** {@code a} toward {@code b} by {@code t}, opaque. */
    public static int blend(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t), g = (int) Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t),
                bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }

    /** {@code argb} at alpha {@code a}. */
    public static int alpha(int argb, int a) {
        return (argb & 0x00FFFFFF) | (a << 24);
    }

    /**
     * Draws the vessel of {@code spec} as {@code l} places it: each zone in {@code catalysts}' colour (an index into the library,
     * -1 for none), the selected zone outlined, the selected thermowell bright; {@code tags} the thermowells' tags (null: none).
     * Its fills go in one batch.
     */
    public static void draw(Canvas c, Layout l, Spec spec, int[] catalysts, int selectedZone, int selectedWell, @Nullable List<String> tags) {
        c.batch(() -> vessel(c, l, spec, catalysts, selectedZone, selectedWell));
        if (tags == null) return;
        var m = c.measure();
        int[] at = tagTops(l, selectedWell);
        for (int j = 0; j < l.wells().length && j < tags.size(); j++) {
            if (at[j] == UNTAGGED) continue;
            String tag = tags.get(j);
            boolean chosen = j == selectedWell;
            int x = Math.max(l.strip().x() + 1, l.left() - 7 - m.width(tag));
            c.text(tag, x, at[j], chosen ? 0xFFFFFFFF : Palette.MUTED);
        }
    }

    private static void vessel(Canvas c, Layout l, Spec spec, int[] catalysts, int selectedZone, int selectedWell) {
        int w = l.right() - l.left();
        double r = w / 2.0;
        int upper = l.bedTop() - l.inert(), lower = l.bedBottom() + l.inert();
        // The shell: a line-coloured silhouette, its inside one px in; the heads' rows by a circle's half-width.
        for (int y = upper - l.head(); y < lower + l.head(); y++) {
            double dy = y < upper ? (upper - y - .5) / l.head() : y >= lower ? (y - lower + .5) / l.head() : 0;
            if (dy > 1) continue;
            double half = r * Math.sqrt(1 - dy * dy);
            int x0 = (int) Math.round(l.cx() - half), x1 = (int) Math.round(l.cx() + half);
            if (w % 2 == 1) x1++;
            c.fill(x0, y, x1, y + 1, Palette.LINE);
            boolean edge = y == upper - l.head() || y == lower + l.head() - 1;
            if (!edge && x1 - x0 > 2) c.fill(x0 + 1, y, x1 - 1, y + 1, Palette.BG);
        }
        // The inert packing above the first zone and under the last: grey balls, larger than a catalyst's dots.
        for (int[] band : new int[][]{{upper, l.bedTop()}, {l.bedBottom(), lower}}) {
            c.fill(l.left() + 1, band[0], l.right() - 1, band[1], 0xFF2E3438);
            for (int y = band[0] + 1; y + 2 <= band[1]; y += 3)
                for (int x = l.left() + 2 + ((y / 3) % 2) * 2; x + 2 <= l.right() - 1; x += 4) c.fill(x, y, x + 2, y + 2, 0xFF8E979C);
        }
        // The zones: a band each, packed pellets as dots in the catalyst's colour.
        for (int z = 0; z + 1 < l.bounds().length; z++) {
            int y0 = l.bounds()[z], y1 = l.bounds()[z + 1], index = z < catalysts.length ? catalysts[z] : -1;
            c.fill(l.left() + 1, y0, l.right() - 1, y1, fill(index));
            if (index < 0) continue;
            for (int y = y0 + 1; y + 1 <= y1; y += 3)
                for (int x = l.left() + 2 + ((y / 3) % 2); x + 1 <= l.right() - 1; x += 3) c.fill(x, y, x + 1, y + 1, alpha(stroke(index), 0x90));
        }
        // The distributors: a tray line under each zone but the last; a quench's valve outside the shell with its line in.
        for (int d = 0; d + 2 < l.bounds().length; d++) {
            int y = l.bounds()[d + 1];
            c.fill(l.left() + 1, y - 1, l.right() - 1, y + 1, Palette.TEXT);
            if (d < spec.quench().length && spec.quench()[d]) {
                c.fill(l.right(), y - 1, l.right() + 4, y + 1, Palette.LINE);
                valve(c, l.right() + 4, y);
                c.fill(l.right() + 11, y - 1, l.right() + 14, y + 1, Palette.LINE);
            }
        }
        if (selectedZone >= 0 && selectedZone + 1 < l.bounds().length) {
            int y0 = l.bounds()[selectedZone], y1 = l.bounds()[selectedZone + 1];
            c.outline(l.left() - 2, y0 - 1, w + 4, y1 - y0 + 2, 0xFFFFFFFF);
        }
        // Nozzles: the feed on the top head, the effluent on the bottom.
        int topY = upper - l.head(), botY = lower + l.head();
        c.fill(l.cx() - 2, topY - 3, l.cx() + 2, topY + 1, Palette.LINE);
        c.fill(l.cx() - 2, botY - 1, l.cx() + 2, botY + 3, Palette.LINE);
        // The thermowells: ticks at the shell's left, the selected one bright.
        for (int j = 0; j < l.wells().length; j++) c.fill(l.left() - 5, l.wells()[j], l.left(), l.wells()[j] + 1, j == selectedWell ? 0xFFFFFFFF : Palette.MUTED);
    }

    /** A control valve's bow tie, 7 px wide, centred on {@code y}, from {@code x}. */
    static void valve(Canvas c, int x, int y) {
        for (int i = 0; i < 4; i++) {
            c.fill(x + i, y - 3 + i, x + i + 1, y + 4 - i, Palette.TEXT);
            c.fill(x + 6 - i, y - 3 + i, x + 7 - i, y + 4 - i, Palette.TEXT);
        }
        c.fill(x + 2, y - 6, x + 5, y - 5, Palette.TEXT);
        c.fill(x + 3, y - 5, x + 4, y, Palette.TEXT);
    }

    /**
     * {@code profile}'s points on a chart beside the strip: each at its depth's y, its value from {@code low} at {@code x0} to
     * {@code high} at {@code x1}; a NaN value is a break (null in the list).
     */
    public static List<int[]> points(Layout l, Profile profile, double low, double high, int x0, int x1) {
        var points = new ArrayList<int[]>();
        double span = high - low;
        for (int i = 0; i < profile.depth().length; i++) {
            double v = profile.value()[i];
            if (!Double.isFinite(v) || !(span > 0)) {
                points.add(null);
                continue;
            }
            points.add(new int[]{(int) Math.round(x0 + (v - low) / span * (x1 - x0)), l.y(profile.depth()[i])});
        }
        return points;
    }

    /** The gap between the strip's divider and the chart beside it, and the chart's least width, px. */
    private static final int GAP = 3, LEAST_CHART = 30;

    /** The strip's place in a glass's box: the designer's and the built reactor's stand alike. */
    public static Rect strip(Rect box) {
        return new Rect(box.x(), box.y(), Math.min(STRIP, box.w()), box.h());
    }

    /** The chart's place beside the strip; null where the glass is too narrow for one. */
    public static @Nullable Rect chart(Rect box) {
        int x = box.x() + STRIP + GAP, w = box.right() - 2 - x;
        return w < LEAST_CHART ? null : new Rect(x, box.y(), w, box.h());
    }

    /**
     * What lies under a chart's curve: the divider beside the strip, each zone's band faint in its colour ({@code colours}, -1
     * for none) and a dashed line at each distributor, so a kink lies beside the distributor that makes it.
     */
    public static void ground(Canvas c, Layout l, Rect box, Rect chart, int[] colours) {
        c.fill(box.x() + STRIP, box.y() + 2, box.x() + STRIP + 1, box.bottom() - 2, alpha(Palette.LINE, 0x80));
        for (int z = 0; z + 1 < l.bounds().length; z++)
            if (z < colours.length && colours[z] >= 0)
                c.fill(chart.x(), l.bounds()[z], chart.right(), l.bounds()[z + 1], alpha(stroke(colours[z]), z % 2 == 0 ? 0x1C : 0x12));
        for (int d = 1; d + 1 < l.bounds().length; d++) dashedH(c, chart.x(), chart.right(), l.bounds()[d], alpha(Palette.TEXT, 0x70));
    }

    /** A dashed line across. */
    public static void dashedH(Canvas c, int x0, int x1, int y, int colour) {
        for (int x = x0; x < x1; x += 4) c.fill(x, y, Math.min(x + 2, x1), y + 1, colour);
    }

    /**
     * A chart's value range from {@code range} (its least and most value): rounded out to a step of 1, 2 or 5 times a power of ten,
     * about three steps; {low, high, step}. A range of one value, to one part in 1e9, is widened by 2 % of it (at least 1) each way,
     * so a step is never lost in the value's last digits. The designer's
     * profile (S2) and the built reactor's live profile (W4.6) scale their axis with it.
     */
    public static double[] nice(double[] range) {
        double low = range[0], high = range[1];
        if (!(high - low > 1e-9 * Math.max(1, Math.max(Math.abs(low), Math.abs(high))))) {
            double pad = Math.max(1, Math.abs(low) * .02);
            low -= pad;
            high += pad;
        }
        double raw = (high - low) / 3, power = Math.pow(10, Math.floor(Math.log10(raw))), f = raw / power;
        double step = (f <= 1 ? 1 : f <= 2 ? 2 : f <= 5 ? 5 : 10) * power;
        return new double[]{Math.floor(low / step) * step, Math.ceil(high / step) * step, step};
    }

    /** The ticks of a {@link #nice} range, its ends included: counted, so the loop over them always ends. */
    public static double[] ticks(double[] range) {
        double[] ticks = new double[(int) Math.round((range[1] - range[0]) / range[2]) + 1];
        for (int i = 0; i < ticks.length; i++) ticks[i] = range[0] + i * range[2];
        return ticks;
    }

    /** A line from ({@code x0}, {@code y0}) to ({@code x1}, {@code y1}), one px wide, with no gap where it is steep. */
    public static void line(Canvas c, int x0, int y0, int x1, int y1, int colour) {
        int dx = Math.abs(x1 - x0), dy = -Math.abs(y1 - y0), sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1, err = dx + dy;
        while (true) {
            c.fill(x0, y0, x0 + 1, y0 + 1, colour);
            if (x0 == x1 && y0 == y1) return;
            int e2 = 2 * err;
            if (e2 >= dy) {
                err += dy;
                x0 += sx;
            }
            if (e2 <= dx) {
                err += dx;
                y0 += sy;
            }
        }
    }
}
