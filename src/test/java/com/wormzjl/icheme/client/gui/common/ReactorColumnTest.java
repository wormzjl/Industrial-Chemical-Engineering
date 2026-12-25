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
 * A built trickle-bed reactor's pages: every text has its English line;
 * every row count comes from the facts (the zones, the distributors that inject), so the rows and their widgets stand where
 * they stand before the first publication and while the readings change; boxes in line, labels beside their boxes where they
 * fit, no text cut, at every width the door takes; the Quench page's sets step for an editor and stand in line for a reader; the Catalyst page leads with its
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
                ? new FluidView.Reactor(60e5, sets, kg, 2.5, .3, well, rise, mean, 625.0, 1.9e5, takes, .97, .78, conditions, List.of(),
                java.util.Collections.nCopies(zones, "NiMo trilobe"), filled(zones, .9), filled(zones, .98), filled(zones, .12), filled(zones, .02), filled(zones, .05),
                filled(zones, 15000), filled(zones - 1, .55), filled(zones, 619), 618.0, 639.0, 6e5, 2.6, true, filled(zones - 1, -1))
                : unread(60e5, sets, kg, null, null, new double[0]);
    }

    /** A page before its zones' states and its temperatures are read: the sets, the catalyst, the flows and {@code wells} alone. */
    public static FluidView.Reactor unread(double outlet, double[] sets, double[] kilograms, Double feed, Double hydrogen, double[] wells) {
        double[] none = new double[0];
        return new FluidView.Reactor(outlet, sets, kilograms, feed, hydrogen, wells, none, none, null, null, none, null, null, List.of(), List.of(), List.of(), none, none, none, none, none,
                none, none, none, null, null, null, null, false, none);
    }

    private static double[] filled(int n, double value) {
        double[] out = new double[n];
        java.util.Arrays.fill(out, value);
        return out;
    }

    /** {@code page} with a controller holding its valves at {@code held}, kg/s by distributor (-1: none). */
    public static FluidView.Reactor held(FluidView.Reactor p, double... held) {
        return new FluidView.Reactor(p.outletSet(), p.quenchSets(), p.catalystKilograms(), p.feed(), p.hydrogen(), p.wellKelvin(), p.zoneRise(), p.zoneMean(),
                p.averageKelvin(), p.pressureDrop(), p.quenchTakes(), p.sulfurRemoved(), p.nitrogenRemoved(), p.conditions(), p.tableNotices(),
                p.zoneDesigns(), p.zoneActivity(), p.zoneSulfided(), p.zoneMouthFill(), p.zoneSintered(), p.zoneCoke(), p.zoneCapacityKilograms(), p.quenchOpenings(),
                p.zoneInletKelvin(), p.inletKelvin(), p.outletKelvin(), p.allowedPressureDrop(), p.hydrogenPerFeed(), p.running(), held);
    }

    /** {@code page} whose table notes {@code notices}. */
    private static FluidView.Reactor noted(FluidView.Reactor p, List<String> notices) {
        double[] none = new double[0];
        return new FluidView.Reactor(p.outletSet(), p.quenchSets(), p.catalystKilograms(), p.feed(), p.hydrogen(), p.wellKelvin(), p.zoneRise(), p.zoneMean(),
                p.averageKelvin(), p.pressureDrop(), p.quenchTakes(), p.sulfurRemoved(), p.nitrogenRemoved(), p.conditions(), notices,
                List.of(), none, none, none, none, none, none, none, none, null, null, null, null, false, none);
    }

    /** The input of {@code page} for a reactor whose distributors inject as {@code injects}; {@code state} each filled zone's (null: unknown). */
    public static ReactorColumn.Input input(boolean[] injects, FluidView.Reactor page, ReactorColumn.State state) {
        var zones = new ArrayList<ReactorColumn.Zone>();
        for (int z = 0; z <= injects.length; z++) {
            double kg = page == null ? 0 : page.catalystKilograms()[z];
            zones.add(new ReactorColumn.Zone(kg, state == null ? 0 : 15000, state == null ? null : "NiMo trilobe", state, kg > 0 ? 0 : -1));
        }
        return new ReactorColumn.Input(page, injects, zones, page == null || page.feed() == null ? null : 1 / 850.0);
    }

    /** The reactors the gates draw: one zone; three zones with the upper distributor only redistributing; four zones all quenched. */
    static final List<boolean[]> LAYOUTS = List.of(new boolean[0], new boolean[]{false, true}, new boolean[]{true, true, true});

    private static final ReactorColumn.State WORN = new ReactorColumn.State(.91, .98, .12, .02, .05);

    @Test
    void everyTextTheColumnNamesHasItsEnglishLine() {
        var t = new HeatControlColumnTest.Recording();
        for (var injects : LAYOUTS)
            for (boolean reading : new boolean[]{true, false}) {
                var in = input(injects, page(injects, reading, 6, List.of("HYDROGEN_SHORT", "EFFLUENT_FULL", "QUENCH_SHORT")), reading ? WORN : null);
                ReactorColumn.overview(in, UNITS, t);
                ReactorColumn.controls(in, true, UNITS, t);
                ReactorColumn.catalyst(in, true, UNITS, t);
                ReactorColumn.status(in.page(), "RUNNING", t);
            }
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void theOverviewsRowsComeFromTheZonesAndTheDistributors() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{false, true};
        var rows = ReactorColumn.overview(input(injects, page(injects, true, 6, List.of()), null), UNITS, t);
        assertEquals(List.of(t.get("device_group.reactor_bed"), t.get("device_group.reactor_drop"), t.get("device_group.reactor_flows"), t.get("device_group.reactor_conversion"),
                        t.get("device_group.reactor_zone", 1), t.get("device_group.reactor_zone", 2), t.get("device_group.reactor_zone", 3), t.get("device_group.reactor_quench")),
                rows.stream().map(r -> ((Column.Group) r).title()).toList(), "the help tour's fifth stop is group 4, zone 1");
        var zone = ((Column.Group) rows.get(5)).rows();
        assertEquals(2, zone.size(), "a rise and an average a zone");
        assertEquals(t.get("reactor.zone_rise"), ((Column.Reading) zone.getFirst()).label());
        assertEquals(UNITS.number(9), ((Column.Reading) zone.getFirst()).value(), "zone 2's rise as published, K");
        assertEquals("K", ((Column.Reading) zone.getFirst()).unit(), "a rise is a difference: kelvin in every unit");
        var valves = ((Column.Group) rows.getLast()).rows();
        assertEquals(4, valves.size(), "one valve, the lower distributor's: its set, its flow, its opening and the temperature under it");
        assertEquals(UNITS.number(55), ((Column.Reading) valves.get(2)).value(), "the opening, %");
        assertEquals(UNITS.temperature(619), ((Column.Reading) valves.get(3)).value(), "the zone below's inlet");
        assertEquals(t.get("reactor.valve_set", "FV-2"), ((Column.Reading) valves.getFirst()).label(), "the valve under zone 2 is FV-2, its place from the top");
        assertArrayEquals(new int[]{0, 2}, input(injects, null, null).valves(), "a distributor that does not inject has no valve; its number is skipped");
        assertArrayEquals(new int[]{1, 2, 3}, input(new boolean[]{true, true, true}, null, null).valves());
        // No distributor injecting: the group says so in a line.
        var plain = ReactorColumn.overview(input(new boolean[]{false}, page(new boolean[]{false}, true, 2, List.of()), null), UNITS, t);
        assertInstanceOf(Column.Line.class, ((Column.Group) plain.getLast()).rows().getFirst());
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** The Overview's readings of the bed: its ends, what its catalysts allow, the hydrogen a volume of oil takes; none shown where the page gives none. */
    @Test
    void theBedsReadingsAreThePagesInTheirUnits() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{true};
        var page = page(injects, true, 4, List.of());
        java.util.function.BiFunction<ReactorColumn.Input, String, String> read = (in, key) -> ReactorColumn.overview(in, UNITS, t).stream()
                .flatMap(group -> ((Column.Group) group).rows().stream()).filter(Column.Reading.class::isInstance).map(Column.Reading.class::cast).filter(r -> r.key().equals("reactor:" + key)).findFirst().orElseThrow().value();
        var in = input(injects, page, WORN);
        assertEquals(UNITS.temperature(618), read.apply(in, "inlet_temperature"));
        assertEquals(UNITS.temperature(639), read.apply(in, "outlet_temperature"));
        assertEquals("6.0", read.apply(in, "allowed_drop"));
        // 2.6 mol/kg on an oil of 850 kg/m³ at 0.022414 Nm³/mol: 49.5 Nm³ a m³ of oil.
        assertEquals(UNITS.number(2.6 * .022414 * 850), read.apply(in, "hydrogen_use"));
        assertEquals("—", read.apply(new ReactorColumn.Input(page, injects, in.zones(), null), "hydrogen_use"), "no oil sampled: no volume to read it by");
        // A page with no catalyst has no bound; a temperature of 0 K is the page's mark of none, never -273 °C.
        var bare = new FluidView.Reactor(60e5, new double[]{1.2}, new double[2], 0.0, 0.0, new double[4], new double[2], new double[2], 0.0, null, new double[1], null, null,
                List.of(), List.of(), List.of("", ""), new double[2], new double[2], new double[2], new double[2], new double[2], new double[2], new double[1],
                new double[2], Double.NaN, 0.0, null, null, false, new double[]{-1});
        var none = new ReactorColumn.Input(bare, injects, List.of(new ReactorColumn.Zone(0, 0, null, null, -1), new ReactorColumn.Zone(0, 0, null, null, -1)), null);
        assertEquals(t.get("reactor.no_bound"), read.apply(none, "allowed_drop"));
        for (var key : List.of("inlet_temperature", "outlet_temperature", "average")) assertEquals("—", read.apply(none, key), key);
        for (var group : ReactorColumn.overview(none, UNITS, t))
            for (var row : ((Column.Group) group).rows()) if (row instanceof Column.Reading r) assertFalse(r.value().contains("273"), r.label() + " " + r.value());
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** A valve a controller holds shows the controller's set, on both pages, says who holds it, and is typed by nobody; the others are. */
    @Test
    void aValveAControllerHoldsIsReadOnly() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{true, true};
        var in = input(injects, held(page(injects, true, 6, List.of()), -1, 2.5), WORN);
        assertNull(in.held(0));
        assertEquals(2.5, in.held(1));
        assertArrayEquals(new int[]{1, 2}, in.valves(), "a held valve keeps its number");
        var controls = ReactorColumn.controls(in, true, UNITS, t);
        assertEquals(List.of(ReactorColumn.OUTLET_SET, ReactorColumn.VALVE_SET + 1), typed(controls), "the held valve has no entry");
        var set = (Column.Reading) ((Column.Group) controls.get(2)).rows().getFirst();
        assertEquals(UNITS.flow(2.5), set.value(), "the controller's set, not the stored one");
        assertTrue(set.hint().endsWith(t.get("reactor.held")), "its hover says a controller holds it");
        var overview = ((Column.Group) ReactorColumn.overview(in, UNITS, t).getLast()).rows();
        assertEquals(UNITS.flow(2.5), ((Column.Reading) overview.get(4)).value());
        assertTrue(((Column.Reading) overview.get(4)).hint().endsWith(t.get("reactor.held")));
        // A plan of 0 holds the valve shut.
        assertEquals(0.0, input(injects, held(page(injects, true, 6, List.of()), 0, -1), WORN).held(0));
        // The held and the free valves' boxes stand in one line at every width.
        for (int width = 300; width <= 790; width += 7)
            DeviceColumnTest.assertInLine(Column.place(ReactorColumn.controls(in, true, UNITS, t), 0, 0, ReactorColumn.pages(width, 254).door().w(), M, Column.Metrics.COMPACT), "held at " + width);
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void aReadingNotYetPublishedShowsADash() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{true};
        for (var group : ReactorColumn.overview(input(injects, page(injects, false, 4, List.of()), null), UNITS, t))
            for (var row : ((Column.Group) group).rows())
                if (row instanceof Column.Reading r && !r.key().contains("valve_set"))
                    assertEquals(r.key().equals("reactor:allowed_drop") ? t.get("reactor.no_bound") : "—", r.value(), r.label());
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
                var other = input(injects, page(injects, true, 12, List.of("HYDROGEN_SHORT")), new ReactorColumn.State(.2, .5, .7, .4, .3));
                var waiting = input(injects, page(injects, false, 12, List.of()), null);
                var none = input(injects, null, null);
                record Page(String name, IntFunction<Rect> pane, java.util.function.Function<ReactorColumn.Input, List<Column.Row>> rows) {}
                var pages = List.of(
                        new Page("overview", w -> ReactorColumn.layout(w, 254).readings(), in -> VesselOverview.alignedUnits(ReactorColumn.overview(in, UNITS, t))),
                        new Page("controls", w -> ReactorColumn.pages(w, 254).door(), in -> ReactorColumn.controls(in, edit, UNITS, t)),
                        new Page("catalyst", w -> ReactorColumn.pages(w, 254).door(), in -> ReactorColumn.catalyst(in, edit, UNITS, t)));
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

    /** The Controls page: the outlet set, then each valve's flow set: typed by an editor, a reader's the same rows as meters. */
    @Test
    void theControlsPagesSetsAreTypedByAnEditorAndReadByAReader() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{false, true};
        var in = input(injects, page(injects, true, 6, List.of()), null);
        assertEquals(List.of(ReactorColumn.OUTLET_SET, ReactorColumn.VALVE_SET + 2), typed(ReactorColumn.controls(in, true, UNITS, t)));
        var read = ReactorColumn.controls(in, false, UNITS, t);
        assertEquals(List.of(), typed(read), "a reader types nothing");
        assertEquals("60.0", ((Column.Reading) ((Column.Group) read.getFirst()).rows().getFirst()).value(), "the outlet set as stored, bar");
        assertEquals(UNITS.flow(1.2), ((Column.Reading) ((Column.Group) read.get(1)).rows().getFirst()).value(), "the valve's set as stored");
        assertEquals(t.get("device_group.reactor_valve", "FV-2", 2), ((Column.Group) read.get(1)).title(), "FV-2 is under zone 2");
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** The keys of the entries of {@code rows}, in order. */
    private static List<String> typed(List<Column.Row> rows) {
        return rows.stream().flatMap(row -> ((Column.Group) row).rows().stream()).filter(Column.Field.class::isInstance).map(f -> ((Column.Field) f).key()).toList();
    }

    /** The Catalyst page: its loading key first (an editor's), then a group a zone: its mass, its design, one bar set; a refusal last. */
    @Test
    void theCatalystPageLeadsWithItsLoadingKeyAndShowsOneBarSetAZone() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{true, true};
        var worn = ReactorColumn.catalyst(input(injects, page(injects, true, 6, List.of()), WORN), true, UNITS, t);
        var key = ((Column.Buttons) worn.getFirst()).buttons().getFirst();
        assertEquals(ReactorColumn.OPEN_LOADING, key.key());
        assertTrue(key.active(), "an editor may open the loading menu");
        assertFalse(((Column.Buttons) ReactorColumn.catalyst(input(injects, null, null), false, UNITS, t).getFirst()).buttons().getFirst().active(), "a reader may not");
        assertEquals(1 + 3 + 1, worn.size(), "the key, a group a zone, the refusal last");
        assertEquals(t.get("reactor.running"), ((Column.Paragraph) worn.getLast()).text(), "that the menu moves nothing while it runs is the column's last row");
        var zone = ((Column.Group) worn.get(1)).rows();
        assertEquals(t.get("device_group.reactor_zone", 1), ((Column.Group) worn.get(1)).title());
        assertEquals(List.of("reactor:catalyst_1", "reactor:capacity_1", "reactor:coke_1"), zone.stream().filter(Column.Reading.class::isInstance).map(r -> ((Column.Reading) r).key()).toList());
        assertEquals("NiMo trilobe", ((Column.Paragraph) zone.get(2)).text());
        var gauges = zone.stream().filter(Column.Gauge.class::isInstance).map(Column.Gauge.class::cast).toList();
        assertEquals(4, gauges.size(), "one bar set a zone: activity, sulfided, metals, sintered");
        assertEquals(.91, gauges.getFirst().share(), 1e-12);
        // Unknown state (a view that carries none): dashes on empty bars; an empty zone says so.
        var unknown = ReactorColumn.catalyst(input(injects, page(injects, true, 6, List.of()), null), true, UNITS, t);
        for (var g : ((Column.Group) unknown.get(1)).rows())
            if (g instanceof Column.Gauge gauge) {
                assertEquals("—", gauge.value());
                assertEquals(0.0, gauge.share());
            }
        assertEquals("—", ((Column.Paragraph) ((Column.Group) unknown.get(1)).rows().get(2)).text(), "a design the view does not name");
        var empty = ReactorColumn.catalyst(input(injects, null, null), true, UNITS, t);
        assertEquals(t.get("reactor.empty"), ((Column.Paragraph) ((Column.Group) empty.get(1)).rows().get(2)).text());
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void theStatusSaysTheConditionsInWords() {
        var t = new HeatControlColumnTest.Recording();
        var injects = new boolean[]{true};
        var short_ = page(injects, true, 2, List.of("HYDROGEN_SHORT", "QUENCH_SHORT"));
        assertEquals(t.get("status.hydrogen_short") + " · " + t.get("reactor_condition.quench_short"), ReactorColumn.status(short_, "RUNNING", t));
        assertNull(ReactorColumn.status(page(injects, true, 2, List.of()), "RUNNING", t), "no condition: the engine's words");
        assertNull(ReactorColumn.status(short_, "HELD: the island waits", t), "a hold first");
        assertNull(ReactorColumn.status(page(injects, false, 2, List.of()), "WAITING: the unit's first cycle", t));
        assertNull(ReactorColumn.status(null, "RUNNING", t));
        // Every condition a cycle can raise has its words.
        var every = new ArrayList<String>();
        for (var condition : com.wormzjl.icheme.science.reactor.BedCycle.Condition.values()) {
            every.add(condition.name());
            assertNotNull(ReactorColumn.status(page(injects, true, 2, List.of(condition.name())), "RUNNING", t), condition.name());
        }
        // So has everything its table notes, with no condition beside it.
        for (var notice : com.wormzjl.icheme.science.reactor.BedTable.Notice.values()) {
            every.add(notice.name());
            assertNotNull(ReactorColumn.status(noted(page(injects, true, 2, List.of()), List.of(notice.name())), "RUNNING", t), notice.name());
        }
        assertEquals(java.util.Set.copyOf(every), java.util.Set.copyOf(ReactorColumn.GRAVEST), "each has its place");
        assertEquals(every.size(), ReactorColumn.GRAVEST.size(), "once");
        // The five alarms show by their own lines; the gravest leads whichever list it came in.
        for (var alarm : com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.REACTOR)
            assertEquals(t.get("status." + alarm.name().toLowerCase(Locale.ROOT)), ReactorColumn.status(noted(page(injects, true, 2, List.of()), List.of(alarm.name())), "RUNNING", t));
        var both = noted(page(injects, true, 2, List.of("HYDROGEN_SHORT")), List.of("LOW_WETTING", "PRESSURE_DROP_HIGH", "EXCURSION"));
        assertEquals(String.join(" · ", t.get("status.excursion"), t.get("status.pressure_drop_high"), t.get("status.hydrogen_short"), t.get("reactor_condition.low_wetting")),
                ReactorColumn.status(both, "RUNNING", t));
        assertNull(ReactorColumn.status(both, "HELD: the island waits", t), "a hold first");
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /** Option B's panes: the schematic glass takes up to 150 px from the right glass, which keeps the width its numbers need; the panes stay in the screen. */
    @Test
    void theOverviewWidensItsSchematicGlassFromTheRightGlass() {
        var design = ReactorColumn.layout(464, 254);
        var boiler = VesselOverview.boiler(464, 254);
        assertFalse(design.compact(), "the design size keeps three panes");
        assertEquals(VesselOverview.COMPOSITION_LEAST, design.composition().w(), "the right glass gives what it can spare");
        assertTrue(design.figure().w() > boiler.figure().w());
        assertEquals(ReactorColumn.FIGURE_WIDTH, ReactorColumn.layout(490, 254).figure().w(), "whole in a slightly wider window");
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
        // What stands in place of the profile stays inside the glass, however long and however small the glass.
        for (var glass : List.of(area, new Rect(10, 10, ReactorElevation.STRIP + 45, 75)))
            for (var words : List.of("No data", "The thermowells read while the reactor takes in feed.")) {
                var texts = new java.util.ArrayList<Rect>();
                ReactorFigure.draw(new com.wormzjl.icheme.client.gui.common.kit.Canvas() {
                    @Override public com.wormzjl.icheme.client.gui.common.kit.Measure measure() {
                        return M;
                    }

                    @Override public void fill(int x0, int y0, int x1, int y1, int argb) {
                    }

                    @Override public void text(String text, int x, int at, int argb) {
                        texts.add(new Rect(x, at, M.width(text), 9));
                    }

                    @Override public void text(String text, float x, float at, float scale, int argb) {
                    }

                    @Override public void clip(Rect box) {
                    }

                    @Override public void unclip() {
                    }
                }, ReactorFigure.layout(glass, new ReactorFigure.Input(spec, new int[]{0, 1, 1}, tags, none, "°C", tips, zoneTips, words), M));
                assertFalse(texts.isEmpty());
                for (var place : texts) assertTrue(place.bottom() <= glass.bottom(), words + " " + place + " past " + glass);
            }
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
