package com.wormzjl.icheme.client.gui.common;

import com.google.gson.JsonParser;
import com.wormzjl.icheme.client.PortColours;
import com.wormzjl.icheme.client.gui.common.OperationReadouts.Group;
import com.wormzjl.icheme.client.gui.common.OperationReadouts.Page;
import com.wormzjl.icheme.client.gui.common.OperationReadouts.StreamKey;
import com.wormzjl.icheme.client.gui.common.kit.Canvas;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.RotarySwitch;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.client.gui.common.kit.Skin;
import com.wormzjl.icheme.client.gui.flowsheet.SheetClipboard;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.equipment.ColumnComponents;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.material.SolidMaterialCatalog.SolidMaterial;
import com.wormzjl.icheme.science.plant.column.ColumnStatus;
import com.wormzjl.icheme.science.plant.column.Condition;
import com.wormzjl.icheme.science.plant.column.DriftBands;
import com.wormzjl.icheme.science.plant.column.OperationView;
import com.wormzjl.icheme.science.plant.column.OperationView.Duty;
import com.wormzjl.icheme.science.plant.column.OperationView.DutyKind;
import com.wormzjl.icheme.science.plant.column.OperationView.Composition;
import com.wormzjl.icheme.science.plant.column.OperationView.CompositionKind;
import com.wormzjl.icheme.science.plant.column.OperationView.FluidPhase;
import com.wormzjl.icheme.science.plant.column.OperationView.Fraction;
import com.wormzjl.icheme.science.plant.column.OperationView.PhaseShare;
import com.wormzjl.icheme.science.plant.column.OperationView.ReadingSource;
import com.wormzjl.icheme.science.plant.column.OperationView.Phase;
import com.wormzjl.icheme.science.plant.column.OperationView.Stream;
import com.wormzjl.icheme.science.plant.column.OperationView.StreamState;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.Setpoints;
import com.wormzjl.icheme.science.plant.column.SplitTable.PortIndex;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The placed column's shared settings, separate readouts, and exact SI command drafts. */
public class OperationColumnTest {
    private static final Measure M = Measure.fixed(6);
    private static final int[] HEIGHTS = {224, 254, 344, 524};
    private static final List<OperationColumn.Units> UNITS = List.of(new OperationColumn.Units(TemperatureUnit.CELSIUS, PressureUnit.BAR, FlowRateUnit.PER_HOUR),
            new OperationColumn.Units(TemperatureUnit.KELVIN, PressureUnit.PASCAL, FlowRateUnit.PER_MINUTE),
            new OperationColumn.Units(TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, FlowRateUnit.PER_SECOND, true));

    /** An absorber (batch 2026-12-25-amine-absorption) has its solvent's flow alone, in kilograms on the time key whatever the basis. */
    @Test
    void anAbsorberSetsItsSolventAlone() {
        var s = Setpoints.absorber(265, 1.35);
        assertEquals(List.of("Gas", "Feed"), List.of(OperationColumn.ports(running(s, Phase.RUNNING), UNITS.get(0), new HeatControlColumnTest.Recording("gui.icheme.")).get(1)[0],
                OperationColumn.ports(running(setpoints(0, 0, 0, true), Phase.RUNNING), UNITS.get(0), new HeatControlColumnTest.Recording("gui.icheme.")).get(1)[0]));
        assertEquals(List.of("solvent"), OperationColumn.fields(s));
        assertEquals("4860.00", OperationColumn.values(s, UNITS.get(0)).get("solvent"));
        assertEquals("kg/h", OperationColumn.unit("solvent", UNITS.get(0)));
        assertEquals("81.00", OperationColumn.values(s, UNITS.get(1)).get("solvent"));
        assertEquals(List.of(1.35), OperationColumn.parse(s, OperationColumn.values(s, UNITS.get(0)), UNITS.get(0)), "an unedited entry sends what it holds");
        assertEquals(1.5, OperationColumn.parse(s, java.util.Map.of("solvent", "90"), UNITS.get(1)).getFirst(), 1e-12);
        assertEquals(List.of(1.5), OperationColumn.payload(s, java.util.Map.of("solvent", OperationColumn.Draft.edit("solvent", "1.5", UNITS.get(2)))));
    }

    /** A design's set points: {@code steam} inlets, {@code draws}, {@code pumparounds}, a reboiler where {@code reboiler}. */
    public static Setpoints setpoints(int steam, int draws, int pumparounds, boolean reboiler) {
        double[] s = new double[steam], d = new double[draws], p = new double[pumparounds];
        java.util.Arrays.fill(s, .05);
        java.util.Arrays.fill(d, .155);
        java.util.Arrays.fill(p, -63000);
        return new Setpoints(33.3, 28.7, 318.15, 2.5, reboiler ? 41000 : 0, s, d, p);
    }

    /** A running column on {@code s}: every port, every duty, limited by its condenser, a solve in flight. */
    public static OperationView running(Setpoints s, Phase phase) {
        var streams = new ArrayList<Stream>();
        streams.add(new Stream(Port.FEED, 0, 26.7, 2.25, s.feedRate(), 2.75, 613.15, 240000, .35));
        for (int j = 0; j < s.steamPerFeed().length; j++) {
            double target = s.steamPerFeed()[j] * s.feedRate();
            streams.add(new Stream(Port.STEAM, j, 1.4, 1.4 * .018015, target, target * .018015, 673.15, 350000, .3));
        }
        streams.add(new Stream(Port.OFF_GAS, 0, .5, .021, .8, Double.NaN, 318.15, 130000, .48));
        streams.add(new Stream(Port.SOUR_WATER, 0, 1.5, .027, Double.NaN, Double.NaN, 318.15, 130000, .4));
        streams.add(new Stream(Port.DISTILLATE, 0, 7.5, .78, 8.25, .88, 318.15, 130000, .51));
        for (int j = 0; j < s.drawsPerFeed().length; j++) {
            streams.add(new Stream(Port.DRAW, j, 4.4, .65, s.drawsPerFeed()[j] * s.feedRate(), .72, 463.15, 162000, .55));
        }
        streams.add(new Stream(Port.BOTTOMS, 0, 10.8, 1.5, 12.5, 1.8, 604.15, 195000, 1.2));
        var duties = new ArrayList<Duty>();
        duties.add(new Duty(DutyKind.CONDENSER, 0, -7.32e6, -8.51e6));
        if (s.reboilerPerFeed() != 0) duties.add(new Duty(DutyKind.REBOILER, 0, 1.2e6, 1.4e6));
        for (int j = 0; j < s.pumparoundsPerFeed().length; j++) duties.add(new Duty(DutyKind.PUMPAROUND, j, -1.81e6, -2.1e6));
        // The condenser binds at 86 %, rule A holds the steam, and the last solve was refused.
        var conditions = List.of(new Condition.Active(Condition.COOLING_SHORT, .86), new Condition.Active(Condition.STEAM_SHORT, .9, 0, Condition.RULE_A),
                new Condition.Active(Condition.SOLVE_REFUSED, "the composition solve failed (test), the table of 30 s ago kept"));
        return new OperationView(phase, conditions, .86, DriftBands.Trigger.COMPOSITION, "LIMITED: condenser, 86 %", true, true, s, null, streams, duties,
                new OperationView.Solve(DriftBands.Trigger.ENTHALPY, OperationView.Solve.Route.WARM, 4321), OperationView.Trays.NONE, WEAR);
    }

    /** A running column's trays and wall (WP8): fouled to 0.35 (86 % of their capacity), 72 % of the wall left at 0.42 mm/y. */
    static final OperationView.Wear WEAR = new OperationView.Wear(.35, .72, .42, com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL);

    /** A column on {@code s} that ran and stands (WP8): its unit's trays fouled whole, a weeping stainless steel wall. */
    public static OperationView stopped(Setpoints s) {
        return stopped(s, new OperationView.Wear(1, .07, 0, com.wormzjl.icheme.science.integrity.Metallurgy.STAINLESS_STEEL));
    }

    /** {@link #stopped(Setpoints)} with its unit's trays and wall at {@code wear}. */
    public static OperationView stopped(Setpoints s, OperationView.Wear wear) {
        return new OperationView(Phase.STOPPED, List.of(new Condition.Active(Condition.TRAYS_FOULED, .6, -1, "trays fouled: 60 % of their clean capacity left"),
                new Condition.Active(Condition.WEEPING, .93, -1, "weeping: 93 % of the corrosion allowance used")), 0, null, "STOPPED", false, true, s, null, List.of(), List.of(), null,
                OperationView.Trays.NONE, wear);
    }

    /**
     * A column on {@code s} past flood with every condition but the trip listed (W7): flooding binds at 80 %, a high load on tray 28, the
     * applied set points refused (the accepted ones: twice the steam and draws, half the pumparound heat), the trays known.
     */
    public static OperationView loaded(Setpoints s) {
        var base = running(s, Phase.LIMITED);
        var conditions = new ArrayList<Condition.Active>();
        // Every condition but the trips, which would make the phase UPSET.
        for (var c : Condition.values())
            if (c.rank != Condition.Rank.TRIP) conditions.add(switch (c) {
                case FLOODING -> new Condition.Active(c, .8, 27, "");
                case HIGH_LOAD -> new Condition.Active(c, 1, 27, "tray 28 at 100 % of flood");
                case ADVISORY -> new Condition.Active(c, "Warning: water carry-over at tray 8");
                case SETPOINT_REFUSED -> new Condition.Active(c, "the setpoint solve failed (no convergence), the table of 5 s ago kept");
                case PRODUCT_FULL -> new Condition.Active(c, .95, 1, "", new PortIndex(Port.SOUR_WATER, 0));
                case STEAM_SHORT, PUMPAROUND_SHORT, NO_POWER, UNMETERED -> new Condition.Active(c, .95, 1, "");
                default -> new Condition.Active(c, c.rank == Condition.Rank.LIMIT ? .9 : 0);
            });
        double[] steam = s.steamPerFeed().clone(), draws = s.drawsPerFeed().clone(), pa = s.pumparoundsPerFeed().clone();
        for (int j = 0; j < steam.length; j++) steam[j] *= 2;
        for (int j = 0; j < draws.length; j++) draws[j] *= 2;
        for (int j = 0; j < pa.length; j++) pa[j] /= 2;
        var accepted = new Setpoints(s.designFeedRate(), s.feedRate(), s.condenserTemperature(), s.refluxRatio(), s.reboilerPerFeed() * 2, steam, draws, pa);
        return new OperationView(Phase.LIMITED, conditions, .8, null, "LIMITED: flooding, 80 %", true, true, s, accepted, base.streams(), base.duties(), base.solve(),
                new OperationView.Trays(18_400, 1.25, 21_300, .87, 28, 12), base.wear());
    }

    /** The designs drawn: the smallest, the usual crude column, the largest the calculator builds. */
    static List<Setpoints> designs() {
        return List.of(setpoints(0, 0, 0, true), setpoints(1, 2, 2, false), setpoints(2, 4, 4, true));
    }

    /** Every case: each design running, stopped, never run (a reader), each phase, a command pending. */
    static List<OperationColumn.Input> inputs() {
        var out = new ArrayList<OperationColumn.Input>();
        for (var s : designs())
            for (var u : UNITS) {
                for (var phase : Phase.values()) out.add(new OperationColumn.Input(running(s, phase), false, u));
                out.add(new OperationColumn.Input(running(s, Phase.RUNNING), true, u));
                out.add(new OperationColumn.Input(OperationView.idle(Phase.STOPPED, "STOPPED", s), false, u));
                out.add(new OperationColumn.Input(OperationView.idle(Phase.STOPPED, "STOPPED", s, true), false, u));
                out.add(new OperationColumn.Input(loaded(s), false, u));
                out.add(new OperationColumn.Input(stopped(s), false, u));
                out.add(new OperationColumn.Input(OperationView.idle(Phase.NOT_READY, "a vacuum column cannot run yet", s), false, u));
                // Brief 17: every set point a controller may hold, held at its saved value, for an editor and a reader.
                out.add(new OperationColumn.Input(running(s, Phase.RUNNING).withHeld(heldAtSaved(s)), false, u));
                out.add(new OperationColumn.Input(OperationView.idle(Phase.NOT_READY, "a vacuum column cannot run yet", s).withHeld(heldAtSaved(s)), false, u));

            }
        return out;
    }

    @Test
    void everyTextTheTabNamesHasItsEnglishLine() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (var in : inputs()) {
            OperationColumn.rows(in, t);
            OperationColumn.status(in.view(), t);
            for (var page : Page.values()) OperationReadouts.layout(page, in.view(), in.units(), t, 260, M);
        }
        for (var phase : Phase.values()) {
            var conditions = Arrays.stream(Condition.values()).map(c -> new Condition.Active(c, .5, 0, "")).toList();
            var view = new OperationView(phase, conditions, .5, null, "", true, true,
                    designs().getFirst(), null, List.of(), List.of(), null);
            for (var page : Page.values()) OperationReadouts.layout(page, view, UNITS.getFirst(), t, 260, M);
        }
        for (var limit : Condition.values()) {
            if (limit.rank == Condition.Rank.LIMIT) {
                var view = new OperationView(Phase.LIMITED, List.of(new Condition.Active(limit, .5)), .5,
                        null, "", true, true, designs().getFirst(), null, List.of(), List.of(), null);
                OperationColumn.status(view, t);
            }
        }
        for (var trigger : DriftBands.Trigger.values()) OperationColumn.trigger(trigger, t);
        for (var material : com.wormzjl.icheme.science.integrity.Metallurgy.values()) {
            var view = stopped(designs().getFirst(), new OperationView.Wear(.4, .07, 12.34, material));
            OperationReadouts.layout(Page.INTEGRITY, view, UNITS.getFirst(), t, 260, M);
        }
        OperationReadouts.tabs(OperationColumn.layout(304, 224), Page.BASIC_INFO, false, t, M);
        OperationColumn.footerButtons(true, t);
        for (String key : List.of("group.control", "group.control.hint", "off", "on", "hint.invalid")) {
            t.get(OperationColumn.KEY + key);
        }
        t.get("assembly.operation");
        assertEquals(Set.of(), t.missing);
        assertTrue(t.asked.size() > 60, "the cases ask for the readouts' texts");
    }

    private static void assertSettingsFit(List<Column.Row> rows, Rect area) {
        var column = Column.place(rows, area.x(), area.y(), area.w(), M, Column.Metrics.COMPACT);
        assertEquals(1, rows.size(), "one setpoint group");
        assertEquals(1, column.rows().getFirst().texts().size(), "the group plate is one line");
        var slots = column.slots();
        int boxX = slots.values().iterator().next().x();
        var fields = ((Column.Group) rows.getFirst()).rows();
        for (int i = 0; i < fields.size(); i++) {
            var row = column.rows().get(i + 1);
            assertTrue(row.rect().inside(column.bounds()));
            // A controller's line under an entry (brief 17): its text inside its row, no box of its own.
            if (fields.get(i) instanceof Column.Paragraph) {
                for (var text : row.texts()) assertTrue(M.width(text) <= row.rect().w(), "text outside row: " + text);
                continue;
            }
            var box = row.slots().values().iterator().next();
            assertTrue(box.inside(row.rect()));
            assertEquals(Column.BOX, box.w());
            assertEquals(boxX, box.x(), "the values line up down the panel");
            String expectedUnit = fields.get(i) instanceof Column.Field field ? field.unit() : ((Column.Reading) fields.get(i)).unit();
            assertEquals(expectedUnit, row.texts().getLast(), "the unit stays after the value");
            assertTrue(M.width(expectedUnit) <= row.rect().right() - box.right() - 3);
            for (var text : row.texts()) assertTrue(M.width(text) <= row.rect().w(), "text outside row: " + text);
        }
    }

    @Test
    void theSettingsTheSelectorAndTheReadoutTabsFitAtEveryImageWidth() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var samples = inputs().stream().map(in -> OperationColumn.rows(in, t)).distinct().toList();
        for (int width = 304; width <= 760; width += 7) {
            for (int height : HEIGHTS) {
                var frame = new Rect(0, 0, width, height);
                var layout = OperationColumn.layout(width, height);
                var selector = layout.selector();
                assertEquals(RotarySwitch.WIDTH, selector.w());
                assertEquals(RotarySwitch.HEIGHT, selector.h());
                assertTrue(layout.control().inside(frame));
                assertTrue(selector.inside(layout.control()));
                assertTrue(layout.settings().inside(frame));
                assertTrue(layout.glass().inside(frame));
                assertTrue(layout.navigation().inside(frame));
                assertFalse(layout.control().overlaps(layout.glass()));
                assertFalse(layout.control().overlaps(layout.navigation()));
                assertFalse(layout.navigation().overlaps(layout.glass()));
                if (!layout.compact()) {
                    assertFalse(layout.settings().overlaps(layout.glass()));
                    assertTrue(layout.control().bottom() <= layout.settings().y());
                }
                for (var page : Page.values()) {
                    var tabs = OperationReadouts.tabs(layout, page, false, t, M);
                    assertEquals(layout.compact() ? 6 : 5, tabs.size());
                    assertEquals("readout:" + page.name().toLowerCase(java.util.Locale.ROOT),
                            tabs.stream().filter(tab -> tab.button().latched()).map(tab -> tab.button().key()).findFirst().orElseThrow());
                    assertEquals(1, tabs.stream().filter(tab -> tab.button().latched()).count());
                    for (int i = 0; i < tabs.size(); i++) {
                        var tab = tabs.get(i);
                        assertTrue(tab.slot().inside(layout.navigation()));
                        assertTrue(tab.slot().w() >= 40);
                        assertTrue(M.width(tab.button().text()) + 6 <= tab.slot().w());
                        assertNotNull(tab.button().hint());
                        assertNotEquals(tab.button().latched(), tab.button().active());
                        for (int j = 0; j < i; j++) assertFalse(tab.slot().overlaps(tabs.get(j).slot()));
                    }
                }
                if (layout.compact()) {
                    var settings = OperationReadouts.tabs(layout, Page.BASIC_INFO, true, t, M);
                    assertEquals("settings", settings.getLast().button().key());
                    assertEquals(List.of("settings"), settings.stream().filter(tab -> tab.button().latched()).map(tab -> tab.button().key()).toList());
                }
                if (height == HEIGHTS[0]) for (var rows : samples) {
                    var area = layout.settings();
                    assertSettingsFit(rows, area);
                    assertSettingsFit(rows, new Rect(area.x(), area.y(), area.w() - ScrollView.BAR - 4, area.h()));
                }
                var footer = FluidGuiLayout.footer(width);
                var actions = OperationColumn.footerButtons(true, t);
                assertEquals(6, footer.size(), "two actions and four display keys");
                assertEquals(List.of("close", "apply"), actions.stream().map(Column.Button::key).toList());
                for (int i = 0; i < actions.size(); i++) assertTrue(M.width(actions.get(i).text()) + 6 <= footer.get(i).width());
            }
        }
        assertTrue(OperationColumn.layout(304, 224).compact());
        assertFalse(OperationColumn.layout(464, 254).compact());
    }

    @Test
    void everyReadoutDrawsInsideItsGlassAndScrollsWhenItNeedsRoom() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var view = loaded(designs().getLast());
        for (var size : List.of(new Rect(0, 0, 304, 224), new Rect(0, 0, 464, 254), new Rect(0, 0, 624, 344))) {
            var glass = OperationColumn.layout(size.w(), size.h()).glass();
            int width = glass.w() - 12 - ScrollView.BAR - 2;
            var box = new Rect(glass.x() + 6, glass.y() + 6, width, glass.h() - 13);
            for (var page : Page.values()) {
                var reading = OperationReadouts.layout(page, view, UNITS.getFirst(), t, width, M);
                var content = new Rect(box.x(), box.y(), width, reading.height());
                var painted = new Painted(content);
                reading.draw(painted, content, 0, M);
                assertFalse(painted.words.isEmpty());
                var scroll = new ScrollView();
                scroll.layout(box, box.right(), reading.height());
                assertEquals(Math.max(0, reading.height() - box.h()), scroll.max());
                if (size.w() == 304 && page == Page.BASIC_INFO) assertTrue(scroll.max() > 0);
            }
        }
    }

    private static Column.Group settings(OperationColumn.Input in, HeatControlColumn.Texts t) {
        return (Column.Group) OperationColumn.rows(in, t).getFirst();
    }

    /** Every set point a controller may hold (brief 17), held at its saved value, by entry key, SI. */
    static Map<String, Double> heldAtSaved(Setpoints s) {
        var out = new java.util.HashMap<String, Double>();
        out.put("condenser", s.condenserTemperature());
        out.put("reflux", s.refluxRatio());
        if (s.reboilerPerFeed() != 0) out.put("reboiler", s.reboilerPerFeed());
        for (int j = 0; j < s.steamPerFeed().length; j++) out.put("steam:" + j, s.steamPerFeed()[j]);
        for (int j = 0; j < s.drawsPerFeed().length; j++) out.put("draw:" + j, s.drawsPerFeed()[j]);
        for (int j = 0; j < s.pumparoundsPerFeed().length; j++) out.put("pumparound:" + j, s.pumparoundsPerFeed()[j]);
        return out;
    }

    /**
     * Brief 17, step 6: a plan in force shows "Controller: <value> <unit>" under its entry, whatever its value (here the
     * saved one); no plan shows none; the entries' boxes stay in line either way.
     */
    @Test
    void aHeldSetPointShowsItsLineEvenAtTheSavedValueAndNoPlanShowsNone() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var u = UNITS.getFirst();
        var s = designs().get(1);
        var free = new OperationColumn.Input(running(s, Phase.RUNNING), false, u);
        assertTrue(settings(free, t).rows().stream().noneMatch(Column.Paragraph.class::isInstance), "no plan: no line");
        double draw = s.drawsPerFeed()[1] + .0125;
        var held = new OperationColumn.Input(running(s, Phase.RUNNING).withHeld(Map.of("reflux", s.refluxRatio(), "draw:1", draw)), false, u);
        var rows = settings(held, t).rows();
        assertEquals(List.of("feed", "condenser", "reflux", "line", "steam:0", "draw:0", "draw:1", "line", "pumparound:0", "pumparound:1"),
                rows.stream().map(r -> r instanceof Column.Field f ? f.key() : r instanceof Column.Paragraph ? "line" : "?").toList());
        var reflux = (Column.Paragraph) rows.get(3);
        assertEquals("Controller: " + OperationColumn.values(s, u).get("reflux") + " mol/mol", reflux.text(), "held at the saved value, the line stands");
        assertEquals(Palette.ACCENT, reflux.colour());
        assertNotNull(reflux.hint());
        assertEquals("Controller: " + OperationColumn.values(s.withDrawPerFeed(1, draw), u).get("draw:1") + " mol/mol", ((Column.Paragraph) rows.get(7)).text(),
                "the value in force, in the client's units");
        var reader = new OperationColumn.Input(OperationView.idle(Phase.NOT_READY, "a vacuum column cannot run yet", s).withHeld(Map.of("reflux", s.refluxRatio())), false, u);
        assertInstanceOf(Column.Paragraph.class, settings(reader, t).rows().get(3), "a reader sees the line under the meter too");
        // The boxes in line with and without the lines, at every settings width the page takes (this page's own fit check:
        // its units stand in the row's room after the box, wider than a device column's UNIT, so assertInLine does not apply).
        for (var in : List.of(free, held, reader))
            for (int width = 304; width <= 760; width += 7) {
                var area = OperationColumn.layout(width, HEIGHTS[0]).settings();
                assertSettingsFit(OperationColumn.rows(in, t), area);
                assertSettingsFit(OperationColumn.rows(in, t), new Rect(area.x(), area.y(), area.w() - ScrollView.BAR - 4, area.h()));
            }
    }

    @Test
    void theSharedSettingsHaveOneGroupAndApplyFollowsTheColumn() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var u = UNITS.getFirst();
        var s = designs().get(1);
        var view = running(s, Phase.RUNNING);
        var editor = new OperationColumn.Input(view, false, u);
        var entries = settings(editor, t).rows().stream().map(r -> (Column.Field) r).toList();
        assertEquals(List.of("feed", "condenser", "reflux", "steam:0", "draw:0", "draw:1", "pumparound:0", "pumparound:1"),
                entries.stream().map(Column.Field::key).toList(), "no reboiler entry where the design has none");
        assertEquals(List.of("kmol/h", "°C", "mol/mol", "mol/mol", "mol/mol", "mol/mol", "kJ/mol", "kJ/mol"),
                entries.stream().map(Column.Field::unit).toList());
        assertTrue(OperationColumn.applies(editor, Map.of()));
        assertFalse(OperationColumn.applies(editor, Map.of("reflux", "-")));
        assertTrue(OperationColumn.applies(new OperationColumn.Input(view, true, u), Map.of()));

        var idle = new OperationColumn.Input(OperationView.idle(Phase.STOPPED, "STOPPED", s, true), false, u);
        assertTrue(settings(idle, t).rows().stream().allMatch(Column.Field.class::isInstance));
        assertTrue(OperationColumn.applies(idle, Map.of()));
        var vacuum = new OperationColumn.Input(OperationView.idle(Phase.NOT_READY, "a vacuum column cannot run yet", s, false), false, u);
        assertTrue(settings(vacuum, t).rows().stream().allMatch(Column.Reading.class::isInstance));
        assertFalse(OperationColumn.applies(vacuum, Map.of()));
    }

    /** A column that returns all of its condensate: its door has no reflux ratio, and Apply sends the one it holds. */
    @Test
    void aReturnedCondensateShowsNoRefluxRatio() {
        var s = setpoints(0, 0, 0, true);
        var amine = running(s, Phase.RUNNING).withCondensate(com.wormzjl.icheme.science.equipment.Condensate.RETURNED);
        assertTrue(OperationColumn.shown("reflux", running(s, Phase.RUNNING)));
        assertFalse(OperationColumn.shown("reflux", amine));
        for (var key : List.of("feed", "condenser", "reboiler")) assertTrue(OperationColumn.shown(key, amine), key);
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var rows = ((Column.Group) OperationColumn.rows(new OperationColumn.Input(amine, false, UNITS.getFirst()), t).getFirst()).rows();
        assertEquals(List.of("feed", "condenser", "reboiler"), rows.stream().filter(r -> r instanceof Column.Field).map(r -> ((Column.Field) r).key()).toList());
        assertEquals(s.refluxRatio(), OperationColumn.payload(s, java.util.Map.of()).get(2), 0);
    }

    /** Water trays show what an amine leaves them with, free and bound gas per mole of amine, absorber and regenerator alike; no other column does. */
    @Test
    void anAmineColumnShowsTheLoadingOfItsBottoms() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var bottoms = List.of(new OperationView.Fraction("Water", .88, .70), new OperationView.Fraction("Methyldiethanolamine", .07, .22), new OperationView.Fraction("MethyldiethanolamineHydrogenSulfide", .025, .05),
                new OperationView.Fraction("MethyldiethanolamineCarbonDioxide", .015, .02), new OperationView.Fraction("HydrogenSulfide", .004, .005), new OperationView.Fraction("CarbonDioxide", .001, .001),
                new OperationView.Fraction("Methane", .005, .004));
        String said = "Acid gas in the solvent that leaves, mol per mol of amine";
        for (var s : List.of(Setpoints.absorber(265, 1.35), setpoints(0, 0, 0, true))) {
            var plain = running(s, Phase.RUNNING);
            var amine = composed(plain, List.of(new OperationView.Composition(OperationView.CompositionKind.BOTTOMS, 0, bottoms))).withWater(true);
            var rows = OperationColumn.solvent(amine, t);
            assertEquals(2, rows.size());
            assertArrayEquals(new String[]{"Solvent", ""}, rows.getFirst());
            assertArrayEquals(new String[]{said, "0.409"}, rows.getLast());
            assertTrue(OperationColumn.solvent(plain.withWater(true), t).isEmpty(), "no bottoms yet");
            assertTrue(OperationColumn.solvent(amine.withWater(false), t).isEmpty(), "on oil");
            assertTrue(OperationColumn.solvent(composed(plain, List.of(new OperationView.Composition(OperationView.CompositionKind.BOTTOMS, 0, List.of(new OperationView.Fraction("Water", .99, .98),
                    new OperationView.Fraction("Ammonia", .01, .02))))).withWater(true), t).isEmpty(), "a water without an amine");
            assertTrue(draw(Page.BASIC_INFO, amine, UNITS.getFirst(), t).has("0.409"));
        }
        assertTrue(t.missing.isEmpty(), t.missing::toString);
    }

    private static OperationView composed(OperationView v, List<OperationView.Composition> compositions) {
        return new OperationView(v.phase(), v.conditions(), v.alpha(), v.resolving(), v.engine(), v.running(), v.editable(), v.setpoints(), v.accepted(), v.streams(), v.duties(),
                v.solve(), v.trays(), v.wear(), compositions, v.airCondenser(), v.ejector(), v.sourPh(), v.bottom(), v.contents(), v.held(), v.condensate(), v.water());
    }

    @Test
    void applyingUnchangedRoundedTextPreservesExactSiAcrossAllUnits() {
        for (var s : designs()) {
            var expected = new ArrayList<>(List.of(s.feedRate(), s.condenserTemperature(), s.refluxRatio(), s.reboilerPerFeed()));
            for (double v : s.steamPerFeed()) expected.add(v);
            for (double v : s.drawsPerFeed()) expected.add(v);
            for (double v : s.pumparoundsPerFeed()) expected.add(v);
            assertEquals(expected, OperationColumn.payload(s, Map.of()));
            for (var u : UNITS) {
                assertEquals(expected, OperationColumn.parse(s, OperationColumn.values(s, u), u), "unchanged rounded text in " + u);
                assertEquals(u.time().perSecond(1000), OperationColumn.parse(s, Map.of("feed", "1"), u).getFirst(), 1e-12);
            }
        }
        assertNull(OperationColumn.parse(designs().get(1), Map.of("draw:1", ""), UNITS.getFirst()), "an empty entry sends nothing");
    }

    @Test
    void editedDraftsRetainExactSiAndInvalidDraftsRetainTheirOriginalUnit() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var s = designs().getLast();
        var original = UNITS.getFirst();
        var metric = UNITS.get(1);
        var mass = UNITS.get(2);
        var feed = OperationColumn.Draft.edit("feed", "100.123456789", original);
        var condenser = OperationColumn.Draft.edit("condenser", "43.567841", original);
        var energy = OperationColumn.Draft.edit("reboiler", "25.678975", original);
        var drafts = Map.of("feed", feed, "condenser", condenser, "reboiler", energy);
        assertEquals("1.67", feed.show("feed", metric));
        assertEquals("0.03", feed.show("feed", mass));
        assertEquals("100.123456789", feed.show("feed", original));
        assertEquals("316.7", condenser.show("condenser", metric));
        var payload = OperationColumn.payload(s, drafts);
        assertNotNull(payload);
        assertEquals(original.time().perSecond(100.123456789 * 1000), payload.get(0).doubleValue());
        assertEquals(original.temperature().kelvin(43.567841), payload.get(1).doubleValue());
        assertEquals(s.refluxRatio(), payload.get(2).doubleValue());
        assertEquals(25.678975 * 1000, payload.get(3).doubleValue());
        assertEquals(s.steamPerFeed()[0], payload.get(4).doubleValue());

        var incomplete = OperationColumn.Draft.edit("feed", "-", original);
        var invalid = Map.of("feed", incomplete);
        var input = new OperationColumn.Input(running(s, Phase.RUNNING), false, mass);
        var entries = (Column.Group) OperationColumn.rows(input, t, invalid).getFirst();
        var field = (Column.Field) entries.rows().getFirst();
        assertEquals("-", incomplete.show("feed", mass));
        assertEquals("kmol/h", field.unit());
        assertTrue(field.hint().contains("previous unit until corrected"));
        assertNull(OperationColumn.payload(s, invalid));
        var valid = (Column.Group) OperationColumn.rows(input, t, drafts).getFirst();
        assertEquals("kmol/s", ((Column.Field) valid.rows().getFirst()).unit(), "Mass only changes the readings");
    }

    private static String[] labelled(List<String[]> rows, String title) {
        return rows.stream().filter(row -> row[0].equals(title)).findFirst().orElseThrow();
    }

    @Test
    void thePortsCompareMolarAndMassFlowsAndMarkExpectedOrUnavailableRates() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var view = running(designs().getLast(), Phase.RUNNING);
        var u = UNITS.getFirst();
        var ports = OperationColumn.ports(view, u, t);
        assertEquals(1 + view.streams().size(), ports.size());
        assertArrayEquals(new String[]{"Port", "Set / expected", "Actual", "°C", "bar", "Fill %"}, ports.getFirst());
        assertArrayEquals(new String[]{"Feed", "103.3", "96.1", "340.0", "2.40", "35"}, labelled(ports, "Feed"));
        assertEquals("5.2", labelled(ports, "Steam 2")[1], "an inlet target has no expectation mark");
        assertEquals("16.0", labelled(ports, "Draw 1")[1], "a side draw target has no expectation mark");
        assertEquals("~29.7", labelled(ports, "Distillate")[1]);
        assertEquals("~2.9", labelled(ports, "Off-gas")[1]);
        assertEquals("—", labelled(ports, "Aqueous phase")[1]);
        assertEquals("120", labelled(ports, "Bottoms")[5], "buffer fill is shown independently of flow");

        var mass = new OperationColumn.Units(u.temperature(), u.pressure(), u.time(), true);
        var massPorts = OperationColumn.ports(view, mass, t);
        assertEquals("kg/h", mass.flow());
        assertArrayEquals(new String[]{"Feed", "9900.0", "8100.0", "340.0", "2.40", "35"}, labelled(massPorts, "Feed"));
        assertEquals("~3168.0", labelled(massPorts, "Distillate")[1]);
        assertEquals("—", labelled(massPorts, "Off-gas")[1], "no mass expectation without its mass basis");
        assertEquals("75.6", labelled(massPorts, "Off-gas")[2], "actual mass is available separately");

        var duties = OperationColumn.duties(view, t);
        assertArrayEquals(new String[]{"Duty", "Asked MW", "Booked MW"}, duties.getFirst());
        assertArrayEquals(new String[]{"Condenser", "-8.51", "-7.32"}, duties.get(1));
        assertEquals("Pumparound 4", duties.getLast()[0]);
        var fans = new OperationView(Phase.RUNNING, List.of(), 1, null, "", true, true, designs().getFirst(), null, List.of(),
                List.of(new Duty(DutyKind.FANS, 0, 144700, 361200)), null);
        assertArrayEquals(new String[]{"Air fans, kW", "361.2", "144.7"}, OperationColumn.duties(fans, t).get(1));
        var painted = draw(Page.BASIC_INFO, view, mass, t);
        assertTrue(painted.has("Port flow (kg/h)") && painted.has("Duty"));
        assertFalse(painted.has("Limiting tray") || painted.has("Last solve"));
    }

    @Test
    void installedCoolingAndEjectorUseTheBasicInfoReadout() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var units = UNITS.getLast();
        var base = loaded(designs().getLast());
        assertFalse(draw(Page.BASIC_INFO, base, units, t).has("Steam ejector"));
        var ejector = new OperationView.Ejector(22_500, 105_000, 530_000, .4, 22.2);
        var view = base.withReadings(List.of(), new OperationView.AirCondenser(-260_000), ejector);
        assertArrayEquals(new String[]{"Air cooler", "—", "-0.26"}, OperationColumn.duties(view, t).getLast());
        assertArrayEquals(new String[]{"Suction pressure", "22.5 kPa"}, OperationColumn.ejector(ejector, units, t).get(1));
        assertArrayEquals(new String[]{"Motive flow", "0.4 kg/s"}, OperationColumn.ejector(ejector, units, t).getLast());
        assertArrayEquals(new String[]{"Motive flow", "—"}, OperationColumn.ejector(OperationView.Ejector.UNKNOWN, units, t).getLast());
        assertTrue(draw(Page.BASIC_INFO, view, units, t).has("Steam ejector"));
        assertFalse(draw(Page.HYDRAULICS, view, units, t).has("Steam ejector"));
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void eachCompositionGroupShowsItsOwnStreamsAndUsesTheSelectedBasis() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var mole = UNITS.getFirst();
        var mass = UNITS.getLast();
        var samples = List.of(new OperationView.Fraction("Methane", .8, .3), new OperationView.Fraction("Ethane", .2, .7));
        var view = loaded(designs().getLast()).withReadings(List.of(
                new OperationView.Composition(OperationView.CompositionKind.FEED, 0, samples),
                new OperationView.Composition(OperationView.CompositionKind.SOUR_WATER, 0, samples),
                new OperationView.Composition(OperationView.CompositionKind.PUMPAROUND_DRAW, 1, samples),
                new OperationView.Composition(OperationView.CompositionKind.STRIPPING_STEAM, 0, samples),
                new OperationView.Composition(OperationView.CompositionKind.CONDENSER_WATER_OUT, 0, List.of())),
                null, null);
        var input = draw(Page.COMPOSITIONS, view, mole, t, InformationDetail.NORMAL, Group.INPUT);
        assertTrue(input.has("Feed") && input.has("Mole %") && input.has("80.000"));
        assertTrue(input.y("Methane") < input.y("Ethane"));
        assertFalse(input.has("Aqueous phase") || input.has("Stripping steam 1"));
        var output = draw(Page.COMPOSITIONS, view, mass, t, InformationDetail.NORMAL, Group.OUTPUT);
        assertTrue(output.has("Aqueous phase") && output.has("Mass %") && output.has("70.000"));
        assertTrue(output.y("Methane") < output.y("Ethane"), "changing the basis keeps the boiling-point order");
        assertTrue(draw(Page.COMPOSITIONS, view, mole, t, InformationDetail.NORMAL, Group.PA).has("Pumparound 2 draw"));
        var utilities = draw(Page.COMPOSITIONS, view, mole, t, InformationDetail.NORMAL, Group.UTILITIES);
        assertTrue(utilities.has("Stripping steam 1") && utilities.has("Cooling water outlet")
                && utilities.has("Composition unavailable"));

        var well = OperationReadouts.compositionWell(OperationColumn.layout(304, 224).glass());
        var tabs = OperationReadouts.compositionTabs(well, Group.UTILITIES, t, M);
        assertEquals(List.of("Input", "Output", "Pumparound", "Utilities"), tabs.stream().map(tab -> tab.button().text()).toList());
        for (var tab : tabs) {
            assertTrue(tab.slot().inside(well));
            assertFalse(tab.slot().overlaps(OperationReadouts.compositionScroll(well)));
        }
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    /**
     * The owner's 2026-11-22 "show the whole stream content below the composition": a column stream's published contents
     * stand under its composition card, the Contents heading below its last component row, and a cut's row hovers its own
     * tags; a stream with none shows no Contents.
     */
    @Test
    void aColumnStreamsContentsStandUnderItsComposition() {
        var catalog = MaterialCatalog.bundled();
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var bottoms = new OperationView.Composition(OperationView.CompositionKind.BOTTOMS, 0, List.of(
                new OperationView.Fraction("crude_pc11", .6, .55), new OperationView.Fraction("crude_pc12", .4, .45)),
                new StreamState(618.15, 265_000, ReadingSource.NOZZLE, List.of(), 95, 52));
        var distillate = new OperationView.Composition(OperationView.CompositionKind.DISTILLATE, 0, List.of(new OperationView.Fraction("crude_pc01", 1, 1)),
                new StreamState(332.15, 250_000, ReadingSource.NOZZLE, List.of(), 105, 8.6));
        var tagged = new OperationView.Tagged(OperationView.CompositionKind.BOTTOMS, 0,
                new com.wormzjl.icheme.science.solute.StockContents.Reading(2.9, 61.0, 160.0, 15.8, Double.NaN, Double.NaN, 30.1, Double.NaN, Double.NaN, 98.2, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN, true),
                List.of(new OperationView.Carrier("crude_pc11", List.of(new OperationView.Share("sulfur", .031), new OperationView.Share("nickel", 7e-5)), false)));
        var view = loaded(designs().getLast()).withReadings(List.of(distillate, bottoms), null, null).withContents(List.of(tagged));
        int width = 420;
        java.util.function.Function<String, String> names = id -> ProcessUi.materialName(catalog.name(id), InformationDetail.NORMAL);
        var bottomsKey = new OperationReadouts.StreamKey(OperationView.CompositionKind.BOTTOMS, 0);
        // Folded by default (owner, 2026-12-01): the heading alone until the player opens it.
        var folded = OperationReadouts.layout(Page.COMPOSITIONS, view, UNITS.getFirst(), t, width, M, InformationDetail.NORMAL, Group.OUTPUT, names);
        var foldedBox = new Rect(0, 0, width, folded.height());
        var foldedWords = new Painted(foldedBox);
        folded.draw(foldedWords, foldedBox, 0, M);
        assertEquals(1, foldedWords.words.stream().filter(word -> word.text().equals("Contents")).count(), "the bottoms' Contents heading");
        assertFalse(foldedWords.has("Sulfur"), "no Contents row while folded");
        OperationReadouts.StreamAction opens = null;
        for (int y = 0; y < folded.height() && opens == null; y++) {
            var action = folded.actionAt(foldedBox, 0, 20, y);
            if (action != null && action.fold()) opens = action;
        }
        assertNotNull(opens, "its heading opens it");
        assertEquals(bottomsKey, opens.stream());
        var reading = OperationReadouts.layout(Page.COMPOSITIONS, view, UNITS.getFirst(), t, width, M,
                InformationDetail.NORMAL, Group.OUTPUT, names, null, java.util.Map.of(), java.util.Set.of(bottomsKey), false, ColumnComposition::of);
        var box = new Rect(0, 0, width, reading.height());
        var painted = new Painted(box);
        reading.draw(painted, box, 0, M);
        assertEquals(1, painted.words.stream().filter(word -> word.text().equals("Contents")).count(), "one Contents table: the bottoms'");
        assertTrue(painted.y("Contents") > painted.y("Crude oil, NBP above 750.0°C"), "under the bottoms' last component");
        assertEquals(painted.y("Sulfur"), painted.y("2.90"), "the whole stream's sulfur");
        String hover = null;
        for (int y = 0; y < reading.height() && hover == null; y++) {
            var hint = reading.rowHint(box, 0, 20, y);
            if (hint != null && hint.contains("Sulfur") && hint.contains("3.10")) hover = hint;
        }
        assertNotNull(hover, "the residue cut's row hovers its own sulfur, 3.10 wt%");
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void crudeCompositionShowsEachCutRangeBesideItsShareInBothDetailModes() {
        var catalog = MaterialCatalog.bundled();
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var feed = new OperationView.Composition(OperationView.CompositionKind.FEED, 0, List.of(
                new OperationView.Fraction("crude_pc01", .30, .20),
                new OperationView.Fraction("crude_pc02", .29, .30),
                new OperationView.Fraction("crude_pc12", .39, .49),
                new OperationView.Fraction("Methane", .02, .01)),
                new StreamState(633.25, 250100, ReadingSource.NOZZLE, List.of(), 710, 27));
        var view = loaded(designs().getLast()).withReadings(List.of(feed), null, null);
        int width = 420;
        for (var detail : InformationDetail.values()) {
            var reading = OperationReadouts.layout(Page.COMPOSITIONS, view, UNITS.getLast(), t, width, M,
                    detail, Group.INPUT, id -> ProcessUi.materialName(catalog.name(id), InformationDetail.NORMAL));
            var box = new Rect(0, 0, width, reading.height());
            var painted = new Painted(box);
            reading.draw(painted, box, 0, M);

            assertEquals(painted.y("20.000"), painted.y("Crude oil, NBP below 84.3°C"));
            assertEquals(painted.y("30.000"), painted.y("Crude oil, NBP 84.3–134.5°C"));
            assertEquals(painted.y("49.000"), painted.y("Crude oil, NBP above 750.0°C"));
            assertFalse(painted.words.stream().anyMatch(word -> word.text().contains("(estimated)")));
            assertEquals(painted.y("1.000"), painted.y("Methane"));
            assertTrue(painted.y("Methane") < painted.y("Crude oil, NBP below 84.3°C"));
            assertTrue(painted.y("Crude oil, NBP below 84.3°C") < painted.y("Crude oil, NBP 84.3–134.5°C"));
            assertTrue(painted.y("Crude oil, NBP 84.3–134.5°C") < painted.y("Crude oil, NBP above 750.0°C"));
            assertEquals(painted.y("Methane"), painted.y("0.270"));
            assertEquals(painted.y("Crude oil, NBP below 84.3°C"), painted.y("5.400"));
        }
    }

    @Test
    void compositionFramesKeepConditionsPhasesAndComponentsWithTheirOwnStreams() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var diagram = AssemblyDiagram.of(ColumnTrays.simple(20, 10).withComponents(
                new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD, List.of(), false, false)));
        var samples = List.of(
                new Composition(CompositionKind.OFF_GAS, 0, List.of(new Fraction("Methane", 1, 1)),
                        new StreamState(332.15, 250_000, ReadingSource.NOZZLE, List.of(new PhaseShare(FluidPhase.VAPOR, 1, 1)))),
                new Composition(CompositionKind.DISTILLATE, 0, List.of(new Fraction("Hexane", .8, .9), new Fraction("Water", .2, .1)),
                        new StreamState(353.15, 244_000, ReadingSource.NOZZLE, List.of(
                                new PhaseShare(FluidPhase.VAPOR, .20, .06), new PhaseShare(FluidPhase.ORGANIC, .65, .91),
                                new PhaseShare(FluidPhase.AQUEOUS, .15, .03)))),
                new Composition(CompositionKind.BOTTOMS, 0, List.of(new Fraction("Gas oil", 1, 1)),
                        new StreamState(573.15, Double.NaN, ReadingSource.COLUMN_CYCLE, List.of())));
        var view = loaded(designs().getLast()).withReadings(samples, null, null);
        for (int width : List.of(200, 280, 420)) {
            var mass = OperationReadouts.layout(Page.COMPOSITIONS, view, UNITS.getLast(), t, width, M, InformationDetail.NORMAL,
                    Group.OUTPUT, Function.identity(), diagram);
            var box = new Rect(0, 0, width, mass.height());
            var painted = new Painted(box);
            mass.draw(painted, box, 0, M);
            assertTrue(painted.has("59.0 °C") && painted.has("250.0 kPa") && painted.has("100%"));
            assertTrue(painted.has("80.0 °C") && painted.has("244.0 kPa") && painted.has("91%") && painted.has("3%"));
            assertTrue(painted.has("Reference") && painted.has("300.0 °C") && painted.has("—"));
            assertTrue(painted.has("Phase split unavailable"));
            assertTrue(painted.y("Off-gas") < painted.y("Methane") && painted.y("Methane") + 12 < painted.y("Distillate"));
            assertEquals("Last accepted port transfer.", mass.streamHint(painted.y("Distillate")));
            assertEquals("Last booked column cycle. Ref. shows the model conditions.", mass.streamHint(painted.y("Bottoms")));
            assertTrue(painted.fills.contains(0xff000000 | PortColours.assembly(diagram, ColumnBlueprint.RECEIVER, Role.VAPOUR_OUTLET, 0)));
            assertTrue(painted.fills.contains(0xff000000 | PortColours.assembly(diagram, ColumnBlueprint.RECEIVER, Role.LIQUID_OUTLET, 0)));
        }
        var mole = draw(Page.COMPOSITIONS, view, UNITS.getFirst(), t, InformationDetail.NORMAL, Group.OUTPUT);
        assertTrue(mole.has("65%") && mole.has("15%") && mole.has("100%"));
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void compositionReadingsShareCenteredColumnsWithinTheHeader() {
        var inventory = new CompositionCard.Header("Inventory", "284.599 kg", "25.7 °C", "102.9 kPa", "", -1, "");
        var outlet = new CompositionCard.Header("Outlet", "1.0 kg/s", "0.9 °C", "—", "", -1, "");
        var copy = new CompositionCard.Copy("Copy", "Copy composition", true);
        var table = CompositionTable.message("No components");
        var cards = List.of(
                new CompositionCard<String, CompositionPhase>("inventory", inventory, List.of(), null, "", copy, table, List.of()),
                new CompositionCard<String, CompositionPhase>("outlet", outlet, List.of(), null, "", copy, table, List.of()));
        for (int width : List.of(132, 237, 301, 420)) {
            var layout = CompositionCard.layout(cards, width, M);
            var box = new Rect(0, 0, width, layout.height());
            var painted = new Painted(box);
            layout.draw(painted, box, 0, M, Skin.PLAIN, null);

            var first = List.of(inventory.quantity(), inventory.temperature(), inventory.pressure()).stream().map(painted::word).toList();
            var second = List.of(outlet.quantity(), outlet.temperature(), outlet.pressure()).stream().map(painted::word).toList();
            for (int i = 0; i < first.size(); i++)
                assertEquals(first.get(i).x() + M.width(first.get(i).text()), second.get(i).x() + M.width(second.get(i).text()));

            var quantity = first.getFirst();
            var pressure = first.getLast();
            int summaryRight = pressure.x() + M.width(pressure.text());
            var title = painted.word(inventory.name());
            var copyLabel = painted.word("Copy");
            var action = layout.actionAt(box, 0, copyLabel.x(), copyLabel.y());
            assertEquals("inventory", action.key());
            if (width >= 301) {
                assertEquals(title.y(), quantity.y());
                assertTrue(title.x() + M.width(title.text()) < quantity.x());
                assertTrue(summaryRight < action.slot().x());
            } else {
                assertTrue(title.y() < quantity.y());
            }
            if (width == 132) {
                assertTrue(quantity.y() < pressure.y());
            } else {
                assertEquals(quantity.y(), pressure.y());
                if (width != 301) assertTrue(Math.abs(quantity.x() + summaryRight - width) <= 1);
            }
        }
    }

    @Test
    void compositionSelectionUsesPhaseFractionsAndFallsBackWhenThatPhaseDisappears() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var key = new StreamKey(CompositionKind.FEED, 0);
        var bulk = List.of(new Fraction("Methane", .6, .2), new Fraction("N-decane", .255, .603),
                new Fraction("N-pentane", .045, .067), new Fraction("Water", .1, .13));
        var phases = List.of(
                new PhaseShare(FluidPhase.VAPOR, .6, .2, List.of(new Fraction("Methane", 1, 1))),
                new PhaseShare(FluidPhase.ORGANIC, .3, .67, List.of(new Fraction("N-decane", .85, .9), new Fraction("N-pentane", .15, .1))),
                new PhaseShare(FluidPhase.AQUEOUS, .1, .13));
        var view = loaded(designs().getLast()).withReadings(List.of(new Composition(key.kind(), key.index(), bulk,
                new StreamState(365.15, 250_000, ReadingSource.NOZZLE, phases, 100, 5))), null, null);
        for (var units : List.of(UNITS.getFirst(), UNITS.getLast())) {
            for (int width : List.of(200, 272, 420)) {
                boolean compact = width == 272;
                var whole = OperationReadouts.layout(Page.COMPOSITIONS, view, units, t, width, M, InformationDetail.NORMAL,
                        Group.INPUT, Function.identity(), null, Map.of(), compact);
                var overview = paint(whole, width);
                assertTrue(overview.has("Component") && overview.has("Methane"));
                assertTrue(overview.has(units.mass() ? "67%" : "30%"));
                assertTrue(overview.has(units.mass() ? "5.000 kg/s" : "360.000 kmol/h"));
                assertFalse(overview.fills.contains(Palette.TEAL));
                int phaseTop = overview.action(whole, "Whole stream").slot().y();
                assertNotNull(whole.streamHint(phaseTop - 4));
                for (int y = phaseTop - 3; y < phaseTop; y++) {
                    assertNull(whole.streamHint(y));
                    assertNull(whole.actionAt(new Rect(0, 0, width, whole.height()), 0, 7, y));
                }
                var organic = overview.action(whole, "Organic phase");
                assertEquals(key, organic.stream());
                assertEquals(CompositionPhase.ORGANIC, organic.phase());
                assertTrue(organic.active());
                var aqueous = overview.action(whole, "Aqueous phase");
                assertFalse(aqueous.active());
                assertTrue(aqueous.hint().contains("Phase composition unavailable"));
                if (compact) {
                    assertTrue(overview.y("Whole stream") < overview.y("Aqueous phase"));
                    assertEquals(overview.y("Organic phase"), overview.y(units.mass() ? "67%" : "30%"));
                }

                var selected = OperationReadouts.layout(Page.COMPOSITIONS, view, units, t, width, M, InformationDetail.NORMAL,
                        Group.INPUT, Function.identity(), null, Map.of(key, CompositionPhase.ORGANIC), compact);
                var inset = paint(selected, width);
                assertTrue(inset.hasStartingWith("Organic phase") && inset.has("N-pentane"));
                assertTrue(inset.has(units.mass() ? "90.000" : "85.000"));
                assertTrue(inset.has(units.mass() ? "10.000" : "15.000"));
                assertFalse(inset.has("Methane"));
                assertTrue(inset.y("N-pentane") < inset.y("N-decane"), "known boiling point before an unknown component");
                assertEquals(inset.y("N-pentane"), inset.y(units.mass() ? "0.335" : "16.200"));
                assertEquals(inset.y("N-decane"), inset.y(units.mass() ? "3.015" : "91.800"));
                assertTrue(inset.fills.contains(Palette.TEAL));
                assertTrue(inset.action(selected, "Whole stream").active());
                assertFalse(inset.action(selected, "Organic phase").active());
                assertEquals(overview.action(whole, "Copy"), inset.action(selected, "Copy"));

                int viewportHeight = 38;
                int offset = selected.revealOffset(key, 0, viewportHeight);
                assertTrue(offset > 0);
                assertTrue(inset.y("N-pentane") + OperationColumn.PITCH <= offset + viewportHeight);
                assertEquals(offset, selected.revealOffset(key, offset, viewportHeight));
                var tab = organic.slot();
                var scrolled = new Rect(5, 10, width, viewportHeight);
                assertEquals(organic, whole.actionAt(scrolled, tab.y(), scrolled.x() + tab.x(), scrolled.y()));
                assertNull(whole.actionAt(scrolled, tab.bottom(), scrolled.x() + tab.x(), scrolled.y() - 1));
            }
        }
        assertTrue(key.phaseAvailable(view, CompositionPhase.ORGANIC));
        var next = view.withReadings(List.of(new Composition(key.kind(), key.index(), bulk,
                new StreamState(369.15, 245_000, ReadingSource.NOZZLE, List.of()))), null, null);
        assertFalse(key.phaseAvailable(next, CompositionPhase.ORGANIC));
        var refreshed = OperationReadouts.layout(Page.COMPOSITIONS, next, UNITS.getFirst(), t, 272, M,
                InformationDetail.NORMAL, Group.INPUT, Function.identity(), null, Map.of(key, CompositionPhase.ORGANIC), true);
        var fallback = paint(refreshed, 272);
        assertTrue(fallback.has("Component") && fallback.has("Methane") && fallback.has("Phase split unavailable"));
        assertFalse(fallback.fills.contains(Palette.TEAL));
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void columnFeedAndVesselNozzleDrawTheSameCompositionAtTheSameWidth() {
        var vapor = new Fraction("Methane", 1, 1);
        var water = new Fraction("Water", 1, 1);
        var fractions = List.of(new Fraction("Methane", .25, .08 / .38), new Fraction("Water", .75, .30 / .38));
        var state = new StreamState(313.15, 225_000, ReadingSource.NOZZLE, List.of(
                new PhaseShare(FluidPhase.VAPOR, .25, .08 / .38, List.of(vapor)),
                new PhaseShare(FluidPhase.AQUEOUS, .75, .30 / .38, List.of(water))), 20, .38);
        var feed = new Composition(CompositionKind.FEED, 0, fractions, state);
        var column = loaded(designs().getLast()).withReadings(List.of(feed), null, null);
        var vessel = VesselComposition.stream(new double[][]{{0, 0}, {0, 15}, {5, 0}}, 313.15, 225_000.0,
                List.of("Methane", "Water"), List.of(.016, .020));
        var words = new HeatControlColumnTest.Recording("gui.icheme.");
        var units = UNITS.getLast();
        var key = new StreamKey(CompositionKind.FEED, 0);
        for (int width : List.of(172, 420)) {
            boolean compact = CompositionCard.compactFor(width);
            for (var selections : List.of(Map.<StreamKey, CompositionPhase>of(), Map.of(key, CompositionPhase.VAPOR))) {
                var selected = selections.get(key);
                var columnReading = OperationReadouts.layout(Page.COMPOSITIONS, column, units, words, width, M,
                        InformationDetail.NORMAL, Group.INPUT, Function.identity(), null, selections, compact);
                var vesselReading = OperationReadouts.vesselComposition("Feed", false, vessel, selected, units, words,
                        width, M, Function.identity(), compact, true);
                var columnCard = paint(columnReading, width);
                var vesselCard = paint(vesselReading, width);
                assertEquals(columnReading.height(), vesselReading.height());
                assertEquals(columnCard.words, vesselCard.words);
                assertEquals(columnCard.fills, vesselCard.fills);
                assertEquals(columnCard.action(columnReading, "Vapor").slot(), vesselCard.action(vesselReading, "Vapor").slot());
                assertEquals(columnCard.action(columnReading, "Copy").slot(), vesselCard.action(vesselReading, "Copy").slot());
                assertEquals(selected == null, vesselCard.action(vesselReading, "Vapor").active());
                if (compact) assertEquals(vesselCard.y("Vapor"), vesselCard.y("21.1%"));
                else assertTrue(vesselCard.y("Vapor") < vesselCard.y("21.1%"));
            }
        }
        assertTrue(words.missing.isEmpty(), words.missing.toString());
    }

    @Test
    void denseCompositionKeepsOnePhaseAcrossStorageRowsAndCopiesItsIdentity() {
        var model = DenseLabel.model(MaterialCatalog.bundled());
        var axis = List.of("CarbonDioxide");
        var weights = List.of(model.molecularWeight(model.components().indexOf(axis.getFirst())));
        var fraction = new Fraction(axis.getFirst(), 1, 1);
        var key = new StreamKey(CompositionKind.FEED, 0);
        var view = loaded(designs().getLast());
        var words = new HeatControlColumnTest.Recording("gui.icheme.");
        var order = OperationReadouts.componentOrder(MaterialCatalog.bundled());
        double temperature = 310;
        for (var storage : List.of(FluidPhase.VAPOR, FluidPhase.ORGANIC)) {
            int row = storage == FluidPhase.VAPOR ? 2 : 0;
            double pressure = row == 2 ? 8_000_000 : 9_000_000;
            double moles = 2;
            double mass = moles * weights.getFirst();
            double[] volumes = new double[3];
            volumes[row] = 0.0002;
            double[][] amounts = new double[3][1];
            amounts[row][0] = moles;
            var state = new FluidView.State(pressure, temperature, volumes[row], mass, volumes, amounts, SolidInventory.EMPTY, 1);
            var inventory = VesselComposition.inventory(state, axis, weights, model);
            var reading = DenseLabel.read(model, axis, temperature, pressure, volumes, amounts);
            assertEquals(row, reading.row());
            assertEquals(inventory, VesselComposition.inventoryReading(state, axis, weights, reading));
            var nozzlePort = new FluidView.Port("feed", temperature, pressure, mass, amounts, volumes);
            var nozzle = VesselComposition.stream(nozzlePort, axis, weights, model);
            assertEquals(List.of(CompositionPhase.DENSE), inventory.availablePhases());
            assertEquals(List.of(CompositionPhase.DENSE), nozzle.availablePhases());

            var feed = new Composition(CompositionKind.FEED, 0, List.of(fraction), new StreamState(temperature, pressure,
                    ReadingSource.NOZZLE, List.of(new PhaseShare(storage, 1, 1, List.of(fraction))), moles, mass));
            var column = view.withReadings(List.of(feed), null, null);
            assertTrue(key.phaseAvailable(column, CompositionPhase.DENSE));
            assertFalse(key.phaseAvailable(column, CompositionPhase.from(storage)));
            for (int width : List.of(172, 420)) {
                boolean compact = CompositionCard.compactFor(width);
                var whole = OperationReadouts.vesselComposition("Inventory", true, inventory, null, UNITS.getLast(), words,
                        width, M, Function.identity(), compact);
                var wholeCard = paint(whole, width);
                assertTrue(wholeCard.has("100%"));
                assertEquals(CompositionPhase.DENSE, wholeCard.action(whole, "Dense fluid").phase());
                var vesselSelected = OperationReadouts.vesselComposition("Feed", false, nozzle, CompositionPhase.DENSE,
                        UNITS.getLast(), words, width, M, Function.identity(), compact);
                var columnSelected = OperationReadouts.layout(Page.COMPOSITIONS, column, UNITS.getLast(), words, width, M,
                        InformationDetail.NORMAL, Group.INPUT, Function.identity(), null, Map.of(key, CompositionPhase.DENSE), compact);
                assertEquals(paint(vesselSelected, width).words, paint(columnSelected, width).words);
                var selected = paint(columnSelected, width);
                if (!compact) assertTrue(selected.has("Dense fluid composition"));
                assertFalse(selected.has("Vapor") || selected.has("Organic phase"));
                assertFalse(selected.action(columnSelected, "Dense fluid").active());
                assertTrue(selected.action(columnSelected, "Copy").active());
            }
            for (var sample : List.of(inventory, nozzle)) {
                var json = JsonParser.parseString(SheetClipboard.vesselCompositionJson("CO2", sample, order)).getAsJsonObject();
                var phases = json.getAsJsonArray("phases");
                assertEquals(1, phases.size());
                var dense = phases.get(0).getAsJsonObject();
                assertEquals("DENSE", dense.get("phase").getAsString());
                assertEquals(1, dense.get("mole_fraction").getAsDouble());
                assertEquals(1, dense.get("mass_fraction").getAsDouble());
                String quantity = sample.kind() == VesselComposition.Kind.INVENTORY ? "molar_amount_mol" : "molar_flow_mol_s";
                assertEquals(moles, dense.get(quantity).getAsDouble());
                assertEquals(temperature, json.get("temperature_kelvin").getAsDouble());
                assertEquals(pressure, json.get("pressure_pascal").getAsDouble());
            }
        }
        assertTrue(words.missing.isEmpty(), words.missing.toString());
    }

    @Test
    void compositionKeepsReportedPhasesWithMixedRowsOrMissingConditions() {
        var model = DenseLabel.model(MaterialCatalog.bundled());
        var axis = List.of("CarbonDioxide");
        var weights = List.of(.04401);
        var fraction = new Fraction(axis.getFirst(), 1, 1);
        var vapor = new PhaseShare(FluidPhase.VAPOR, 1, 1, List.of(fraction));
        var organic = new PhaseShare(FluidPhase.ORGANIC, .5, .5, List.of(fraction));
        var mixedVapor = new PhaseShare(FluidPhase.VAPOR, .5, .5, List.of(fraction));
        for (var state : List.of(
                new StreamState(310, 100_000, ReadingSource.NOZZLE, List.of(vapor)),
                new StreamState(310, Double.NaN, ReadingSource.NOZZLE, List.of(vapor)),
                new StreamState(310, 8_000_000, ReadingSource.SOLVED, List.of(vapor)),
                new StreamState(310, 8_000_000, ReadingSource.NOZZLE, List.of(organic, mixedVapor)))) {
            var feed = new Composition(CompositionKind.FEED, 0, List.of(fraction), state);
            var sample = ColumnComposition.of(feed);
            assertNull(sample.detail(CompositionPhase.DENSE));
            assertNotNull(sample.detail(CompositionPhase.VAPOR));
            if (state.phases().size() == 2) assertNotNull(sample.detail(CompositionPhase.ORGANIC));
        }
        var mixed = new FluidView.Port("feed", 310.0, 8_000_000.0, .08802,
                new double[][]{{1}, {0}, {1}}, new double[]{0, 0, .0002});
        assertEquals(List.of(CompositionPhase.VAPOR, CompositionPhase.ORGANIC),
                VesselComposition.stream(mixed, axis, weights, model).availablePhases());
        var unknown = new FluidView.Port("feed", 310.0, null, .04401,
                new double[][]{{0}, {0}, {1}}, new double[]{0, 0, .0002});
        assertEquals(List.of(CompositionPhase.VAPOR), VesselComposition.stream(unknown, axis, weights, model).availablePhases());
    }

    @Test
    void aNarrowCompositionTableStacksItsPhaseHeadingAsAWhole() {
        var rows = List.of(new String[]{"Vapor composition", "Mole %", "kmol/min"},
                new String[]{"Methane", "100.000", "123456.000"});
        int width = 126;
        var table = CompositionTable.place(rows, width, M, true, new int[0], List.of());
        var box = new Rect(0, 0, width, table.height());
        var painted = new Painted(box);
        table.draw(painted, box, 0, M, true);
        assertTrue(painted.word("Vapor composition").y() < painted.word("Mole %").y());
        assertTrue(painted.word("Mole %").y() < painted.word("Methane").y());
    }

    @Test
    void vesselCardsListInventoryAndAllLocalDirectionsWithIndependentCopyAndPhaseControls() {
        var ids = List.of("Water", "Methane");
        var weights = List.of(.018, .016);
        var stock = new FluidView.State(100_000_000, 330, 2, .028, new double[]{0, 1, 1},
                new double[][]{{0, 0}, {1, 0}, {0, .625}}, SolidInventory.EMPTY, 3);
        var inventory = VesselComposition.inventory(stock, ids, weights);
        var entering = VesselComposition.stream(new double[][]{{0, 0}, {0, 0}, {0, 2}}, 330.0, 100_000_000.0, ids, weights);
        var leaving = VesselComposition.stream(new double[][]{{0, 0}, {3, 0}, {0, 0}}, 330.0, 100_000_000.0, ids, weights);
        var idle = VesselComposition.stream(new double[3][2], null, null, ids, weights);
        var order = CompositionTable.componentOrder(MaterialCatalog.bundled());
        var texts = new HeatControlColumnTest.Recording("gui.icheme.");
        var units = UNITS.get(1);
        var keys = List.of("inventory", "nozzle/in", "nozzle/out", "idle", "waiting");
        for (int width : List.of(132, 220, 420)) {
            boolean compact = CompositionCard.compactFor(width);
            var cards = List.of(
                    OperationReadouts.vesselCard(keys.get(0), "Inventory", true, inventory, null,
                            units, texts, Function.identity(), order, compact),
                    OperationReadouts.vesselCard(keys.get(1), "In · Side", false, entering, CompositionPhase.VAPOR,
                            units, texts, Function.identity(), order, compact),
                    OperationReadouts.vesselCard(keys.get(2), "Out · Side", false, leaving, null,
                            units, texts, Function.identity(), order, compact),
                    OperationReadouts.vesselCard(keys.get(3), "Idle", false, idle, null,
                            units, texts, Function.identity(), order, compact),
                    OperationReadouts.vesselCard(keys.get(4), "Waiting", false, null, null,
                            units, texts, Function.identity(), order, compact));
            var layout = CompositionCard.layout(cards, width, M, compact);
            var viewport = new Rect(0, 0, width, layout.height());
            var painted = new Painted(viewport);
            layout.draw(painted, viewport, 0, M, Skin.PLAIN, null);
            var copies = painted.words.stream().filter(word -> word.text().equals("Copy"))
                    .map(word -> layout.actionAt(viewport, 0, word.x(), word.y())).toList();
            assertEquals(keys, copies.stream().map(CompositionCard.Action::key).toList());
            assertTrue(copies.subList(0, 4).stream().allMatch(CompositionCard.Action::active));
            assertFalse(copies.getLast().active());
            assertTrue(painted.has("0.120 kmol/min") && painted.has("0.180 kmol/min") && painted.has("0.000 kmol/min"));
            assertTrue(painted.has("No components"));
            assertEquals("Composition unavailable", copies.getLast().hint());
            assertTrue(painted.has("Composition unavailable") || painted.has("Composition") && painted.has("unavailable"));
            var inlet = painted.words.stream().filter(word -> word.text().equals("Vapor"))
                    .filter(word -> word.y() >= layout.headerOffset("nozzle/in", 48)).findFirst().orElseThrow();
            var outlet = painted.words.stream().filter(word -> word.text().equals("Aqueous phase"))
                    .filter(word -> word.y() >= layout.headerOffset("nozzle/out", 48)).findFirst().orElseThrow();
            assertFalse(layout.actionAt(viewport, 0, inlet.x(), inlet.y()).active());
            assertTrue(layout.actionAt(viewport, 0, outlet.x(), outlet.y()).active());

            var outletCopy = copies.get(2).slot();
            var window = new Rect(0, 0, width, 48);
            int jump = layout.headerOffset("nozzle/out", window.h());
            assertEquals("nozzle/out", layout.actionAt(window, jump, outletCopy.x(), outletCopy.y() - jump).key());
        }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    @Test
    void vesselInventoryKeepsAmountsAndMassOnlySolidsWithTheSharedCard() {
        var dust = new SolidMaterial("test:dust", "1", 1200, 820);
        var solids = new SolidInventory(List.of(
                new SolidInventory.Population(dust, ParticleSize.micrometres("100"), 1.5),
                new SolidInventory.Population(dust, ParticleSize.micrometres("250"), .5)));
        var state = new FluidView.State(200_000, 313.15, 2, 4.64, new double[]{.8, .2, 1},
                new double[][]{{0, 0, 10}, {50, 0, 0}, {0, 40, 0}}, solids, 3);
        var sample = VesselComposition.inventory(state, List.of("Water", "Methane", "N-decane"), List.of(.020, .016, .10));
        var words = new HeatControlColumnTest.Recording("gui.icheme.");
        for (int width : List.of(172, 280)) {
            var whole = OperationReadouts.vesselComposition("Inventory", true, sample, null, UNITS.getFirst(),
                    words, width, M, Function.identity(), width == 172);
            var painted = paint(whole, width);
            assertTrue(painted.has("0.100 kmol") && painted.has("40.0 °C") && painted.has("2.00 bar"));
            assertTrue(painted.y("Methane") < painted.y("Water"));
            assertEquals(painted.y("Methane"), painted.y("40.000"));
            assertEquals(painted.y("Water"), painted.y("50.000"));
            assertEquals(painted.y("N-decane"), painted.y("10.000"));
            assertEquals(painted.y("test:dust"), painted.y("2.000"));
            assertTrue(painted.y("Solids") < painted.y("test:dust"));
            var organic = painted.action(whole, "Organic phase");
            assertEquals(CompositionPhase.ORGANIC, organic.phase());
            assertTrue(organic.active());

            var phase = OperationReadouts.vesselComposition("Inventory", true, sample, organic.phase(), UNITS.getLast(),
                    words, width, M, Function.identity(), width == 172);
            var selected = paint(phase, width);
            assertTrue(selected.has("4.640 kg") && selected.has("N-decane"));
            assertEquals(selected.y("N-decane"), selected.y("1.000"));
            assertFalse(selected.has("Methane") || selected.has("Water") || selected.has("test:dust"));
            assertTrue(selected.action(phase, "Whole inventory").active());
            assertTrue(selected.action(phase, "Copy").active());
        }
        var order = OperationReadouts.componentOrder(MaterialCatalog.bundled());
        var exported = JsonParser.parseString(SheetClipboard.vesselCompositionJson("Inventory", sample, order)).getAsJsonObject();
        assertEquals(100, exported.get("molar_amount_mol").getAsDouble());
        assertEquals(4.64, exported.get("mass_kg").getAsDouble(), 1e-12);
        assertFalse(exported.has("mass_flow_kg_s"));
        var components = exported.getAsJsonArray("components");
        var methane = components.get(0).getAsJsonObject();
        assertEquals("Methane", methane.get("id").getAsString());
        assertEquals(.4, methane.get("mole_fraction").getAsDouble(), 1e-12);
        assertEquals(.64 / 4.64, methane.get("mass_fraction").getAsDouble(), 1e-12);
        assertEquals(3, exported.getAsJsonArray("phases").size());
        var solid = exported.getAsJsonArray("solids").get(0).getAsJsonObject();
        assertEquals("test:dust", solid.get("id").getAsString());
        assertEquals(2, solid.get("mass_kg").getAsDouble());
        assertFalse(solid.has("molar_amount_mol") || solid.has("mole_fraction"));
        assertEquals(Map.of("Water", 50.0, "Methane", 40.0, "N-decane", 10.0),
                SheetClipboard.vesselComposition("Inventory", sample).amounts());
        var empty = OperationReadouts.vesselComposition("Inventory", true, VesselComposition.emptyInventory(), null,
                UNITS.getLast(), words, 172, M, Function.identity(), true);
        var emptyCard = paint(empty, 172);
        assertTrue(emptyCard.has("0.000 kg") && emptyCard.has("No components") && emptyCard.action(empty, "Copy").active());
        double stock = 22578.284;
        var stockState = new FluidView.State(200_000, 313.15, 2, stock, new double[]{0, 2, 0},
                new double[][]{{0}, {stock / .02}, {0}}, SolidInventory.EMPTY, 3);
        var stockSample = VesselComposition.inventory(stockState, List.of("Water"), List.of(.02));
        var compact = OperationReadouts.vesselComposition("Inventory", true, stockSample, null, UNITS.getLast(), words,
                144, M, Function.identity(), true, false);
        var compactCard = paint(compact, 144);
        assertTrue(compactCard.has("Name") && compactCard.has("22578 kg") && compactCard.has("22578"));
        assertFalse(compactCard.has("40.0 °C") || compactCard.has("200.0 kPa"));
        assertEquals("Temperature 40.0 °C · Pressure 200.0 kPa", compact.streamHint(compactCard.y("Inventory")));
        var stockJson = JsonParser.parseString(SheetClipboard.vesselCompositionJson("Inventory", stockSample, order)).getAsJsonObject();
        assertEquals(stock, stockJson.get("mass_kg").getAsDouble(), 1e-9);
        assertTrue(words.missing.isEmpty(), words.missing.toString());
    }

    @Test
    void vesselNozzleKeepsIndependentConditionsAndDistinguishesIdleFromUnavailable() {
        var axis = List.of("Water", "Methane");
        var weights = List.of(.020, .016);
        var dust = new SolidMaterial("test:dust", "1", 1200, 820);
        var solids = new SolidInventory(List.of(new SolidInventory.Population(dust, ParticleSize.micrometres("100"), .25)));
        var stream = VesselComposition.stream(new double[][]{{0, 0}, {10, 0}, {0, 5}}, null, 125_000.0, axis, weights, solids);
        var words = new HeatControlColumnTest.Recording("gui.icheme.");
        int width = 172;
        var units = UNITS.get(1);
        assertEquals(List.of(CompositionPhase.VAPOR, CompositionPhase.AQUEOUS), stream.availablePhases());
        var vapor = OperationReadouts.vesselComposition("Outlet", false, stream, CompositionPhase.VAPOR, units,
                words, width, M, Function.identity(), true);
        var drawn = paint(vapor, width);
        assertTrue(drawn.has("0.900 kmol/min") && drawn.has("125000 Pa") && drawn.has("—"));
        assertEquals(drawn.y("Methane"), drawn.y("0.300"));
        assertFalse(drawn.has("Water") || drawn.has("test:dust"));
        var compact = OperationReadouts.vesselComposition("Outlet", false, stream, CompositionPhase.VAPOR, units,
                words, width, M, Function.identity(), true, false);
        var compactCard = paint(compact, width);
        assertTrue(compact.height() < vapor.height());
        assertEquals(compactCard.y("Methane"), compactCard.y("0.300"));
        assertFalse(compactCard.has("Whole stream"));
        assertTrue(compactCard.has("125000 Pa"));
        assertTrue(compactCard.action(compact, "Copy").active());

        var idle = VesselComposition.stream(new double[3][axis.size()], 313.15, null, axis, weights);
        var idleRead = OperationReadouts.vesselComposition("Outlet", false, idle, null, units,
                words, width, M, Function.identity(), true);
        var idleCard = paint(idleRead, width);
        assertTrue(idleCard.has("0.000 kmol/min") && idleCard.has("313.2 K"));
        assertTrue(idleCard.has("No components") && idleCard.action(idleRead, "Copy").active());
        var unavailable = OperationReadouts.vesselComposition("Outlet", false, null, null, units,
                words, width, M, Function.identity(), true);
        var missingCard = paint(unavailable, width);
        assertFalse(missingCard.has("0.000 kmol/min") || missingCard.action(unavailable, "Copy").active());
        assertTrue(missingCard.has("Composition unavailable"));

        var order = OperationReadouts.componentOrder(MaterialCatalog.bundled());
        var exported = JsonParser.parseString(SheetClipboard.vesselCompositionJson("Outlet", stream, order)).getAsJsonObject();
        assertEquals(15, exported.get("molar_flow_mol_s").getAsDouble());
        assertEquals(.53, exported.get("mass_flow_kg_s").getAsDouble(), 1e-12);
        assertEquals(.25, exported.getAsJsonArray("solids").get(0).getAsJsonObject().get("mass_flow_kg_s").getAsDouble());
        assertEquals(125_000, exported.get("pressure_pascal").getAsDouble());
        assertFalse(exported.has("temperature_kelvin"));
        assertFalse(exported.has("molar_amount_mol"));
        assertEquals(2, exported.getAsJsonArray("components").size());
        assertTrue(words.missing.isEmpty(), words.missing.toString());
    }

    @Test
    void pumparoundCardsPairNozzleColoursAndKeepUnavailableReturnsInactive() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var trays = new ColumnTrays(20, 10, List.of(), List.of(),
                List.of(new ColumnTrays.Pumparound(8, 6), new ColumnTrays.Pumparound(15, 13)),
                new ColumnComponents(ColumnComponents.Condenser.EXCHANGER, ColumnComponents.Pump.STANDARD,
                        List.of(ColumnComponents.Pump.STANDARD, ColumnComponents.Pump.STANDARD), false, false));
        var diagram = AssemblyDiagram.of(trays);
        var components = List.of(new Fraction("Gas oil", 1, 1));
        var solvedDraw = new Composition(CompositionKind.PUMPAROUND_DRAW, 0, components,
                new StreamState(463.15, 263_000, ReadingSource.SOLVED,
                        List.of(new PhaseShare(FluidPhase.ORGANIC, 1, 1, components))));
        var acceptedReturn = new Composition(CompositionKind.PUMPAROUND_RETURN, 1, components,
                new StreamState(433.15, 252_000, ReadingSource.NOZZLE,
                        List.of(new PhaseShare(FluidPhase.ORGANIC, 1, 1, components))));
        var view = loaded(designs().getLast()).withReadings(List.of(acceptedReturn,
                new Composition(CompositionKind.PUMPAROUND_DRAW, 1, components),
                new Composition(CompositionKind.PUMPAROUND_RETURN, 0, List.of()), solvedDraw,
                new Composition(CompositionKind.CONDENSER_WATER_IN, 0, components)), null, null);
        var reading = OperationReadouts.layout(Page.COMPOSITIONS, view, UNITS.getLast(), t, 272, M, InformationDetail.NORMAL,
                Group.PA, Function.identity(), diagram, Map.of(), true);
        var painted = paint(reading, 272);
        assertTrue(painted.y("Pumparound 1 draw") < painted.y("Pumparound 1 return"));
        assertTrue(painted.y("Pumparound 1 return") < painted.y("Pumparound 2 draw"));
        assertTrue(painted.y("Pumparound 2 draw") < painted.y("Pumparound 2 return"));
        assertTrue(painted.has("Reference") && painted.has("190.0 °C") && painted.has("263.0 kPa"));
        assertTrue(painted.has("160.0 °C") && painted.has("252.0 kPa"));
        assertTrue(painted.has("No process return sample"));
        assertFalse(painted.has("Cooling water inlet"));
        var copies = painted.words.stream().filter(word -> word.text().equals("Copy"))
                .map(word -> reading.actionAt(painted.box, 0, word.x(), word.y())).toList();
        assertTrue(copies.stream().allMatch(OperationReadouts.StreamAction::copy));
        assertEquals(List.of(true, false, true, true), copies.stream().map(OperationReadouts.StreamAction::active).toList());
        assertEquals(new StreamKey(CompositionKind.PUMPAROUND_RETURN, 0), copies.get(1).stream());
        assertEquals("No process return sample", copies.get(1).hint());
        assertEquals(acceptedReturn, copies.get(3).stream().sample(view));
        for (int index = 0; index < trays.pumparounds().size(); index++) {
            int drawColour = PortColours.assembly(diagram, ColumnBlueprint.COLUMN, Role.PUMPAROUND_DRAW, index);
            int returnColour = PortColours.assembly(diagram, ColumnBlueprint.COLUMN, Role.RETURN, index);
            assertNotEquals(drawColour, returnColour);
            assertTrue(drawColour >= 0 && painted.fills.contains(0xff000000 | drawColour));
            assertTrue(returnColour >= 0 && painted.fills.contains(0xff000000 | returnColour));
        }
        assertTrue(t.missing.isEmpty(), t.missing.toString());
    }

    @Test
    void hydraulicsReportsSeparateDesignAndActualValuesWithoutInventingAMissingReference() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var u = UNITS.getFirst();
        var s = designs().get(1);
        var view = loaded(s);
        var hydraulics = OperationColumn.hydraulics(view, u, t);
        assertArrayEquals(new String[]{"Hydraulics", "Design", "Actual"}, hydraulics.getFirst());
        assertArrayEquals(new String[]{"Total tray pressure drop", "0.21 bar", "0.18 bar"}, hydraulics.get(1));
        assertArrayEquals(new String[]{"Peak tray flooding", "87 %", "125 %"}, hydraulics.get(2));
        assertArrayEquals(new String[]{"Limiting tray", "12", "28"}, hydraulics.getLast());
        var withoutDesign = new OperationView(Phase.RUNNING, List.of(), 1, null, "", true, true, s, null, List.of(), List.of(), null,
                OperationView.Trays.NONE.withActual(14_300, .76, 3));
        var missing = OperationColumn.hydraulics(withoutDesign, u, t);
        assertArrayEquals(new String[]{"Total tray pressure drop", "—", "0.14 bar"}, missing.get(1));
        assertArrayEquals(new String[]{"Peak tray flooding", "—", "76 %"}, missing.get(2));
        assertArrayEquals(new String[]{"Limiting tray", "—", "3"}, missing.getLast());
        var painted = draw(Page.HYDRAULICS, view, u, t);
        assertTrue(painted.has("Flooding") && painted.has("High load"));
        assertFalse(painted.has("Duty") || painted.has("Solve refused"));
    }

    @Test
    void integritySeparatesTrayCapacityAndCorrosion() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var u = UNITS.getFirst();
        var s = designs().get(1);
        var running = running(s, Phase.RUNNING);
        var stopped = stopped(s);
        var idle = OperationView.idle(Phase.STOPPED, "STOPPED", s, true);
        assertArrayEquals(new String[]{"Fouling", ""}, OperationColumn.fouling(running, t).getFirst());
        assertArrayEquals(new String[]{"Tray stack capacity", "86 %"}, OperationColumn.fouling(running, t).getLast());
        var corrosion = OperationColumn.corrosion(running, t);
        assertArrayEquals(new String[]{"Corrosion", ""}, corrosion.getFirst());
        assertArrayEquals(new String[]{"Shell material", "Carbon steel"}, corrosion.get(1));
        assertArrayEquals(new String[]{"Wall allowance left", "72 %"}, corrosion.get(2));
        assertArrayEquals(new String[]{"Wall loss rate", "0.42 mm/y"}, corrosion.get(3));
        assertArrayEquals(new String[]{"Tray stack capacity", "—"}, OperationColumn.fouling(idle, t).getLast());

        var drawn = draw(Page.INTEGRITY, stopped, u, t);
        assertTrue(drawn.y("Fouling") < drawn.y("Corrosion"));
        assertTrue(drawn.y("Trays fouled") < drawn.y("Corrosion"));
        assertTrue(drawn.y("Weeping") > drawn.y("Corrosion"));
        assertFalse(drawn.has("Last solve"));
    }

    /**
     * Batch 2026-11-16-solute-reaction-system on the Integrity page: the corrosion table's last row names the wall's attack
     * (WP7g, one wall: the mechanism, with the pH where its worst spot is wet and has one; None where nothing attacks it; a
     * dash without a unit), and the column's Reactions table (WP9 P3, option A) follows the corrosion: the sour water's pH
     * where one was solved, the sump's residence time and each bottom record's share converted where the bottom's site ran,
     * "none active" where neither, no table where the column has no unit. Every bottom record, a two-digit pH and a sump of
     * hours draw inside the glass at the narrowest readout.
     */
    @Test
    void theIntegrityPageNamesTheWallsAttackAndShowsTheReactions() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var u = UNITS.getFirst();
        var s = designs().get(1);
        var steel = com.wormzjl.icheme.science.integrity.Metallurgy.CARBON_STEEL;
        var acid = com.wormzjl.icheme.science.integrity.Mechanism.ACID_CHLORIDE;
        assertArrayEquals(new String[]{"Wall attack", "Acid chloride, pH 0.9"},
                OperationColumn.corrosion(stopped(s, new OperationView.Wear(0, .82, 14.36, steel, acid, true, .94)), t).getLast());
        assertArrayEquals(new String[]{"Wall attack", "Sulfidation"}, OperationColumn.corrosion(stopped(s, new OperationView.Wear(0, 1, .40, steel,
                com.wormzjl.icheme.science.integrity.Mechanism.SULFIDATION, false, Double.NaN)), t).getLast(), "dry: the mechanism alone");
        assertArrayEquals(new String[]{"Wall attack", "Acid chloride"},
                OperationColumn.corrosion(stopped(s, new OperationView.Wear(0, 1, 4.2, steel, acid, true, Double.NaN)), t).getLast(), "wet with no pH");
        assertArrayEquals(new String[]{"Wall attack", "None"}, OperationColumn.corrosion(stopped(s, new OperationView.Wear(.175, .38, 0, steel)), t).getLast());
        var idle = OperationView.idle(Phase.STOPPED, "STOPPED", s, true);
        assertArrayEquals(new String[]{"Wall attack", "—"}, OperationColumn.corrosion(idle, t).getLast());

        var preset = new OperationView.Bottom(453, List.of(new OperationView.Conversion("chloride_hydrolysis", 1), new OperationView.Conversion("asphaltene_reaction", .021),
                new OperationView.Conversion("core_coking", 0)));
        var view = stopped(s).withReactions(1.94, preset);
        assertEquals(List.of(List.of("Reactions", ""), List.of("Sour water pH", "1.9"), List.of("Sump residence", "7 min"), List.of("Chloride hydrolysis", "100.0 %"),
                List.of("Asphaltene cracking", "2.1 %"), List.of("Core coking", "0.0 %")), OperationColumn.reactions(view, t).stream().map(List::of).toList());
        assertEquals(List.of(List.of("Reactions", ""), List.of("Sump residence", "7 min"), List.of("Chloride hydrolysis", "100.0 %"), List.of("Asphaltene cracking", "2.1 %"),
                List.of("Core coking", "0.0 %")), OperationColumn.reactions(stopped(s).withReactions(Double.NaN, preset), t).stream().map(List::of).toList(), "no sour water: no pH row");
        assertEquals(List.of(List.of("Reactions", ""), List.of("Sour water pH", "1.9")), OperationColumn.reactions(stopped(s).withReactions(1.94, null), t).stream().map(List::of).toList());
        assertEquals(List.of(List.of("Reactions", ""), List.of("none active", "")), OperationColumn.reactions(stopped(s), t).stream().map(List::of).toList());
        assertEquals(List.of(), OperationColumn.reactions(idle, t), "a column with no unit: no table");
        assertEquals(view.sourPh(), view.withReadings(List.of(), null, null).sourPh(), "the readings keep the reactions");
        assertEquals(view.bottom(), view.withReadings(List.of(), null, null).bottom());

        var drawn = draw(Page.INTEGRITY, view, u, t);
        assertTrue(drawn.y("Reactions") < drawn.y("Wall attack"), "the corrosion closes the page (owner, 2026-12-01)");
        assertTrue(drawn.has("Chloride hydrolysis") && drawn.has("Sump residence"));
        assertFalse(draw(Page.INTEGRITY, idle, u, t).has("Reactions"), "no Reactions table without a unit");
        for (var page : Page.values()) if (page != Page.INTEGRITY) assertFalse(draw(page, view, u, t).has("Reactions"), page + " holds no Reactions table");
        var longest = stopped(s, new OperationView.Wear(0, .82, 14.36, com.wormzjl.icheme.science.integrity.Metallurgy.STAINLESS_STEEL,
                com.wormzjl.icheme.science.integrity.Mechanism.ACID_CHLORIDE, true, 12.25)).withReactions(12.25, longestBottom());
        for (var size : List.of(new Rect(0, 0, 304, 224), new Rect(0, 0, 464, 254))) {
            int width = OperationColumn.layout(size.w(), size.h()).glass().w() - 12 - ScrollView.BAR - 2;
            paint(OperationReadouts.layout(Page.INTEGRITY, longest, u, t, width, M), width);
        }
        assertEquals(Set.of(), t.missing);
    }

    /** Every record that acts at a crude column's bottom (the catalog's files with the COLUMN_BOTTOM site; an amine's loss shows alone, never beside them), each wholly converted, in a sump of 2 hours. */
    static OperationView.Bottom longestBottom() {
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("src/main/resources/data/icheme/materials/reactions"))) {
            var ids = files.filter(f -> { try { return java.nio.file.Files.readString(f).contains("\"column_bottom\""); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); } })
                    .map(f -> f.getFileName().toString().replace(".json", "")).filter(id -> !id.endsWith("_degradation")).sorted().toList();
            assertTrue(ids.size() >= 7, "the bottom records: " + ids);
            return new OperationView.Bottom(7200, ids.stream().map(id -> new OperationView.Conversion(id, 1)).toList());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void solverGroupsTheAcceptedTablePendingWorkRefusalsAndSetpointDifferences() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var u = UNITS.getFirst();
        var s = designs().get(1);
        var view = loaded(s);
        var solving = running(s, Phase.RUNNING);
        var solve = OperationColumn.solve(solving, t);
        assertArrayEquals(new String[]{"Initialization", "Warm route"}, solve.get(1));
        assertArrayEquals(new String[]{"Trigger", "Feed temperature"}, solve.get(2));
        assertArrayEquals(new String[]{"Age (play)", "72 min"}, solve.get(3));
        assertArrayEquals(new String[]{"Pending solve", "Feed composition"}, solve.get(4));
        var idle = OperationView.idle(Phase.STOPPED, "STOPPED", s);
        assertArrayEquals(new String[]{"Initialization", "None yet"}, OperationColumn.solve(idle, t).get(1));
        var restored = new OperationView(Phase.RUNNING, List.of(), 1, null, "", true, true, s, null, List.of(), List.of(),
                new OperationView.Solve(null, OperationView.Solve.Route.RESTORED, 30));
        assertArrayEquals(new String[]{"Initialization", "Restored"}, OperationColumn.solve(restored, t).get(1));
        assertArrayEquals(new String[]{"Trigger", "—"}, OperationColumn.solve(restored, t).get(2));

        var differences = OperationColumn.differences(view, u, t);
        assertArrayEquals(new String[]{"Set point", "Requested", "Accepted"}, differences.getFirst());
        assertArrayEquals(new String[]{"Steam", "0.0500 mol/mol", "0.1000 mol/mol"}, labelled(differences, "Steam"));
        assertArrayEquals(new String[]{"Pumparound 1", "-63.00 kJ/mol", "-31.50 kJ/mol"}, labelled(differences, "Pumparound 1"));
        assertTrue(differences.stream().noneMatch(row -> row[0].equals("Reflux ratio")));

        var painted = draw(Page.SOLVER, view, u, t);
        assertTrue(painted.has("Last solve") && painted.has("Set points refused") && painted.has("Advisory"));
        assertFalse(painted.has("Flooding") || painted.has("Tray stack capacity") || painted.has("Duty"));
        for (var page : List.of(Page.BASIC_INFO, Page.HYDRAULICS, Page.INTEGRITY)) {
            assertFalse(draw(page, view, u, t).has("Set points refused"), "refusals stand on Solver");
        }
        var entries = settings(new OperationColumn.Input(view, false, u), t).rows().stream().map(r -> (Column.Field) r).toList();
        var steam = entries.stream().filter(f -> f.key().equals("steam:0")).findFirst().orElseThrow();
        assertTrue(steam.hint().contains("Accepted: 0.1000 mol/mol") && steam.hint().contains("Refused: the setpoint solve failed (no convergence)"));
        var reflux = entries.stream().filter(f -> f.key().equals("reflux")).findFirst().orElseThrow();
        assertFalse(reflux.hint().contains("Accepted"));
    }

    @Test
    void conditionRowsKeepTheirShareMemberAndSeverity() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var view = loaded(designs().get(1));
        var conditions = OperationColumn.conditions(view.conditions(), false, t);
        assertEquals(1 + Arrays.stream(Condition.values()).filter(c -> c.rank != Condition.Rank.TRIP).count(), conditions.size());
        assertArrayEquals(new String[]{"Condition", "Share", "At"}, conditions.getFirst());
        assertArrayEquals(new String[]{"Flooding", "80 %", "Tray 28"}, labelled(conditions, "Flooding"));
        assertArrayEquals(new String[]{"High load", "100 %", "Tray 28"}, labelled(conditions, "High load"));
        assertArrayEquals(new String[]{"Set points refused", "—", "—"}, labelled(conditions, "Set points refused"));
        assertArrayEquals(new String[]{"Steam short", "95 %", "Steam 2"}, labelled(conditions, "Steam short"));
        assertArrayEquals(new String[]{"Outlet full", "95 %", "Aqueous phase"}, labelled(conditions, "Outlet full"));
        assertEquals("95 %", labelled(conditions, "Pumparound cooling short")[1]);
        assertArrayEquals(new String[]{"High load", "100 %", "Tray 27"}, labelled(OperationColumn.conditions(view.conditions(), true, t), "High load"), "an absorber counts from its top tray");
        assertEquals(List.of(), OperationColumn.conditions(List.of(), false, t));
        assertEquals(Palette.RED, OperationColumn.colour(Condition.Rank.TRIP));
        assertEquals(Palette.WARN, OperationColumn.colour(Condition.Rank.LIMIT));
        assertEquals(Palette.MUTED, OperationColumn.colour(Condition.Rank.NOTICE));
    }

    @Test
    void theSharedSettingsFitTheDcsColumnPage() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var samples = inputs().stream().map(in -> OperationColumn.rows(in, t)).distinct().toList();
        for (int width = 300; width <= 760; width += 23) {
            for (int height = 240; height <= 520; height += 70) {
                var area = ControlColumns.layout(width, height, true).areas().getLast();
                var narrowed = new Rect(area.x(), area.y(), area.w() - ScrollView.BAR - 4, area.h());
                for (var settings : samples) {
                    assertSettingsFit(settings, area);
                    assertSettingsFit(settings, narrowed);
                }
            }
        }
    }

    @Test
    void theStatusReadsTheBindingConditionAndRetainsTheEngineLine() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var s = setpoints(1, 1, 1, false);
        var feed = new OperationView(Phase.LIMITED, List.of(new Condition.Active(Condition.FEED_SHORT, .5), new Condition.Active(Condition.PRODUCT_FULL, .8, 2, "")), .5, null,
                "LIMITED: feed, 50 %", true, true, s, null, List.of(), List.of(), null);
        assertEquals("Limited: feed, 50 % of the feed", OperationColumn.status(feed, t).text());
        var refused = new OperationView(Phase.RUNNING, List.of(new Condition.Active(Condition.SETPOINT_REFUSED, "the setpoint solve failed (x), the table of 5 s ago kept")), 1, null,
                "RUNNING", true, true, s, s, List.of(), List.of(), null);
        assertEquals("Running", OperationColumn.status(refused, t).text());
        var ruleA = new OperationView(Phase.LIMITED, List.of(new Condition.Active(Condition.STEAM_SHORT, .3, 0, Condition.RULE_A)), .3, null,
                "LIMITED: steam, 30 %", true, true, s, null, List.of(), List.of(), null);
        assertEquals("Limited: steam (Steam 1), 30 % of the feed, every input cut", OperationColumn.status(ruleA, t).text());
        var outlets = Map.of(new PortIndex(Port.OFF_GAS, 0), "Off-gas", new PortIndex(Port.SOUR_WATER, 0), "Aqueous phase",
                new PortIndex(Port.DISTILLATE, 0), "Distillate", new PortIndex(Port.DRAW, 1), "Draw 2", new PortIndex(Port.BOTTOMS, 0), "Bottoms");
        for (var entry : outlets.entrySet()) {
            var condition = new Condition.Active(Condition.PRODUCT_FULL, .45, 2, "", entry.getKey());
            var outlet = new OperationView(Phase.LIMITED, List.of(condition), .45, null,
                    "LIMITED: outlet, 45 %", true, true, s, null, List.of(), List.of(), null);
            assertEquals("Limited: outlet (" + entry.getValue() + "), 45 % of the feed", OperationColumn.status(outlet, t).text());
            assertArrayEquals(new String[]{"Outlet full", "45 %", entry.getValue()}, OperationColumn.conditions(List.of(condition), false, t).getLast());
        }
        // An absorber's limit is a share of the stream it holds back.
        var streams = Setpoints.absorber(265, 1.35);
        for (var entry : Map.of(new Condition.Active(Condition.FLOODING, .95, 15, ""), "Limited: flooding (Tray 15), 95 % of the gas",
                new Condition.Active(Condition.PRODUCT_FULL, .4, 0, "", new PortIndex(Port.OFF_GAS, 0)), "Limited: outlet (Off-gas), 40 % of the gas",
                new Condition.Active(Condition.PRODUCT_FULL, 0, 1, "", new PortIndex(Port.BOTTOMS, 0)), "Limited: outlet (Bottoms), 0 % of the solvent").entrySet())
            assertEquals(entry.getValue(), OperationColumn.status(new OperationView(Phase.LIMITED, List.of(entry.getKey()), entry.getKey().value(), null,
                    "LIMITED", true, true, streams, null, List.of(), List.of(), null), t).text());
        assertArrayEquals(new String[]{"Solvent short", "62 %", "—"}, OperationColumn.conditions(List.of(new Condition.Active(Condition.SOLVENT_SHORT, .62)), true, t).getLast());
        assertArrayEquals(new String[]{"Foaming", "59 %", "—"}, OperationColumn.conditions(List.of(new Condition.Active(Condition.FOAMING, .59)), true, t).getLast());
        var solving = new OperationView(Phase.RUNNING, List.of(new Condition.Active(Condition.OFF_TABLE, "composition")), 1, DriftBands.Trigger.COMPOSITION,
                "RE-SOLVING: composition; RUNNING", true, true, s, null, List.of(), List.of(), null);
        assertEquals("Running", OperationColumn.status(solving, t).text());
        var limited = OperationColumn.status(running(s, Phase.LIMITED), t);
        assertEquals("Limited: condenser, 86 % of the feed, every input cut", limited.text());
        assertEquals("LIMITED: condenser, 86 %", limited.hint());
    }

    @Test
    void solverReadoutAndStatusHoverRespectTheInformationLevel() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        var conditions = List.of(
                new Condition.Active(Condition.SETPOINT_REFUSED, "Setpoints refused: old table remains"),
                new Condition.Active(Condition.ADVISORY, "THERMAL_FIT: ideal gas heat capacity; valid to 900 K"),
                new Condition.Active(Condition.ADVISORY, "Warning: predicted tray flooding"),
                new Condition.Active(Condition.ADVISORY, "Warning: tray 8 uses continued properties outside the package data range"));
        String engine = ColumnStatus.line(true, conditions, 1, Double.NaN, Double.NaN);
        var view = new OperationView(Phase.RUNNING, conditions, 1, null, engine, true, true,
                setpoints(1, 1, 1, false), null, List.of(), List.of(), null);

        assertEquals("RUNNING; Setpoints refused: old table remains; Warning: predicted tray flooding",
                OperationColumn.status(view, t, InformationDetail.NORMAL).hint());
        assertEquals(engine, OperationColumn.status(view, t, InformationDetail.DETAILED).hint());
        var normal = draw(Page.SOLVER, view, UNITS.getFirst(), t, InformationDetail.NORMAL);
        var detailed = draw(Page.SOLVER, view, UNITS.getFirst(), t, InformationDetail.DETAILED);
        for (var painted : List.of(normal, detailed)) {
            assertTrue(painted.has(conditions.get(0).text()));
            assertTrue(painted.has(conditions.get(2).text()));
        }
        assertFalse(normal.has(conditions.get(1).text()));
        assertTrue(detailed.has(conditions.get(1).text()));
        assertFalse(normal.hasStartingWith("Warning: tray 8 uses continued properties"));
        assertTrue(detailed.hasStartingWith("Warning: tray 8 uses continued properties"));
    }

    @Test
    void normalStatusHidesAnAdvisoryTruncatedByTheWire() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        String note = "THERMAL_FIT: heat capacity model; analytic enthalpy relative to 298.15 K";
        var conditions = List.of(new Condition.Active(Condition.ADVISORY, note));
        String engine = "RUNNING; cooling water 10 kg/s; THERMAL_FIT: heat capacity model; analytic";
        var view = new OperationView(Phase.RUNNING, conditions, 1, null, engine, true, true,
                setpoints(0, 0, 0, false), null, List.of(), List.of(), null);
        assertEquals("RUNNING; cooling water 10 kg/s", OperationColumn.status(view, t, InformationDetail.NORMAL).hint());
        assertEquals(engine, OperationColumn.status(view, t, InformationDetail.DETAILED).hint());
    }

    private static Painted draw(Page page, OperationView view, OperationColumn.Units units, HeatControlColumn.Texts t) {
        return draw(page, view, units, t, InformationDetail.NORMAL);
    }

    private static Painted draw(Page page, OperationView view, OperationColumn.Units units, HeatControlColumn.Texts t, InformationDetail detail) {
        return draw(page, view, units, t, detail, Group.INPUT);
    }

    private static Painted draw(Page page, OperationView view, OperationColumn.Units units,
                                HeatControlColumn.Texts t, InformationDetail detail, Group group) {
        int width = 420;
        return paint(OperationReadouts.layout(page, view, units, t, width, M, detail, group), width);
    }

    private static Painted paint(OperationReadouts.Reading reading, int width) {
        var box = new Rect(0, 0, width, reading.height());
        var painted = new Painted(box);
        reading.draw(painted, box, 0, M);
        return painted;
    }

    private record Word(String text, int x, int y) {
    }

    private static final class Painted implements Canvas {
        private final Rect box;
        private final List<Word> words = new ArrayList<>();
        private final Set<Integer> fills = new HashSet<>();

        private Painted(Rect box) {
            this.box = box;
        }

        private boolean has(String text) {
            return words.stream().anyMatch(word -> word.text().equals(text));
        }

        private boolean hasStartingWith(String text) {
            return words.stream().anyMatch(word -> word.text().startsWith(text));
        }

        private Word word(String text) {
            return words.stream().filter(word -> word.text().equals(text)).findFirst().orElseThrow();
        }

        private int y(String text) {
            return word(text).y();
        }

        private OperationReadouts.StreamAction action(OperationReadouts.Reading reading, String label) {
            var word = word(label);
            return reading.actionAt(box, 0, word.x(), word.y());
        }

        @Override
        public Measure measure() {
            return M;
        }

        @Override
        public void text(String text, int x, int y, int argb) {
            assertTrue(new Rect(x, y, M.width(text), M.height()).inside(box), text + " leaves " + box);
            words.add(new Word(text, x, y));
        }

        @Override
        public void text(String text, float x, float y, float scale, int argb) {
            fail("Readout text uses the player's font size");
        }

        @Override
        public void fill(int x0, int y0, int x1, int y1, int argb) {
            assertTrue(new Rect(x0, y0, x1 - x0, y1 - y0).inside(box), "a table rule leaves " + box);
            fills.add(argb);
        }

        @Override
        public void clip(Rect area) {
        }

        @Override
        public void unclip() {
        }
    }

    /** The four stream groups' keys at every width of the door, in the glass and none cut where they fit it in this font, wider than the game's: "Pumparound" is twice as long as "Input". */
    @Test void noCompositionKeyIsCut() {
        var t = new HeatControlColumnTest.Recording("gui.icheme.");
        for (int width = 304; width <= 790; width += 6) {
            var well = OperationReadouts.compositionWell(OperationColumn.layout(width, 254).glass());
            var tabs = OperationReadouts.compositionTabs(well, Group.PA, t, M);
            boolean fit = tabs.stream().mapToInt(tab -> M.width(tab.button().hint()) + 6).sum() + 9 <= well.w();
            assertTrue(fit || width < 464, "at " + width);
            for (int i = 0; i < tabs.size(); i++) {
                if (fit) assertEquals(tabs.get(i).button().hint(), tabs.get(i).button().text(), "at " + width);
                assertTrue(M.width(tabs.get(i).button().text()) + 6 <= tabs.get(i).slot().w() && tabs.get(i).slot().inside(well), "at " + width);
                if (i > 0) assertTrue(tabs.get(i).slot().x() - tabs.get(i - 1).slot().right() >= 3, "at " + width);
            }
        }
    }
}
