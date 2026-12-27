package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Format;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.adsorption.CycleChart;
import com.wormzjl.icheme.science.adsorption.CycleChart.Phase;
import com.wormzjl.icheme.science.adsorption.CycleChart.Step;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * An adsorber set's step chart, on its Controls page's glass (batch 2026-12-25-pressure-swing-adsorption, W3): one bed's cycle as a
 * strip over time, a colour a kind of step, under the bed's pressure; a line where the first bed stands now; under them each kind by
 * its name with its time. The other beds run the same cycle, each its share later.
 *
 * <p>The steps are {@link CycleChart}'s. The pressures between the high and the low one are not read from the set: the steps that let a
 * bed down share the way evenly, and an equalization fills a bed to where the one that gives ends.
 *
 * <p>No Minecraft classes: the screen, the gates and the render tool place the same layout, and its hit tests are pure.
 */
public final class AdsorberChart {
    private AdsorberChart() {
    }

    /** The strip's height, the gap above it and under it, a legend line's colour mark, the pressure plot's least height. */
    static final int STRIP = 7, GAP = 2, MARK = 6, LEAST_PLOT = 10;
    /** The part of its adsorption in which a bed with no final fill (one of two) is brought to the high pressure by the feed. */
    private static final double FEED_FILL = .2;

    /**
     * What the chart draws: the set's beds and equalizations; a bed's time on feed, s; the cycle's place, 0 to 1; its high and its low
     * pressure as written, with their unit.
     */
    public record Input(int beds, int equalizations, double adsorption, double phase, String high, String low) {
        /** The bed cycle in force of {@code page}; null before the first. */
        public static @Nullable Input of(FluidView.@Nullable Purifier page, BoilerColumn.Units u) {
            if (page == null || page.bed() == null || page.program() == null || page.beds() < 2) return null;
            var p = page.program();
            double adsorption = page.bed().seconds() / CycleChart.cycleSeconds(page.beds(), p.equalizations(), 1);
            return new Input(page.beds(), p.equalizations(), adsorption, page.bed().phase(), Format.entry(u.pressure(p.productSet())) + " " + u.pressureSymbol(), Format.entry(u.pressure(p.tailSet())) + " " + u.pressureSymbol());
        }
    }

    /** A step on the strip, from {@code x0} to {@code x1}, px. */
    public record Segment(Step step, int x0, int x1) {
    }

    /** A line of the legend: the kind of step, its name, its time in the cycle as written, that time by step ("2 × 25 s" where the cycle has two), and its place. */
    public record Entry(Phase phase, String name, String seconds, String each, Rect box) {
    }

    /** The chart placed in {@code area}: its title line (null where the glass has no room), the pressure plot, the strip, the line of the place in the cycle, and the legend. */
    public record Layout(Rect area, Input input, @Nullable Rect title, Rect plot, Rect strip, List<Segment> segments, int marker, List<int[]> pressure, List<Entry> legend) {
        /** The step the first bed stands in. */
        public Step now() {
            for (var s : segments) if (marker < s.x1()) return s.step();
            return segments.getLast().step();
        }

        /** The hover under ({@code x}, {@code y}): a step's name, its time and what it does; empty elsewhere. */
        public List<String> tip(double x, double y, HeatControlColumn.Texts t) {
            for (var e : legend) if (e.box().contains(x, y)) return List.of(e.name() + ", " + e.each(), t.get(key(e.phase()) + ".hint"));
            if (!strip.contains(x, y) && !plot.contains(x, y)) return List.of();
            for (var s : segments) if (x >= s.x0() && x < s.x1()) return List.of(t.get(key(s.step().phase())) + ", " + seconds(s.step().seconds()), t.get(key(s.step().phase()) + ".hint"));
            return List.of();
        }
    }

    /** The key of a step's name under {@code gui.icheme.fluid.}. */
    static String key(Phase phase) {
        return "purifier.step." + switch (phase) {
            case ADSORPTION -> "adsorption";
            case EQUALIZATION_GIVEN -> "equalization_down";
            case PROVIDE_PURGE -> "provide_purge";
            case BLOWDOWN -> "blowdown";
            case PURGE -> "purge";
            case EQUALIZATION_RECEIVED -> "equalization_up";
            case FINAL_FILL -> "final_fill";
        };
    }

    static int colour(Phase phase) {
        return switch (phase) {
            case ADSORPTION -> Palette.ACCENT;
            case EQUALIZATION_GIVEN -> 0xFF7FB2E5;
            case PROVIDE_PURGE -> Palette.YELLOW;
            case BLOWDOWN -> Palette.RED;
            case PURGE -> 0xFFB58BD9;
            case EQUALIZATION_RECEIVED -> 0xFF4A78B5;
            case FINAL_FILL -> Palette.TEAL;
        };
    }

    private static String seconds(double s) {
        return String.format(Locale.ROOT, s < 10 ? "%.1f s" : "%.0f s", s);
    }

    /** The bed's pressure at each corner of its line over the cycle: the place in it and the share of the way from the low pressure to the high, both 0 to 1. */
    static List<double[]> pressures(List<Step> steps) {
        double all = steps.getLast().start() + steps.getLast().seconds(), falls = steps.stream().filter(s -> falls(s.phase())).count(), level = 1;
        double[] gave = new double[(int) steps.stream().filter(s -> s.phase() == Phase.EQUALIZATION_GIVEN).count()];
        var out = new ArrayList<double[]>();
        for (var s : steps) {
            double end = level;
            if (falls(s.phase())) end = level - 1 / falls;
            if (s.phase() == Phase.EQUALIZATION_GIVEN) gave[s.index()] = end;
            if (s.phase() == Phase.EQUALIZATION_RECEIVED) end = gave[s.index()];
            if (s.phase() == Phase.FINAL_FILL) end = 1;
            if (out.isEmpty()) out.add(new double[]{0, 1});
            level = end;
            out.add(new double[]{(s.start() + s.seconds()) / all, Math.max(0, level)});
        }
        // The cycle starts where it ends: two beds are brought to the high pressure by the feed.
        if (level < 1) {
            out.set(0, new double[]{0, level});
            out.add(1, new double[]{FEED_FILL * steps.getFirst().seconds() / all, 1});
        }
        return out;
    }

    private static boolean falls(Phase phase) {
        return phase == Phase.EQUALIZATION_GIVEN || phase == Phase.PROVIDE_PURGE || phase == Phase.BLOWDOWN;
    }

    /** The chart of {@code in} in the glass box {@code area}. */
    public static Layout layout(Rect area, Input in, HeatControlColumn.Texts t, Measure m) {
        var steps = CycleChart.steps(in.beds(), in.equalizations(), in.adsorption());
        double all = steps.getLast().start() + steps.getLast().seconds();
        int x0 = area.x() + 2, x1 = area.right() - 2, w = x1 - x0;

        // The legend: a line a kind of step in the cycle's order, two columns where the names and the times fit.
        var kinds = new ArrayList<Phase>();
        for (var s : steps) if (!kinds.contains(s.phase())) kinds.add(s.phase());
        var names = new ArrayList<String>();
        var times = new ArrayList<String>();
        var each = new ArrayList<String>();
        int widest = 0;
        for (var kind : kinds) {
            var own = steps.stream().filter(s -> s.phase() == kind).toList();
            names.add(t.get(key(kind)));
            times.add(seconds(own.size() * own.getFirst().seconds()));
            each.add((own.size() > 1 ? own.size() + " × " : "") + seconds(own.getFirst().seconds()));
            widest = Math.max(widest, MARK + 3 + m.width(names.getLast()) + 6 + m.width(times.getLast()));
        }
        int columns = 2 * widest + 10 <= w ? 2 : 1, lines = (kinds.size() + columns - 1) / columns;
        // A low glass sets the lines closer, so the pressure keeps its plot.
        int pitch = area.h() - lines * Measure.LINE - GAP - STRIP - GAP >= LEAST_PLOT ? Measure.LINE : Measure.LINE - 1, legendTop = area.bottom() - lines * pitch;
        int column = columns == 1 ? w : (w - 10) / 2;
        var legend = new ArrayList<Entry>();
        for (int i = 0; i < kinds.size(); i++)
            legend.add(new Entry(kinds.get(i), names.get(i), times.get(i), each.get(i), new Rect(x0 + i / lines * (column + 10), legendTop + i % lines * pitch, column, pitch)));

        var strip = new Rect(x0, legendTop - GAP - STRIP, w, STRIP);
        boolean titled = strip.y() - GAP - (area.y() + Measure.LINE + GAP) >= LEAST_PLOT;
        var title = titled ? new Rect(x0, area.y(), w, Measure.LINE) : null;
        int plotTop = titled ? title.bottom() + GAP : area.y();
        var plot = new Rect(x0, plotTop, w, Math.max(1, strip.y() - GAP - plotTop));

        var segments = new ArrayList<Segment>();
        for (int i = 0; i < steps.size(); i++) {
            var s = steps.get(i);
            segments.add(new Segment(s, x(x0, w, s.start() / all), i == steps.size() - 1 ? x1 : x(x0, w, (s.start() + s.seconds()) / all)));
        }
        var line = new ArrayList<int[]>();
        for (var p : pressures(steps)) line.add(new int[]{Math.min(x1 - 1, x(x0, w, p[0])), plot.bottom() - 1 - (int) Math.round(p[1] * (plot.h() - 1))});
        int marker = Math.clamp(x(x0, w, Math.clamp(in.phase(), 0, 1)), x0, x1 - 1);
        return new Layout(area, in, title, plot, strip, List.copyOf(segments), marker, List.copyOf(line), List.copyOf(legend));
    }

    private static int x(int x0, int w, double share) {
        return x0 + (int) Math.round(share * w);
    }

    public static void draw(Canvas c, Layout l, HeatControlColumn.Texts t) {
        var m = c.measure();
        var in = l.input();
        var now = l.now().phase();
        if (l.title() != null) {
            String all = seconds(CycleChart.cycleSeconds(in.beds(), in.equalizations(), in.adsorption()));
            c.text(t.get("purifier.chart"), l.title().x(), l.title().y(), Palette.TEXT);
            c.text(all, l.title().right() - m.width(all), l.title().y(), Palette.MUTED);
        }
        c.batch(() -> {
            for (var s : l.segments()) {
                c.fill(s.x0(), l.strip().y(), s.x1(), l.strip().bottom(), colour(s.step().phase()));
                if (s.x0() > l.strip().x()) c.fill(s.x0(), l.strip().y(), s.x0() + 1, l.strip().bottom(), Palette.BG);
            }
            for (int i = 1; i < l.pressure().size(); i++) ReactorElevation.line(c, l.pressure().get(i - 1)[0], l.pressure().get(i - 1)[1], l.pressure().get(i)[0], l.pressure().get(i)[1], Palette.MUTED);
            c.fill(l.marker(), l.plot().y(), l.marker() + 1, l.strip().bottom() + 1, 0xFFFFFFFF);
        });
        // The high pressure under its line, the low one over its own, where the plot has room for both.
        if (l.plot().h() >= 2 * Measure.LINE + 4) {
            // Two beds are brought to the high pressure by the feed: the labels stand clear of that slope.
            int at = l.pressure().get(l.pressure().get(0)[1] > l.plot().y() ? 1 : 0)[0] + 2;
            c.text(in.high(), at, l.plot().y() + 3, Palette.MUTED);
            c.text(in.low(), at, l.plot().bottom() - Measure.LINE, Palette.MUTED);
        }
        for (var e : l.legend()) {
            var b = e.box();
            int ink = e.phase() == now ? Palette.TEXT : Palette.MUTED;
            c.fill(b.x(), b.y() + 1, b.x() + MARK, b.y() + 1 + MARK, colour(e.phase()));
            c.text(e.name(), b.x() + MARK + 3, b.y(), ink);
            c.text(e.seconds(), b.right() - m.width(e.seconds()), b.y(), ink);
        }
    }

    /** What the glass says before the first bed cycle. */
    public static void waiting(Canvas c, Rect area, HeatControlColumn.Texts t) {
        int y = area.y() + 2;
        for (var line : c.measure().wrap(t.get("purifier.chart.waiting"), Math.max(1, area.w() - 4))) {
            if (y + 9 > area.bottom()) return;
            c.text(line, area.x() + 2, y, Palette.MUTED);
            y += Measure.LINE;
        }
    }
}
