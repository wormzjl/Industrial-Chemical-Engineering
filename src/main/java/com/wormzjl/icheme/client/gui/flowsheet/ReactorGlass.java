package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.ReactorElevation;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.science.flowsheet.unit.TrickleBedUnit;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * The trickle bed door's glass (batch 2026-12-11-catalyst-trickle-bed, S2.3; CATALYST_SCREENS_PLAN.md 2.3, the owner's option B):
 * the vessel as a strip at the left ({@link ReactorElevation}) and, beside it on the bed's height, the callouts of the setup over a
 * faint temperature curve (Reactor and Catalyst) or the chosen curve at full strength (Profiles); the catalyst's life against
 * process hours across the whole glass (Catalyst life); the sizing's limits as a table (Equipment). Every number is the run's or
 * the player's: the glass draws what the setup does and nothing it found.
 */
final class ReactorGlass {
    private ReactorGlass() {
    }

    /** The chart's room left of the strip's divider and the least chart worth drawing, px. */
    static final int GAP = 3, LEAST_CHART = 30;
    /** A backing band under a callout's text, so a curve behind it stays clear of it. */
    static final int BACKING = 0xF00E161C;

    // ---- The strip and its chart ----

    /** The strip's place in the glass's box. */
    static Rect strip(Rect box) {
        return new Rect(box.x(), box.y(), Math.min(ReactorElevation.STRIP, box.w()), box.h());
    }

    /** The chart's place beside the strip; null where the glass is too narrow for one. */
    static @Nullable Rect chart(Rect box) {
        int x = box.x() + ReactorElevation.STRIP + GAP, w = box.right() - 2 - x;
        return w < LEAST_CHART ? null : new Rect(x, box.y(), w, box.h());
    }

    /**
     * The Reactor, Catalyst and Profiles pages' glass: the strip with the selected zone and thermowell; beside it the callouts
     * over the faint temperature curve, or ({@code profile}) the chosen curve with its axis. A click on a zone selects it, a click
     * on a thermowell's tick or tag selects that point.
     */
    static Door.Glass strip(SheetContext x, String id, Door.View view, TrickleBedDoor.Setup s, int[] colours, List<TrickleBedDoor.Offer> offers, boolean profile) {
        var spec = s.spec();
        var tags = new ArrayList<String>();
        for (int j = 0; j < s.wells().size(); j++) tags.add(TrickleBedDoor.tag(j));
        return new Door.Glass() {
            @Override public void draw(Canvas c, Skin skin, Rect box) {
                if (s.zones().isEmpty()) {
                    lines(c, box, x.text("door.reactor.no_zones"));
                    return;
                }
                var l = ReactorElevation.of(spec, strip(box));
                ReactorElevation.draw(c, l, spec, colours, view.zone, view.well, tags);
                var chart = chart(box);
                if (chart == null) return;
                c.batch(() -> {
                    c.fill(box.x() + ReactorElevation.STRIP, box.y() + 2, box.x() + ReactorElevation.STRIP + 1, box.bottom() - 2, ReactorElevation.alpha(Palette.LINE, 0x80));
                    // The zones' bands, faint across the chart, so a kink lies beside the distributor that makes it.
                    for (int z = 0; z + 1 < l.bounds().length; z++)
                        if (colours[z] >= 0) c.fill(chart.x(), l.bounds()[z], chart.right(), l.bounds()[z + 1], ReactorElevation.alpha(ReactorElevation.stroke(colours[z]), z % 2 == 0 ? 0x1C : 0x12));
                    for (int d = 1; d + 1 < l.bounds().length; d++) dashedH(c, chart.x(), chart.right(), l.bounds()[d], ReactorElevation.alpha(Palette.TEXT, 0x70));
                });
                var curve = profile && view.curve == TrickleBedDoor.Curve.PRESSURE.ordinal() ? TrickleBedDoor.Curve.PRESSURE : TrickleBedDoor.Curve.TEMPERATURE;
                var points = curve == TrickleBedDoor.Curve.PRESSURE ? pressure(x, id, s) : temperature(x, id, s);
                if (profile) curve(c, x, l, chart, points, curve == TrickleBedDoor.Curve.TEMPERATURE ? wells(x, id, s) : null, curve);
                else {
                    if (points != null) faint(c, l, chart, points);
                    callouts(c, x, id, l, chart, s, colours, view);
                }
            }

            @Override public @Nullable String click(Rect box, double px, double py) {
                if (s.zones().isEmpty()) return null;
                var l = ReactorElevation.of(spec, strip(box));
                int well = ReactorElevation.wellAt(l, px, py);
                if (well >= 0) return "well/" + well;
                int zone = ReactorElevation.zoneAt(l, px, py);
                return zone >= 0 ? "select/" + zone : null;
            }
        };
    }

    /** The bed's temperatures along its height, in the player's unit: each zone's inlet, half-way and outlet flash; null before a run. */
    static ReactorElevation.@Nullable Profile temperature(SheetContext x, String id, TrickleBedDoor.Setup s) {
        var results = x.state().shown(id);
        if (results == null) return null;
        var u = x.units().temperature();
        var depth = new ArrayList<Double>();
        var value = new ArrayList<Double>();
        boolean any = false;
        for (int z = 0; z < s.zones().size(); z++) {
            double top = s.top(z), bottom = s.top(z + 1);
            double[] k = {results.reading(id, TrickleBedUnit.zone(z, TrickleBedUnit.INLET)), results.reading(id, TrickleBedUnit.zone(z, TrickleBedUnit.HALF)),
                    results.reading(id, TrickleBedUnit.zone(z, TrickleBedUnit.OUTLET))};
            double[] at = {top, (top + bottom) / 2, bottom};
            for (int i = 0; i < 3; i++) {
                depth.add(at[i]);
                value.add(Double.isNaN(k[i]) ? Double.NaN : u.display(k[i]));
                any |= !Double.isNaN(k[i]);
            }
        }
        return any ? profile(depth, value) : null;
    }

    /** The pressure along the bed, in the player's unit: the outlet's set and each zone's drop above it; null before a run. */
    static ReactorElevation.@Nullable Profile pressure(SheetContext x, String id, TrickleBedDoor.Setup s) {
        var results = x.state().shown(id);
        if (results == null) return null;
        var u = x.units().pressure();
        double outlet = results.reading(id, TrickleBedUnit.PRESSURE_OUT);
        if (Double.isNaN(outlet)) return null;
        double[] drops = new double[s.zones().size()];
        double above = outlet;
        for (int z = 0; z < drops.length; z++) {
            drops[z] = results.reading(id, TrickleBedUnit.zone(z, TrickleBedUnit.DROP));
            if (Double.isNaN(drops[z])) return null;
            above += drops[z];
        }
        var depth = new ArrayList<Double>();
        var value = new ArrayList<Double>();
        double p = above;
        for (int z = 0; z < drops.length; z++) {
            depth.add(s.top(z));
            value.add(u.display(p));
            p -= drops[z];
            depth.add(s.top(z + 1));
            value.add(u.display(p));
        }
        return profile(depth, value);
    }

    /** The thermowells' temperatures at their depths, in the player's unit; null before a run. */
    static ReactorElevation.@Nullable Profile wells(SheetContext x, String id, TrickleBedDoor.Setup s) {
        var results = x.state().shown(id);
        if (results == null || s.wells().isEmpty()) return null;
        var depth = new ArrayList<Double>();
        var value = new ArrayList<Double>();
        for (int j = 0; j < s.wells().size(); j++) {
            double k = results.reading(id, TrickleBedUnit.well(j));
            depth.add(s.depth(j));
            value.add(Double.isNaN(k) ? Double.NaN : x.units().temperature().display(k));
        }
        return profile(depth, value);
    }

    private static ReactorElevation.Profile profile(List<Double> depth, List<Double> value) {
        double[] d = new double[depth.size()], v = new double[value.size()];
        for (int i = 0; i < d.length; i++) {
            d[i] = depth.get(i);
            v[i] = value.get(i);
        }
        return new ReactorElevation.Profile(d, v);
    }

    /** A chart's value range from {@code range}: {@link ReactorElevation#nice}, shared with the built reactor's live profile. */
    static double[] nice(double[] range) {
        return ReactorElevation.nice(range);
    }

    /** The curve faint behind the Reactor page's callouts. */
    private static void faint(Canvas c, ReactorElevation.Layout l, Rect chart, ReactorElevation.Profile p) {
        var range = nice(p.range());
        var points = ReactorElevation.points(l, p, range[0], range[1], chart.x() + 4, chart.right() - 4);
        c.batch(() -> polyline(c, points, ReactorElevation.alpha(Palette.ACCENT, 0x60)));
    }

    /** The Profiles page's curve at full strength: its axis under the bed with its ticks, its name over it, the outlet's value at its end, the thermowells as dots. */
    private static void curve(Canvas c, SheetContext x, ReactorElevation.Layout l, Rect chart, ReactorElevation.@Nullable Profile p, ReactorElevation.@Nullable Profile wells,
                              TrickleBedDoor.Curve curve) {
        var m = c.measure();
        String unit = curve == TrickleBedDoor.Curve.PRESSURE ? x.units().pressure().symbol() : x.units().temperature().symbol();
        String title = x.text("door.reactor.axis." + curve.name().toLowerCase(java.util.Locale.ROOT), unit);
        c.text(m.cut(title, chart.w()), chart.x(), chart.y() + 1, Palette.MUTED);
        if (p == null) {
            lines(c, new Rect(chart.x(), chart.y() + 12, chart.w(), Math.max(0, chart.h() - 12)), x.text("door.reactor.profile_none"));
            return;
        }
        var range = nice(p.range());
        // The outlet's value at the curve's end needs its room at the chart's right.
        String end = SheetUnits.number(curve == TrickleBedDoor.Curve.PRESSURE ? 2 : 1, p.value()[p.value().length - 1]);
        int x0 = chart.x() + 4, x1 = Math.max(x0 + 10, chart.right() - 4 - m.width(end) - 3);
        var points = ReactorElevation.points(l, p, range[0], range[1], x0, x1);
        int axis = l.bedBottom() + 1;
        c.batch(() -> {
            c.fill(x0, axis, x1 + 1, axis + 1, Palette.LINE);
            for (double t : ReactorElevation.ticks(range)) {
                int tx = (int) Math.round(x0 + (t - range[0]) / (range[1] - range[0]) * (x1 - x0));
                c.fill(tx, axis, tx + 1, axis + 3, Palette.LINE);
                dashedV(c, tx, l.bedTop(), axis, ReactorElevation.alpha(Palette.LINE, 0x50));
            }
            polyline(c, points, Palette.ACCENT);
        });
        // The ticks' values, where they do not touch the one before.
        int right = Integer.MIN_VALUE;
        for (double t : ReactorElevation.ticks(range)) {
            // As many decimals as the step has, so no two ticks read alike (a 0.05 bar step reads 60.05, 60.10).
            String text = SheetUnits.number(Math.max(0, (int) Math.ceil(-Math.log10(range[2]) - 1e-9)), t);
            int tx = (int) Math.round(x0 + (t - range[0]) / (range[1] - range[0]) * (x1 - x0)) - m.width(text) / 2;
            tx = Math.max(chart.x(), Math.min(tx, chart.right() - m.width(text)));
            if (tx <= right + 3 || axis + 3 + 9 > chart.bottom()) continue;
            c.text(text, tx, axis + 3, Palette.MUTED);
            right = tx + m.width(text);
        }
        int[] last = null;
        for (var point : points) if (point != null) last = point;
        if (last != null) c.text(end, Math.min(last[0] + 3, chart.right() - m.width(end)), Math.max(chart.y() + 11, last[1] - 9), Palette.TEXT);
        if (wells != null) {
            var dots = ReactorElevation.points(l, wells, range[0], range[1], x0, x1);
            c.batch(() -> {
                for (var dot : dots) if (dot != null) c.fill(dot[0] - 1, dot[1] - 1, dot[0] + 2, dot[1] + 2, 0xFFFFFFFF);
            });
        }
    }

    /**
     * The setup's callouts beside the strip, each at its height: a zone's number and height over its catalyst's name in its
     * colour, a quench's flow set and the flow it takes on the run shown at its distributor. A callout that would touch the one before moves down, the last ones up.
     */
    private static void callouts(Canvas c, SheetContext x, String id, ReactorElevation.Layout l, Rect chart, TrickleBedDoor.Setup s, int[] colours, Door.View view) {
        var m = c.measure();
        record Callout(int y, List<String> lines, List<Integer> colours) {
        }
        var items = new ArrayList<Callout>();
        int width = chart.w() - 4;
        for (int z = 0; z < s.zones().size(); z++) {
            var zone = s.zones().get(z);
            boolean chosen = z == view.zone;
            String head = x.text("door.reactor.callout_zone", z + 1, SheetUnits.number(1, zone.height()));
            String name = zone.catalyst().isBlank() ? x.text("door.reactor.no_catalyst") : TrickleBedDoor.shown(zone.catalyst());
            int y = (l.bounds()[z] + l.bounds()[z + 1]) / 2;
            items.add(new Callout(y, List.of(m.cut(head, width), m.cut(name, width)), List.of(chosen ? 0xFFFFFFFF : Palette.TEXT, ReactorElevation.stroke(colours[z]) == Palette.LINE ? Palette.MUTED : ReactorElevation.stroke(colours[z]))));
            if (z + 1 < s.zones().size() && s.quench(z).on())
                items.add(new Callout(l.bounds()[z + 1], quench(x, m, id, z, s.quench(z).flow(), width), List.of(Palette.TEXT, Palette.TEXT)));
        }
        items.sort(java.util.Comparator.comparingInt(Callout::y));
        int n = items.size();
        int[] top = new int[n];
        int floor = chart.y() + 1;
        for (int i = 0; i < n; i++) {
            int h = 10 * items.get(i).lines().size();
            top[i] = Math.max(floor, items.get(i).y() - h / 2);
            floor = top[i] + h + 1;
        }
        int ceiling = chart.bottom() - 1;
        for (int i = n - 1; i >= 0; i--) {
            int h = 10 * items.get(i).lines().size();
            top[i] = Math.min(top[i], ceiling - h);
            ceiling = top[i] - 1;
        }
        c.clip(chart);
        for (int i = 0; i < n; i++) {
            var item = items.get(i);
            int tx = chart.x() + 3, w = 0;
            for (var line : item.lines()) w = Math.max(w, m.width(line));
            c.fill(tx - 2, top[i] - 1, tx + w + 2, top[i] + 10 * item.lines().size(), BACKING);
            for (int k = 0; k < item.lines().size(); k++) c.text(item.lines().get(k), tx, top[i] + 10 * k, item.colours().get(k));
        }
        c.unclip();
    }

    /** A quench's callout: its set, and after a run what it takes of the wired quench (the sets share it); on two lines where one is too narrow. */
    private static List<String> quench(SheetContext x, com.wormzjl.icheme.client.gui.common.kit.Measure m, String id, int distributor, double flow, int width) {
        var results = x.state().shown(id);
        double taken = results == null ? Double.NaN : results.reading(id, TrickleBedUnit.quenchFlow(distributor));
        String set = Double.isFinite(flow) ? SheetUnits.number(2, flow) : "—";
        if (Double.isNaN(taken)) return List.of(m.cut(x.text("door.reactor.callout_quench", set), width));
        String line = x.text("door.reactor.callout_taking", set, SheetUnits.number(2, taken));
        if (m.width(line) <= width) return List.of(line);
        return List.of(m.cut(x.text("door.reactor.callout_quench", set), width), m.cut(x.text("door.reactor.callout_taken", SheetUnits.number(2, taken)), width));
    }

    // ---- The catalyst's life ----

    /**
     * The Catalyst life page's glass: the product's sulfur against process hours from the life's start over the hours shown,
     * the pressure drop fainter on its own scale at the right, each zone plugged inside the span marked with its hour. Where there is no chart it says why, in the door's own line
     * ({@link TrickleBedDoor#lifeLine}); while the run's lives are being worked out it says that.
     */
    static Door.Glass life(SheetContext x, String id, Door.View view, TrickleBedDoor.@Nullable Life shown) {
        return (c, skin, box) -> {
            String line = TrickleBedDoor.lifeLine(shown);
            if (line != null) {
                lines(c, box, x.text(shown == null && x.host().working() && x.state().shown(id) != null ? "door.reactor.life_working" : line));
                return;
            }
            lifeChart(c, x, box, shown.life(), view.span);
        };
    }

    private static void lifeChart(Canvas c, SheetContext x, Rect box, TrickleBedUnit.Life life, int span) {
        var m = c.measure();
        var u = x.units().pressure();
        double h0 = life.steps().getFirst().hours(), h1 = h0 + span;
        var shown = new ArrayList<TrickleBedUnit.LifeStep>();
        for (var step : life.steps()) if (step.hours() <= h1 + 1e-6) shown.add(step);
        double most = 0, dropLow = Double.NaN, dropHigh = Double.NaN;
        for (var step : shown) {
            if (Double.isFinite(step.sulfur())) most = Math.max(most, step.sulfur() * 1e6);
            double d = u.display(step.pressureDrop());
            if (!Double.isFinite(d)) continue;
            dropLow = Double.isNaN(dropLow) ? d : Math.min(dropLow, d);
            dropHigh = Double.isNaN(dropHigh) ? d : Math.max(dropHigh, d);
        }
        var sulfur = nice(new double[]{0, most > 1e-6 ? most : 1});
        var drop = nice(new double[]{Double.isNaN(dropLow) ? 0 : dropLow, Double.isNaN(dropHigh) ? 1 : dropHigh});
        String left = x.text("door.reactor.axis.sulfur"), right = x.text("door.reactor.axis.drop", u.symbol()), across = x.text("door.reactor.axis.hours");
        boolean twoLines = m.width(left) + 8 + m.width(right) > box.w() - 4;
        int py0 = box.y() + (twoLines ? 23 : 13), py1 = box.bottom() - 22;
        if (py1 - py0 < 20) {
            lines(c, box, x.text("door.reactor.life_small"));
            return;
        }
        String topLabel = SheetUnits.number(0, sulfur[1]), dropTop = SheetUnits.number(drop[2] < 1 ? 2 : 0, drop[1]);
        int px0 = box.x() + 4 + Math.max(m.width(topLabel), m.width("0")) + 3, px1 = box.right() - 4 - m.width(dropTop) - 3;
        if (px1 - px0 < 20) {
            lines(c, box, x.text("door.reactor.life_small"));
            return;
        }
        c.text(m.cut(left, box.w() - 4), box.x() + 2, box.y() + 2, Palette.MUTED);
        int rightY = twoLines ? box.y() + 12 : box.y() + 2;
        String rightText = m.cut(right, box.w() - 4);
        c.text(rightText, box.right() - 2 - m.width(rightText), rightY, ReactorElevation.alpha(Palette.MUTED, 0xA0));
        String acrossText = m.cut(across, box.w() - 4);
        c.text(acrossText, px1 - m.width(acrossText), box.bottom() - 10, Palette.MUTED);
        java.util.function.DoubleUnaryOperator xOf = h -> px0 + (h - h0) / (h1 - h0) * (px1 - px0);
        java.util.function.DoubleUnaryOperator yS = s -> py1 - (s - sulfur[0]) / (sulfur[1] - sulfur[0]) * (py1 - py0);
        java.util.function.DoubleUnaryOperator yP = p -> py1 - (p - drop[0]) / (drop[1] - drop[0]) * (py1 - py0);
        var sulfurPoints = new ArrayList<int[]>();
        var dropPoints = new ArrayList<int[]>();
        for (var step : shown) {
            int sx = (int) Math.round(xOf.applyAsDouble(step.hours()));
            sulfurPoints.add(Double.isFinite(step.sulfur()) ? new int[]{sx, (int) Math.round(yS.applyAsDouble(step.sulfur() * 1e6))} : null);
            double d = u.display(step.pressureDrop());
            dropPoints.add(Double.isFinite(d) ? new int[]{sx, (int) Math.round(yP.applyAsDouble(d))} : null);
        }
        c.batch(() -> {
            c.fill(px0, py0, px0 + 1, py1 + 1, Palette.LINE);
            c.fill(px0, py1, px1 + 1, py1 + 1, Palette.LINE);
            c.fill(px1, py0, px1 + 1, py1 + 1, ReactorElevation.alpha(Palette.LINE, 0x90));
            var ticks = ReactorElevation.ticks(sulfur);
            for (int i = 1; i + 1 < ticks.length; i++) dashedH(c, px0, px1, (int) Math.round(yS.applyAsDouble(ticks[i])), ReactorElevation.alpha(Palette.LINE, 0x60));
            polyline(c, dropPoints, ReactorElevation.alpha(Palette.MUTED, 0x90));
            polyline(c, sulfurPoints, Palette.ACCENT);
            // A zone plugged inside the span: a dashed line at its hour; a refused step: a red one.
            for (double hours : life.pluggedHours())
                if (hours >= h0 && hours <= h1) dashedV(c, (int) Math.round(xOf.applyAsDouble(hours)), py0, py1, Palette.WARN);
            if (life.stoppedHours() >= h0 && life.stoppedHours() <= h1) dashedV(c, (int) Math.round(xOf.applyAsDouble(life.stoppedHours())), py0, py1, Palette.RED);
        });
        c.text("0", px0 - 3 - m.width("0"), py1 - 4, Palette.MUTED);
        c.text(topLabel, px0 - 3 - m.width(topLabel), py0 - 4, Palette.MUTED);
        String dropBottom = SheetUnits.number(drop[2] < 1 ? 2 : 0, drop[0]);
        c.text(dropBottom, px1 + 3, py1 - 4, ReactorElevation.alpha(Palette.MUTED, 0xA0));
        c.text(dropTop, px1 + 3, py0 - 4, ReactorElevation.alpha(Palette.MUTED, 0xA0));
        String start = TrickleBedDoor.hours(h0), finish = TrickleBedDoor.hours(h1);
        c.text(start, px0 - m.width(start) / 2, py1 + 3, Palette.MUTED);
        if (px1 - m.width(finish) / 2 > px0 + m.width(start) / 2 + 4) c.text(finish, Math.min(px1 - m.width(finish) / 2, box.right() - 2 - m.width(finish)), py1 + 3, Palette.MUTED);
        // A row a zone, so no two marks share one.
        for (int z = 0; z < life.pluggedHours().length; z++) {
            double hours = life.pluggedHours()[z];
            if (!(hours >= h0 && hours <= h1)) continue;
            String mark = x.text("door.reactor.plugged_mark", z + 1);
            int sx = (int) Math.round(xOf.applyAsDouble(hours));
            c.text(mark, Math.max(px0 + 2, Math.min(sx + 2, px1 - m.width(mark))), py0 + 1 + 10 * z, Palette.WARN);
        }
    }

    // ---- The limits ----

    /** The Equipment page's glass: the sizing's limits for this reactor, each a lamp, its name, its value and its bound; it scrolls where taller than the glass. */
    static Door.Glass limits(SheetContext x, String id, Door.View view) {
        return new Door.Glass() {
            @Override public void draw(Canvas c, Skin skin, Rect box) {
                var sized = SizingPage.sized(x);
                var unit = sized == null ? null : sized.units().get(id);
                // A rating holds for the run on show: a unit changed since shows none, as on the other pages.
                if (x.state().shown(id) == null || unit == null || unit.rating().readings().isEmpty()) {
                    view.glass.layout(box, box.right() - ScrollView.BAR, 0);
                    lines(c, box, x.text("door.reactor.rate"));
                    return;
                }
                var readings = unit.rating().readings();
                int full = table(c, x, readings, box, 0, false);
                var inner = box;
                if (full > box.h()) {
                    inner = new Rect(box.x(), box.y(), Math.max(0, box.w() - ScrollView.BAR - 2), box.h());
                    full = table(c, x, readings, inner, 0, false);
                }
                var scroll = view.glass;
                scroll.layout(box, box.right() - ScrollView.BAR, full);
                c.clip(box);
                table(c, x, readings, inner, scroll.offset(), true);
                c.unclip();
                scroll.drawBar(c, skin);
            }

            @Override public ScrollView scroll() {
                return view.glass;
            }
        };
    }

    /** The limits' table in {@code box} scrolled by {@code dy}: a reading a band, its lamp and name, its value under at the left and its bound at the right (under it where both do not fit); its height. */
    private static int table(Canvas c, SheetContext x, List<com.wormzjl.icheme.science.flowsheet.sizing.Reading> readings, Rect box, int dy, boolean draw) {
        var m = c.measure();
        int y = box.y() + 2 - dy, band = 0, inner = Math.max(10, box.w() - 14);
        for (var r : readings) {
            var name = m.wrap(SizingPage.limitName(x, r.limit()), inner);
            String value = SizingPage.value(x, r), bound = SizingPage.limit(x, r);
            boolean apart = 10 + m.width(value) + 8 + m.width(bound) > box.w() - 4;
            int h = 10 * (name.size() + (apart ? 2 : 1)) + 2;
            if (draw) {
                if (band % 2 == 1) c.fill(box.x(), y - 1, box.right(), y + h - 1, com.wormzjl.icheme.client.gui.common.DialogColumns.BAND);
                c.fill(box.x() + 3, y + 2, box.x() + 8, y + 7, SizingPage.colour(r.lamp()));
                for (int i = 0; i < name.size(); i++) c.text(name.get(i), box.x() + 12, y + 10 * i, Palette.TEXT);
                int vy = y + 10 * name.size();
                c.text(value, box.x() + 12, vy, Palette.ACCENT);
                String cutBound = m.cut(bound, box.w() - 14);
                c.text(cutBound, box.right() - 3 - m.width(cutBound), apart ? vy + 10 : vy, Palette.MUTED);
            }
            y += h;
            band++;
        }
        return y + dy - box.y();
    }

    // ---- Drawing ----

    /** {@code text} wrapped across the glass from its top, muted: what the glass says where it has nothing to draw. */
    static void lines(Canvas c, Rect box, String text) {
        var m = c.measure();
        int y = box.y() + 3;
        for (var line : m.wrap(text, Math.max(10, box.w() - 8))) {
            if (y + 9 > box.bottom()) return;
            c.text(line, box.x() + 4, y, Palette.MUTED);
            y += 10;
        }
    }

    /** Lines through {@code points}, broken at each null. */
    static void polyline(Canvas c, List<int[]> points, int colour) {
        int[] last = null;
        for (var point : points) {
            if (point != null && last != null) ReactorElevation.line(c, last[0], last[1], point[0], point[1], colour);
            last = point;
        }
    }

    static void dashedH(Canvas c, int x0, int x1, int y, int colour) {
        for (int x = x0; x < x1; x += 4) c.fill(x, y, Math.min(x + 2, x1), y + 1, colour);
    }

    static void dashedV(Canvas c, int x, int y0, int y1, int colour) {
        for (int y = y0; y < y1; y += 4) c.fill(x, y, x + 1, Math.min(y + 2, y1), colour);
    }
}
