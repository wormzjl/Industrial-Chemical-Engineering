package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A built trickle-bed reactor's pages (batch 2026-12-11-catalyst-trickle-bed, W4.6, option B): every text has its English line;
 * every row count comes from the facts (the zones, the distributors that inject), so the rows and their widgets stand where
 * they stand before the first publication and while the readings change; boxes in line, labels beside their boxes where they
 * fit, no text cut, at every width the door takes; the Quench page's sets step for an editor and stand in line for a reader (W4.4); the Catalyst page leads with its
 * loading key and shows one bar set a zone; the conditions in words on the status line; the Overview's wider schematic glass;
 * the live profile's dots at their thermowells' heights, broken at a quench. Hand-made pages only: no number of a solve.
 */
public class ReactorColumnTest {
    private static final Measure M = Measure.fixed(6);

    /** The player's units as the tests write them: °C, bar, kg/h. */
    public static final ReactorColumn.Units UNITS = new ReactorColumn.Units() {
        public String pressure(double pascals) { return String.format(Locale.ROOT, "%.1f", pascals / 1e5); }
        public String pressureSymbol() { return "bar"; }
        public String temperature(double kelvin) { return String.format(Locale.ROOT, "%.1f", kelvin - 273.15); }
        public String temperatureSymbol() { return "°C"; }
        public String number(double value) { return DeviceMeters.value(value); }
        public String flow(double kgPerSecond) { return DeviceMeters.value(3600 * kgPerSecond); }
        public String flowSymbol() { return "kg/h"; }
        public double temperatureValue(double kelvin) { return kelvin - 273.15; }
    };

    /**
     * A hand-made page of a reactor of {@code zones} zones, its distributors' quench sets 1.2 kg/s where {@code injects} says, each
     * zone 3000 kg more than the one above; {@code reading} the last cycle's readings (else none, as before the first cycle):
     * {@code wells} thermowells, the conditions {@code conditions}.
     */
    public static FluidView.Reactor page(boolean[] injects, boolean reading, int wells, List<String> conditions) {
        int zones = injects.length + 1;
        double[] sets = new double[zones - 1], takes = new double[zones - 1], kg = new double[zones], rise = new double[zones], mean = new double[zones];
        for (int k = 0; k < sets.length; k++) {
            sets[k] = injects[k] ? 1.2 : 0;
            takes[k] = injects[k] ? 1.1 : 0;
        }
        for (int z = 0; z < zones; z++) {
            kg[z] = 3000 * (z + 1);
            rise[z] = 5 + 4 * z;
            mean[z] = 620 + 3 * z;
        }
        double[] well = new double[wells];
        for (int j = 0; j < wells; j++) well[j] = 618 + 2.5 * j;
        return reading
                ? new FluidView.Reactor(60e5, sets, true, kg, 2.5, .3, well, rise, mean, 625.0, 1.9e5, takes, .97, .78, conditions, List.of(), List.of(), true)
                : new FluidView.Reactor(60e5, sets, true, kg, null, null, new double[0], new double[0], new double[0], null, null, new double[0], null, null,
                List.of(), List.of(), List.of(), false);
    }

    /** The input of {@code page} for a reactor whose distributors inject as {@code injects}; {@code state} each filled zone's (null: unknown). */
    public static ReactorColumn.Input input(boolean[] injects, FluidView.Reactor page, ReactorColumn.State state) {
        var zones = new ArrayList<ReactorColumn.Zone>();
        for (int z = 0; z <= injects.length; z++) {
            double kg = page == null ? 0 : page.catalystKilograms()[z];
            zones.add(new ReactorColumn.Zone(kg, state == null ? null : "NiMo trilobe", state, kg > 0 ? 0 : -1));
        }
        return new ReactorColumn.Input(page, injects, zones);
    }

    /** The reactors the gates draw: one zone; three zones with the upper distributor only redistributing; four zones all quenched. */
    static final List<boolean[]> LAYOUTS = List.of(new boolean[0], new boolean[]{false, true}, new boolean[]{true, true, true});

    /** A queued edit's sets on a reactor whose distributors inject as given: 182.5 bar and 12.5 kg/s, the longest values the LCDs show. */
    private static final java.util.function.Function<boolean[], ReactorColumn.Sets> QUEUED = injects -> {
        double[] quench = new double[injects.length];
        for (int k = 0; k < quench.length; k++) quench[k] = injects[k] ? 12.5 : 0;
        return new ReactorColumn.Sets(182.5e5, quench);
    };

    private static final ReactorColumn.State WORN = new ReactorColumn.State(.91, .98, .12, .02);

    @Test
    void everyTextTheColumnNamesHasItsEnglishLine() {
        var t = new HeatControlColumnTest.Recording();
        for (var injects : LAYOUTS)
            for (boolean reading : new boolean[]{true, false}) {
                var in = input(injects, page(injects, reading, 6, List.of("HYDROGEN_SHORT", "EFFLUENT_FULL", "QUENCH_SHORT")), reading ? WORN : null);
                ReactorColumn.overview(in, UNITS, t);
                ReactorColumn.quench(in, true, UNITS, t);
                ReactorColumn.catalyst(in, true, "Refused", UNITS, t);
                ReactorColumn.status(in.page(), "RUNNING", t);
            }
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void theOverviewsRowsComeFromTheZonesAndTheDistributors() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{false, true};
        var rows = ReactorColumn.overview(input(injects, page(injects, true, 6, List.of()), null), UNITS, t);
        assertEquals(List.of(t.get("device_group.readings"), t.get("device_group.reactor_zones"), t.get("device_group.reactor_quench")),
                rows.stream().map(r -> ((Column.Group) r).title()).toList());
        var zones = ((Column.Group) rows.get(1)).rows();
        assertEquals(6, zones.size(), "a rise and an average a zone");
        assertEquals(t.get("reactor.zone_rise", 2), ((Column.Reading) zones.get(2)).label());
        assertEquals(UNITS.number(9), ((Column.Reading) zones.get(2)).value(), "zone 2's rise as published, K");
        assertEquals("K", ((Column.Reading) zones.get(2)).unit(), "a rise is a difference: kelvin in every unit");
        var valves = ((Column.Group) rows.get(2)).rows();
        assertEquals(2, valves.size(), "one valve, the lower distributor's: its set and its flow");
        assertEquals(t.get("reactor.valve_set", "FV-2"), ((Column.Reading) valves.getFirst()).label(), "the valve under zone 2 is FV-2, its place from the top");
        assertArrayEquals(new int[]{0, 2}, input(injects, null, null).valves(), "a distributor that does not inject has no valve; its number is skipped");
        assertArrayEquals(new int[]{1, 2, 3}, input(new boolean[]{true, true, true}, null, null).valves());
        // No distributor injecting: the group says so in a line.
        var plain = ReactorColumn.overview(input(new boolean[]{false}, page(new boolean[]{false}, true, 2, List.of()), null), UNITS, t);
        assertInstanceOf(Column.Line.class, ((Column.Group) plain.get(2)).rows().getFirst());
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void aReadingNotYetPublishedShowsADash() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{true};
        for (var group : ReactorColumn.overview(input(injects, page(injects, false, 4, List.of()), null), UNITS, t))
            for (var row : ((Column.Group) group).rows())
                if (row instanceof Column.Reading r && !r.key().contains("valve_set")) assertEquals("—", r.value(), r.label());
        for (var group : ReactorColumn.overview(input(injects, null, null), UNITS, t))
            for (var row : ((Column.Group) group).rows()) if (row instanceof Column.Reading r) assertEquals("—", r.value(), "before the first view: " + r.label());
    }

    /** Every page at every width the door takes: rows inside, no text cut, boxes in line, no widget moves when the readings arrive or change. */
    @Test
    void eachPageFitsAndKeepsItsWidgetsAtEveryWidth() {
        var t = new HeatControlColumnTest.Recording();
        for (var injects : LAYOUTS)
            for (boolean edit : new boolean[]{true, false}) {
                var running = input(injects, page(injects, true, 12, List.of()), WORN);
                var other = input(injects, page(injects, true, 12, List.of("HYDROGEN_SHORT")), new ReactorColumn.State(.2, .5, .7, .4));
                var waiting = input(injects, page(injects, false, 12, List.of()), null);
                var none = input(injects, null, null);
                record Page(String name, IntFunction<Rect> pane, java.util.function.Function<ReactorColumn.Input, List<Column.Row>> rows) {}
                var pages = List.of(
                        new Page("overview", w -> ReactorColumn.layout(w, 254).readings(), in -> VesselOverview.alignedUnits(ReactorColumn.overview(in, UNITS, t))),
                        new Page("quench", w -> ReactorColumn.pages(w, 254).door(), in -> ReactorColumn.quench(in, edit, in == none ? QUEUED.apply(injects) : null, UNITS, t)),
                        new Page("catalyst", w -> ReactorColumn.pages(w, 254).door(), in -> ReactorColumn.catalyst(in, edit, null, UNITS, t)));
                for (var p : pages)
                    for (int width = 300; width <= 790; width += 7)
                        for (int bar : new int[]{0, ScrollView.BAR + 4}) {
                            int available = p.pane().apply(width).w() - bar;
                            String what = p.name() + " " + injects.length + " distributors" + (edit ? " editor" : " reader") + " at " + available;
                            var column = Column.place(p.rows().apply(running), 0, 0, available, M, Column.Metrics.COMPACT);
                            DeviceColumnTest.assertInLine(column, what);
                            for (var placed : column.rows()) {
                                assertTrue(placed.rect().right() <= available, what + ": a row outside the column " + placed.row());
                                for (var text : placed.texts()) assertTrue(M.width(text) <= placed.rect().w(), what + ": a text cut: " + text);
                            }
                            for (var in : List.of(other, waiting, none)) {
                                var moved = Column.place(p.rows().apply(in), 0, 0, available, M, Column.Metrics.COMPACT);
                                assertEquals(column.rows().size(), moved.rows().size(), what);
                                for (int i = 0; i < column.rows().size(); i++)
                                    assertEquals(column.rows().get(i).slots(), moved.rows().get(i).slots(), what + ": a widget moved");
                            }
                        }
            }
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /**
     * The Quench page (W4.4): the outlet set, then each valve's flow set and flow, settings on the door's LCDs; an editor's step
     * with their − and + keys, a reader's stand in line with no stepper; a queued edit's sets show on the LCDs until the reply.
     */
    @Test
    void theQuenchPagesSetsStepForAnEditorAndShowWhatIsPending() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{false, true};
        var in = input(injects, page(injects, true, 6, List.of()), null);
        for (boolean edit : new boolean[]{true, false}) {
            var rows = ReactorColumn.quench(in, edit, UNITS, t);
            var settings = settings(rows);
            assertEquals(List.of(ReactorColumn.VALVE_SET + 2), settings.stream().map(Column.Setting::key).toList(), "the flow sets step");
            assertTrue(settings.stream().allMatch(s -> s.steps() == edit), edit ? "an editor steps every flow set" : "a reader's sets are read-only");
            assertEquals(UNITS.flow(1.2), settings.getFirst().value(), "the valve's set as stored");
            var outlet = ((Column.Group) rows.getFirst()).rows().getFirst();
            if (edit) assertEquals(ReactorColumn.OUTLET_SET, assertInstanceOf(Column.Field.class, outlet).key(), "an editor types the outlet set");
            else assertEquals("60.0", assertInstanceOf(Column.Reading.class, outlet).value(), "a reader sees the outlet set as stored, bar");
        }
        assertEquals(t.get("device_group.reactor_valve", "FV-2", 2), ((Column.Group) ReactorColumn.quench(in, true, UNITS, t).get(1)).title(), "FV-2 is under zone 2");
        var queuedRows = ReactorColumn.quench(in, true, new ReactorColumn.Sets(62e5, new double[]{0, 1.6}), UNITS, t);
        var queued = settings(queuedRows);
        assertEquals(UNITS.flow(1.6), queued.getFirst().value(), "the queued valve set shown");
        assertTrue(queued.getFirst().hint().endsWith(t.get("reactor.set_pending")), "its hover says it waits");
        var typed = (Column.Field) ((Column.Group) queuedRows.getFirst()).rows().getFirst();
        assertTrue(typed.hint().endsWith(t.get("reactor.set_pending")), "the typed outlet set's hover says it waits");
        var read = (Column.Reading) ((Column.Group) ReactorColumn.quench(in, false, new ReactorColumn.Sets(62e5, new double[]{0, 1.6}), UNITS, t).getFirst()).rows().getFirst();
        assertEquals("62.0", read.value(), "the queued outlet set shown to a reader");
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** A stepper's press: a valve's set by 0.1 kg/s, never under 0; the outlet set is typed, never stepped. */
    @Test
    void aStepMovesOnlyItsOwnSet() {
        var from = new ReactorColumn.Sets(60e5, new double[]{0, 1.2, 0.05});
        int[] valves = {0, 1, 2};
        assertNull(ReactorColumn.step(ReactorColumn.OUTLET_SET + "+", from, valves, false), "the outlet set has no stepper");
        assertArrayEquals(new double[]{0, 1.7, 0.05}, ReactorColumn.step(ReactorColumn.VALVE_SET + 1 + "+", from, valves, true).quench(), 1e-12, "Shift steps five");
        var valve = ReactorColumn.step(ReactorColumn.VALVE_SET + 1 + "+", from, valves, false);
        assertArrayEquals(new double[]{0, 1.3, 0.05}, valve.quench(), 1e-12);
        assertEquals(60e5, valve.outlet(), "the outlet stays");
        assertArrayEquals(new double[]{0, 1.2, 0}, ReactorColumn.step(ReactorColumn.VALVE_SET + 2 + "-", from, valves, false).quench(), 1e-12, "never under 0");
        assertNull(ReactorColumn.step(ReactorColumn.VALVE_SET + 3 + "+", from, valves, false), "no such valve");
        assertNull(ReactorColumn.step(ReactorColumn.OPEN_LOADING, from, valves, false), "no stepper");
    }

    private static List<Column.Setting> settings(List<Column.Row> rows) {
        var settings = new ArrayList<Column.Setting>();
        for (var row : rows)
            for (var inner : ((Column.Group) row).rows()) {
                if (inner instanceof Column.Setting s) settings.add(s);
            }
        return settings;
    }

    /** The Catalyst page: its loading key first (an editor's), then a group a zone: its mass, its design, one bar set; a refusal last. */
    @Test
    void theCatalystPageLeadsWithItsLoadingKeyAndShowsOneBarSetAZone() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{true, true};
        var worn = ReactorColumn.catalyst(input(injects, page(injects, true, 6, List.of()), WORN), true, "Refused: the reactor is hot", UNITS, t);
        var key = ((Column.Buttons) worn.getFirst()).buttons().getFirst();
        assertEquals(ReactorColumn.OPEN_LOADING, key.key());
        assertTrue(key.active(), "an editor may open the loading menu");
        assertFalse(((Column.Buttons) ReactorColumn.catalyst(input(injects, null, null), false, null, UNITS, t).getFirst()).buttons().getFirst().active(), "a reader may not");
        assertEquals(1 + 3 + 1, worn.size(), "the key, a group a zone, the refusal last");
        assertInstanceOf(Column.Paragraph.class, worn.getLast(), "the refusal is the column's last row");
        var zone = ((Column.Group) worn.get(1)).rows();
        assertEquals(t.get("device_group.reactor_zone", 1), ((Column.Group) worn.get(1)).title());
        assertEquals(1, zone.stream().filter(Column.Reading.class::isInstance).count(), "the mass");
        assertEquals("NiMo trilobe", ((Column.Paragraph) zone.get(1)).text());
        var gauges = zone.stream().filter(Column.Gauge.class::isInstance).map(Column.Gauge.class::cast).toList();
        assertEquals(4, gauges.size(), "one bar set a zone: activity, sulfided, metals, sintered");
        assertEquals(.91, gauges.getFirst().share(), 1e-12);
        // Unknown state (the view carries none yet): dashes on empty bars; an empty zone says so.
        var unknown = ReactorColumn.catalyst(input(injects, page(injects, true, 6, List.of()), null), true, null, UNITS, t);
        for (var g : ((Column.Group) unknown.get(1)).rows())
            if (g instanceof Column.Gauge gauge) {
                assertEquals("—", gauge.value());
                assertEquals(0.0, gauge.share());
            }
        assertEquals("—", ((Column.Paragraph) ((Column.Group) unknown.get(1)).rows().get(1)).text(), "a design the view does not name");
        var empty = ReactorColumn.catalyst(input(injects, null, null), true, null, UNITS, t);
        assertEquals(t.get("reactor.empty"), ((Column.Paragraph) ((Column.Group) empty.get(1)).rows().get(1)).text());
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void theStatusSaysTheConditionsInWords() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{true};
        var short_ = page(injects, true, 2, List.of("HYDROGEN_SHORT", "QUENCH_SHORT"));
        assertEquals(t.get("reactor_condition.hydrogen_short") + " · " + t.get("reactor_condition.quench_short"), ReactorColumn.status(short_, "RUNNING", t));
        assertNull(ReactorColumn.status(page(injects, true, 2, List.of()), "RUNNING", t), "no condition: the engine's words");
        assertNull(ReactorColumn.status(short_, "HELD: the island waits", t), "a hold first");
        assertNull(ReactorColumn.status(page(injects, false, 2, List.of()), "WAITING: the unit's first cycle", t));
        assertNull(ReactorColumn.status(null, "RUNNING", t));
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** Option B's panes: at the design size the schematic glass is 150 px, taken from the right glass; the panes stay in the screen. */
    @Test
    void theOverviewWidensItsSchematicGlassFromTheRightGlass() {
        var design = ReactorColumn.layout(464, 254);
        var boiler = VesselOverview.boiler(464, 254);
        assertFalse(design.compact(), "the design size keeps three panes");
        assertEquals(ReactorColumn.FIGURE_WIDTH, design.figure().w());
        assertEquals(boiler.readings(), design.readings());
        assertEquals(boiler.composition().right(), design.composition().right());
        assertEquals(design.figure().right() + (boiler.composition().x() - boiler.figure().right()), design.composition().x());
        assertTrue(ReactorColumn.layout(304, 224).compact(), "the smallest window shares a pane between the drawing and the readings");
        for (int width = 300; width <= 790; width += 7)
            for (int height : new int[]{224, 254, 480}) {
                var l = ReactorColumn.layout(width, height);
                assertTrue(l.composition().right() <= width - 5 && l.composition().w() >= 100, width + ": " + l);
                assertTrue(l.figure().w() >= 100, width + ": " + l);
                var p = ReactorColumn.pages(width, height);
                assertTrue(p.glass().right() <= width - 5 && p.glass().w() >= 100, width + ": " + p);
            }
    }

    /** The live profile: a dot a reading at its thermowell's height inside the chart, its value beside it inside the chart; no dot before a reading. */
    @Test
    void theLiveProfilePutsEachReadingAtItsThermowell() {
        var spec = new ReactorElevation.Spec(2.4, new double[]{2, 6, 8}, new boolean[]{false, true}, new double[]{1, 3, 6, 8.5, 12, 15.5});
        double[] wells = {346.2, 351.8, 359.6, 353.4, 361.9, 366.3};
        var tips = new ArrayList<List<String>>();
        var tags = new ArrayList<String>();
        for (int j = 0; j < wells.length; j++) {
            tags.add("TI-" + (j + 1));
            tips.add(List.of("TI-" + (j + 1)));
        }
        var zoneTips = List.of(List.of("Zone 1"), List.of("Zone 2"), List.of("Zone 3"));
        var area = new Rect(165, 76, 150, 127);
        var read = ReactorFigure.layout(area, new ReactorFigure.Input(spec, new int[]{0, 1, 1}, tags, wells, "°C", tips, zoneTips, "Waiting"), M);
        assertNotNull(read.chart(), "a 150 px glass has its chart");
        for (int j = 0; j < wells.length; j++) {
            var dot = read.dots().get(j);
            assertEquals(read.strip().wells()[j], dot[1], "dot " + j + " level with its tick");
            assertTrue(dot[0] >= read.chart().x() && dot[0] < read.chart().right(), "dot " + j + " in the chart");
            assertEquals(List.of("TI-" + (j + 1)), read.tip(dot[0], dot[1]), "a dot's hover is its thermowell's");
        }
        assertTrue(read.dots().get(5)[0] > read.dots().get(0)[0], "hotter reads further right");
        for (var label : read.labels()) assertTrue(label.box().x() >= read.chart().x() && label.box().right() <= read.chart().right(), label.toString());
        // The line breaks only at a distributor that injects: zone 2's (at 8 m), not zone 1's (at 2 m).
        assertFalse(ReactorFigure.quenchBetween(spec, 1, 3), "zone 1's distributor redistributes");
        assertTrue(ReactorFigure.quenchBetween(spec, 6, 8.5), "zone 2's distributor quenches");
        double[] none = new double[wells.length];
        java.util.Arrays.fill(none, Double.NaN);
        var waiting = ReactorFigure.layout(area, new ReactorFigure.Input(spec, new int[]{0, 1, 1}, tags, none, "°C", tips, zoneTips, "Waiting"), M);
        assertTrue(waiting.dots().isEmpty() && waiting.labels().isEmpty(), "no reading, no dot");
        int y = (waiting.strip().bounds()[1] + waiting.strip().bounds()[2]) / 2;
        assertEquals(List.of("Zone 2"), waiting.tip(waiting.strip().cx(), y), "a zone's hover on the strip");
    }

    /** The Bed page: its height holds every zone's lines, a catalyst's long name wrapped, never cut. */
    @Test
    void theBedPageHoldsEveryZone() {
        var zones = new ArrayList<ReactorFigure.BedZone>();
        for (int z = 0; z < 4; z++) zones.add(new ReactorFigure.BedZone("Zone " + (z + 1), z == 2 ? "A very long catalyst design name that wraps" : "NiMo trilobe", 0, "13.2 K", z == 3 ? null : .9, z == 3 ? "—" : "0.9"));
        var bed = new ReactorFigure.Bed("Rise", "Activity", zones);
        int narrow = ReactorFigure.bedHeight(bed, 120, M), wide = ReactorFigure.bedHeight(bed, 600, M);
        assertTrue(narrow > wide, "the long name wraps in a narrow glass");
        assertEquals(Measure.LINE + 2 + 4 * (3 * Measure.LINE + 2), wide);
    }
}
