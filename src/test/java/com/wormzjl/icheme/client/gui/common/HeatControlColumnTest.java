package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The heat Control tab's column on the GUI kit (batch 2026-10-28-gui-toolkit, GUI_TOOLKIT_PLAN.md sections 4 and 11): for
 * every unit, side, switch position and target, the groups, rows and widget keys the screen builds; every text it names
 * has its English line; and the column, its plates, fields and buttons fit the panel at every supported screen width.
 */
class HeatControlColumnTest {
    private static final Measure M = Measure.fixed(6);
    private static Map<String, String> english;

    private static Map<String, String> english() throws java.io.IOException {
        if (english != null) return english;
        try (var in = HeatControlColumnTest.class.getResourceAsStream("/assets/icheme/lang/en_us.json")) {
            var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(java.util.Objects.requireNonNull(in), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var map = new java.util.HashMap<String, String>();
            for (var e : json.entrySet()) map.put(e.getKey(), e.getValue().getAsString());
            return english = map;
        }
    }

    /** The English lines, filled in as the game fills them; every key asked for is recorded, and a missing one too. */
    static final class Recording implements HeatControlColumn.Texts {
        final Set<String> asked = new TreeSet<>(), missing = new TreeSet<>();
        /** The keys' prefix: the fluid screens' by default, {@code gui.icheme.} for the dialogs (DialogColumns). */
        private final String prefix;

        Recording() {
            this("gui.icheme.fluid.");
        }

        Recording(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public String get(String key, Object... args) {
            String full = prefix + key;
            asked.add(full);
            String line;
            try {
                line = english().get(full);
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            if (line == null) {
                missing.add(full);
                return key;
            }
            // A line with no arguments reads as written, a bare "%" too ("Volume %"), as the game shows it.
            return args.length == 0 ? line : String.format(java.util.Locale.ROOT, line, args);
        }
    }

    static FluidView.Heat heat(String unit, String side, boolean paired, String actuator, @Nullable Double effort, @Nullable FluidView.Lines lines, List<FluidView.Port> ports) {
        boolean fans = unit.equals("AIR_COOLER"), burners = unit.equals("FIRED_HEATER");
        return new FluidView.Heat(unit, side, paired, 320, -1e6, fans ? 0.5 : null, fans ? 1e4 : null, burners ? 1.0 : null, burners ? 473.15 : null, burners ? 2e6 : null,
                unit.equals("EXCHANGER") ? 0.25 : null).with(actuator, effort, "NONE", ports, lines);
    }

    private static FluidView.Port port(String role, double flow) {
        return new FluidView.Port(role, 330.0, 2e5, flow, new double[3][2], new double[3]);
    }

    record Case(String name, HeatControlColumn.Input in) {
    }

    /** Every unit and side, every mode its list holds, as an editor and as a reader. */
    static List<Case> cases() {
        var out = new ArrayList<Case>();
        for (boolean edit : new boolean[]{true, false}) {
            for (var mode : HeatUnit.Mode.values()) {
                // COLUMN: no longer a player's mode (owner, 2026-12-01: "Automatic for columns"); the served sides follow.
                if (mode == HeatUnit.Mode.FIRING || mode == HeatUnit.Mode.COLUMN) continue;
                var applied = new HeatUnit.Control(mode, 330, 0, 0.25);
                for (var side : List.of("TUBE", "SHELL")) {
                    String actuator = mode == HeatUnit.Mode.RATIO ? "feed_valve" : "bypass";
                    out.add(new Case("exchanger " + side + " " + mode + (edit ? "" : " reader"), new HeatControlColumn.Input(heat("EXCHANGER", side, true, actuator, actuator.equals("feed_valve") ? null : 0.25, null, List.of()), applied, edit, true, mode, true, TemperatureUnit.CELSIUS)));
                }
                if (mode != HeatUnit.Mode.RATIO) {
                    out.add(new Case("air cooler " + mode, new HeatControlColumn.Input(heat("AIR_COOLER", "PROCESS", false, "fans", 0.5, null, List.of()), applied, edit, true, mode, true, TemperatureUnit.CELSIUS)));
                    // W7 (reading A86): a fan unit's Power group, its store shown.
                    out.add(new Case("air cooler powered " + mode, new HeatControlColumn.Input(heat("AIR_COOLER", "PROCESS", false, "fans", 0.5, null, List.of()), applied, edit, true, mode, true, TemperatureUnit.CELSIUS,
                            com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.KILOPASCAL, com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit.PER_SECOND, new DeviceColumn.Power("26.7", "534"))));
                    if (mode == HeatUnit.Mode.OFF)
                        out.add(new Case("air cooler still", new HeatControlColumn.Input(heat("AIR_COOLER", "PROCESS", false, "fans", 0.0, null, List.of()), applied, edit, true, mode, false, TemperatureUnit.CELSIUS)));
                    out.add(new Case("kettle tubes " + mode, new HeatControlColumn.Input(heat("KETTLE", "TUBE", true, "bypass", 0.1, null, List.of()), applied, edit, true, mode, true, TemperatureUnit.KELVIN)));
                }
            }
            // A side a column serves, its station complete and not: a condenser's water, a reboiler's utility (a kettle's tubes).
            for (var unit : List.of("EXCHANGER", "KETTLE"))
                for (var actuator : List.of("column_valve", "column"))
                    out.add(new Case(unit + " served " + actuator + (edit ? "" : " reader"), new HeatControlColumn.Input(heat(unit, "TUBE", true, actuator, null, null, List.of()),
                            new HeatUnit.Control(HeatUnit.Mode.OFF, 330, 0, 0.25), edit, true, HeatUnit.Mode.OFF, true, TemperatureUnit.KELVIN)));
            for (var side : List.of("CONVECTION", "RADIANT"))
                for (boolean on : new boolean[]{true, false})
                    out.add(new Case("heater " + side + (on ? " firing" : " out"), new HeatControlColumn.Input(heat("FIRED_HEATER", side, true, "burners", 0.7, null, List.of()), null, edit, false, HeatUnit.Mode.OFF, on, TemperatureUnit.CELSIUS)));
            out.add(new Case("kettle pool", new HeatControlColumn.Input(heat("KETTLE", "SHELL", true, "none", null, null, List.of()), null, edit, false, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS)));
            // The Deposit group (WP5, D16): with the unit's UA left, and without a UA known.
            var fouled = heat("EXCHANGER", "TUBE", true, "bypass", 0.25, null, List.of()).withFouling(5e-4);
            out.add(new Case("exchanger fouled" + (edit ? "" : " reader"), new HeatControlColumn.Input(fouled.withConductance(37_500.0, 50_000.0), new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 330, 0, 0), edit, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS)));
            out.add(new Case("exchanger fouled, no UA" + (edit ? "" : " reader"), new HeatControlColumn.Input(fouled, new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 330, 0, 0), edit, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS)));
        }
        return out;
    }

    /**
     * The owner's Control A (batch 2026-11-28-old-gui-removal): a side's controls stand on its Overview under its
     * readings, before its wall, which stays last; a pane that leads with the side selector keeps the one; at every width
     * the Overview's readings pane takes, every box and unit in line and one widget per key.
     */
    @Test
    void aSidesControlsStandOnItsOverviewUnderItsReadingsBeforeItsWall() {
        var texts = new Recording();
        for (var c : cases()) {
            // An air cooler and a fired heater place their own controls (CoolingOverview, FurnaceOverview).
            if (List.of("AIR_COOLER", "FIRED_HEATER").contains(c.in().heat().unit())) continue;
            var pane = new ArrayList<Column.Row>(HeatControlColumn.sideSelector(c.in(), texts));
            var readings = new Column.Group(texts.get("device_group.readings"), null, List.of(new Column.Reading("reading:temperature", "Temperature", "35.0", "°C", null)));
            var wall = new Column.Group(texts.get("device_group.integrity"), null, List.of(new Column.Line("72 % used", Palette.TEXT)));
            pane.add(readings);
            pane.add(wall);
            var rows = HeatControlColumn.overview(pane, c.in(), texts);
            assertEquals(wall, rows.getLast(), c.name() + ": the wall closes the pane");
            var controls = HeatControlColumn.rows(c.in(), texts);
            var side = HeatControlColumn.sideSelector(c.in(), texts);
            assertEquals(controls.subList(side.size(), controls.size()), rows.subList(rows.indexOf(readings) + 1, rows.size() - 1),
                    c.name() + ": the controls, less the selector the pane leads with, between the readings and the wall");
            long selectors = rows.stream().filter(r -> r instanceof Column.Buttons b && b.buttons().stream().anyMatch(x -> x.key().startsWith("side:"))).count();
            assertTrue(selectors <= 1, c.name() + ": one side selector");
            for (int w = 300; w <= 790; w += 7) {
                var area = VesselOverview.layout(w, 254).readings();
                var column = Column.place(VesselOverview.alignedUnits(rows), area.x(), area.y(), area.w(), M, Column.Metrics.COMPACT);
                DeviceColumnTest.assertInLine(column, c.name() + " at " + w);
                for (var p : column.rows()) {
                    for (var text : p.texts()) assertTrue(M.width(text) <= p.rect().w(), c.name() + " a text cut at " + w + ": " + text);
                    for (var slot : p.slots().values()) assertTrue(slot.inside(p.rect()) && slot.w() >= 40, c.name() + " a widget at " + w + ": " + slot);
                    if (p.row() instanceof Column.Group g) assertEquals(1, p.texts().size(), c.name() + " a plate in one line at " + w + ": " + g.title());
                }
                var keys = new HashSet<String>();
                for (var p : column.rows()) for (var key : p.slots().keySet()) assertTrue(keys.add(key), c.name() + " at " + w + ": one widget per key, " + key);
            }
        }
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void everyTextTheColumnNamesHasItsEnglishLine() {
        var texts = new Recording();
        for (var c : cases()) HeatControlColumn.rows(c.in(), texts);
        // The lines' notes, every status of both kinds.
        for (var status : List.of("NOT_VALIDATED", "CHECKED", "UNMETERED", "COMPLETE"))
            for (var mode : List.of(HeatUnit.Mode.OUTLET_TEMPERATURE, HeatUnit.Mode.RATIO)) {
                var lines = new FluidView.Lines(status, 1, List.of());
                HeatControlColumn.rows(new HeatControlColumn.Input(heat("EXCHANGER", "TUBE", true, "bypass", 0.2, lines, List.of()), new HeatUnit.Control(mode, 330, 0, 0), true, true, mode, true, TemperatureUnit.CELSIUS), texts);
            }
        assertEquals(Set.of(), texts.missing);
        assertTrue(texts.asked.size() > 30, "the cases ask for the column's texts: " + texts.asked.size());
    }

    /**
     * The Deposit group (WP5; decision D16 of batch 2026-11-16-fouling-corrosion): the side's deposit in m²K/kW and the
     * unit's UA left, its UA over its clean UA in % (37.5 of 50 kW/K: 75 %); the empty reading without both; readings
     * only, for an editor as for a reader (the Clean key is removed).
     */
    @Test
    void theDepositGroupReadsTheUaLeft() {
        var texts = new Recording();
        var heat = heat("EXCHANGER", "TUBE", true, "bypass", 0.25, null, List.of()).withFouling(5e-4);
        var control = new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 330, 0, 0);
        var group = HeatControlColumn.deposit(new HeatControlColumn.Input(heat.withConductance(37_500.0, 50_000.0), control, true, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS), texts);
        assertEquals(texts.get("heat_group.deposit"), group.title());
        var rf = (Column.Reading) group.rows().get(0);var left = (Column.Reading) group.rows().get(1);
        assertEquals(List.of("fouling:rf", "0.5", "m²K/kW"), List.of(rf.key(), rf.value(), rf.unit()));
        assertEquals(List.of("fouling:ua_left", texts.get("ua_left"), "75.0", "%", texts.get("ua_left.hint")), List.of(left.key(), left.label(), left.value(), left.unit(), left.hint()));
        assertEquals(2, group.rows().size(), "no Clean for an editor");
        var unknown = HeatControlColumn.deposit(new HeatControlColumn.Input(heat.withConductance(37_500.0, null), control, false, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS), texts);
        assertEquals("—", ((Column.Reading) unknown.rows().get(1)).value(), "no clean UA: the empty reading");
        assertEquals(2, unknown.rows().size(), "no Clean for a reader");
        assertEquals(java.util.Set.of(), texts.missing);
    }

    /** W7 (reading A86): a fan unit's draw in kW and FE per tick stands in a Power group of LED meters, last on the right; none without power. */
    @Test
    void aFanUnitsPowerIsAGroupOfMeters() {
        var texts = new Recording();
        var heat = heat("AIR_COOLER", "PROCESS", false, "fans", 0.5, null, List.of());
        var right = HeatControlColumn.rows(new HeatControlColumn.Input(heat, null, true, true, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS, com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.KILOPASCAL, com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit.PER_SECOND, new DeviceColumn.Power("26.7", "534")), texts);
        var power = (Column.Group) right.getLast();
        assertEquals(texts.get("device_group.power"), power.title());
        assertEquals(List.of("power:draw", "power:fe"), power.rows().stream().map(r -> ((Column.Reading) r).key()).toList());
        assertTrue(HeatControlColumn.rows(new HeatControlColumn.Input(heat, null, true, true, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS), texts).stream()
                .noneMatch(r -> r instanceof Column.Group g && g.title().equals(texts.get("device_group.power"))));
    }

    /** The column's order: the side selector, Control and Target, then Set point and what acts; a pool's note alone. */
    @Test
    void theSelectorControlAndTargetComeFirstThenTheSettingsAndWhatActs() {
        var texts = new Recording();
        var lines = new FluidView.Lines("CHECKED", 1, List.of());
        var in = new HeatControlColumn.Input(heat("EXCHANGER", "TUBE", true, "bypass", 0.25, lines, List.of()), new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 330, 0, 0), true, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
        var rows = HeatControlColumn.rows(in, texts);
        assertInstanceOf(Column.Buttons.class, rows.getFirst(), "the side selector heads the column");
        assertEquals(List.of(texts.get("heat_group.control"), texts.get("heat_group.target"), texts.get("heat_group.set_point"), texts.get("heat_acting.bypass")), groups(rows));
        assertEquals(List.of("side:0", "side:1", "power:on", "heatTemperature", "lowLimit", "check_lines"), keys(rows));
        var pool = new HeatControlColumn.Input(heat("KETTLE", "SHELL", true, "none", null, null, List.of()), null, true, false, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
        assertInstanceOf(Column.Paragraph.class, HeatControlColumn.rows(pool, texts).getLast(), "the pool's note closes the column");
    }

    /** Owner, 2026-10-28: an On and Off switch; owner, 2026-12-03: a Control mode group on an exchanger side alone, no duty mode. */
    @Test
    void eachSideHasItsSwitchItsTargetsAndItsSettings() {
        var texts = new Recording();
        // An exchanger's tube side held at its outlet: the switch at On, two targets (no Column: a column takes its sides
        // on its own, owner, 2026-12-01; no duty, owner, 2026-12-03), the outlet's set point.
        var tube = new HeatControlColumn.Input(heat("EXCHANGER", "TUBE", true, "bypass", 0.25, null, List.of()), new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 330, 0, 0), true, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
        var rows = HeatControlColumn.rows(tube, texts);
        assertEquals(List.of("target:outlet_temperature", "target:ratio"), choices(rows).stream().map(Column.Choice::action).toList());
        assertTrue(choices(rows).getFirst().selected());
        assertTrue(choices(rows).getFirst().hint().contains(texts.get("heat_actuator.bypass")), "a target's hover names what it works");
        assertEquals(List.of("side:0", "side:1", "power:on", "heatTemperature", "lowLimit"), keys(rows));
        assertEquals(List.of(true, false), latched(rows), "this side's button stands latched");
        assertEquals(List.of(false, true), active(rows), "the other side's button acts");
        assertTrue(selector(rows).on().latched() && selector(rows).target().active(), "On stands, Off acts");
        assertEquals("power:off", selector(rows).target().key());
        assertTrue(flat(rows).stream().anyMatch(r -> r instanceof Column.Bar b && b.share() == 0.25), "the internal bypass's effort");
        // Switched Off: no targets; the bypass by hand.
        var off = new HeatControlColumn.Input(tube.heat(), tube.applied(), true, true, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
        var offRows = HeatControlColumn.rows(off, texts);
        assertTrue(choices(offRows).isEmpty());
        assertEquals(List.of("side:0", "side:1", "power:on", "bypass", "lowLimit"), keys(offRows));
        assertTrue(selector(offRows).off().latched());
        assertEquals("power:on", selector(offRows).target().key());
        assertTrue(groups(offRows).contains(texts.get("heat_group.manual")));
        // The shell side held at a ratio: its own button is the second.
        var shell = new HeatControlColumn.Input(heat("EXCHANGER", "SHELL", true, "bypass", 0.0, null, List.of()), null, true, true, HeatUnit.Mode.RATIO, true, TemperatureUnit.CELSIUS);
        var shellRows = HeatControlColumn.rows(shell, texts);
        assertEquals(List.of(false, true), latched(shellRows));
        assertTrue(selector(shellRows).on().latched());
        assertEquals(List.of("side:0", "side:1", "power:on", "heatRatio", "lowLimit"), keys(shellRows));
        // An air cooler whose fans run at a fixed speed (a built cooler, mode OFF): the switch at On and its outlet's set
        // point, which Apply makes its control; no Control mode group, no selector, no bypass, no low limit.
        var cooler = new HeatControlColumn.Input(heat("AIR_COOLER", "PROCESS", false, "fans", 1.0, null, List.of()), null, true, true, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
        var coolerRows = HeatControlColumn.rows(cooler, texts);
        assertEquals(List.of("power:on", "heatTemperature"), keys(coolerRows), "no low limit: the target is the floor");
        assertTrue(selector(coolerRows).on().latched());
        assertTrue(choices(coolerRows).isEmpty(), "no Control mode group");
        assertFalse(groups(coolerRows).contains(texts.get("heat_group.target")));
        assertEquals(texts.get("heat_switch.fans_off.hint"), selector(coolerRows).target().hint());
        // Switched Off: the fans still, nothing to set.
        var still = HeatControlColumn.rows(new HeatControlColumn.Input(cooler.heat(), null, true, true, HeatUnit.Mode.OFF, false, TemperatureUnit.CELSIUS), texts);
        assertEquals(List.of("power:on"), keys(still));
        assertTrue(selector(still).off().latched());
        assertTrue(choices(still).isEmpty());
        // Held at its outlet: the same rows.
        var louvered = new HeatControlColumn.Input(heat("AIR_COOLER", "PROCESS", false, "louvers", 0.3, null, List.of()), null, true, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
        var louveredRows = HeatControlColumn.rows(louvered, texts);
        assertTrue(choices(louveredRows).isEmpty());
        assertEquals(List.of("power:on", "heatTemperature"), keys(louveredRows));
        // A kettle's tubes, switched on: their outlet's set point and the low limit, no Control mode group.
        var kettle = HeatControlColumn.rows(new HeatControlColumn.Input(heat("KETTLE", "TUBE", true, "bypass", 0.1, null, List.of()), null, true, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS), texts);
        assertTrue(choices(kettle).isEmpty());
        assertFalse(groups(kettle).contains(texts.get("heat_group.target")));
        assertEquals(List.of("side:0", "side:1", "power:on", "heatTemperature", "lowLimit"), keys(kettle));
        // A heater's coil: the switch is its burners; lit, the outlet's set point; no targets, no low limit.
        var coil = new HeatControlColumn.Input(heat("FIRED_HEATER", "RADIANT", true, "burners", 0.7, null, List.of()), null, true, false, HeatUnit.Mode.OFF, false, TemperatureUnit.CELSIUS);
        assertEquals(List.of("power:on"), keys(HeatControlColumn.rows(coil, texts)));
        var lit = new HeatControlColumn.Input(coil.heat(), null, true, false, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
        var litRows = HeatControlColumn.rows(lit, texts);
        assertEquals(List.of("power:on", "temperature"), keys(litRows));
        assertTrue(choices(litRows).isEmpty());
        assertFalse(groups(litRows).contains(texts.get("heat_group.target")), "a fired heater: no Control mode group");
        assertEquals(texts.get("heat_switch.burners_off.hint"), selector(litRows).target().hint());
        assertEquals(texts.get("heat_switch.burners_on.hint"), selector(litRows).on().hint());
        // The kettle's pool: the note, no switch or fields; nothing acts.
        var pool = new HeatControlColumn.Input(heat("KETTLE", "SHELL", true, "none", null, null, List.of()), null, true, false, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
        var poolRows = HeatControlColumn.rows(pool, texts);
        assertEquals(List.of("side:0", "side:1"), keys(poolRows));
        assertTrue(poolRows.stream().anyMatch(r -> r instanceof Column.Paragraph p && p.text().equals(texts.get("pool_note"))));
        assertTrue(flat(poolRows).stream().noneMatch(r -> r instanceof Column.Bar));
        // A reader: the switch stands where it is and acts on nothing; the reader's note.
        var reader = new HeatControlColumn.Input(cooler.heat(), null, false, true, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
        var readerRows = HeatControlColumn.rows(reader, texts);
        assertFalse(selector(readerRows).target().active());
        assertTrue(selector(readerRows).on().latched());
        assertTrue(readerRows.stream().anyMatch(r -> r instanceof Column.Paragraph p && p.text().equals(texts.get("reader_note"))));
        var readerHolding = new HeatControlColumn.Input(louvered.heat(), null, false, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
        assertTrue(choices(HeatControlColumn.rows(readerHolding, texts)).isEmpty());
        var exchangerReader = new HeatControlColumn.Input(tube.heat(), tube.applied(), false, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
        assertTrue(choices(HeatControlColumn.rows(exchangerReader, texts)).stream().allMatch(c -> c.action() == null), "a reader's targets act on nothing");
    }

    @Test
    void aRatioReadsItsMeasuredRatioAndOnlyIncompleteLinesTakeANote() {
        var texts = new Recording();
        var ports = List.of(port("TUBE_INLET", 3), port("TUBE_OUTLET", 3), port("SHELL_INLET", 6), port("SHELL_OUTLET", 6));
        var lines = new FluidView.Lines("COMPLETE", 0, List.of());
        var in = new HeatControlColumn.Input(heat("EXCHANGER", "TUBE", true, "feed_valve", null, lines, ports), new HeatUnit.Control(HeatUnit.Mode.RATIO, 0.5, 0, 0), true, true, HeatUnit.Mode.RATIO, true, TemperatureUnit.CELSIUS);
        var column = HeatControlColumn.rows(in, texts);
        var rows = flat(column);
        assertTrue(rows.stream().anyMatch(r -> r instanceof Column.Line l && l.text().equals(texts.get("heat_effort.feed_valve", "0.5"))), "tube feed 3 over shell feed 6");
        assertTrue(rows.stream().noneMatch(r -> r instanceof Column.Bar), "a ratio has no bar");
        assertTrue(rows.stream().noneMatch(r -> r instanceof Column.Paragraph), "complete lines: no note");
        assertTrue(groups(column).contains(texts.get("heat_acting.feed_valve")), "the plate names the real valve");
        assertEquals(List.of("side:0", "side:1", "power:on", "heatRatio", "lowLimit", "check_lines"), keys(column), "Check lines under the lines' note");
        var checked = new HeatControlColumn.Input(in.heat().with("none", null, "NONE", ports, new FluidView.Lines("CHECKED", 2, List.of())), in.applied(), true, true, HeatUnit.Mode.RATIO, true, TemperatureUnit.CELSIUS);
        var checkedRows = HeatControlColumn.rows(checked, texts);
        assertTrue(flat(checkedRows).stream().anyMatch(r -> r instanceof Column.Paragraph p && p.text().equals(texts.get("lines_note.ratio.checked", 2)) && p.colour() == Palette.WARN));
        assertTrue(groups(checkedRows).contains(texts.get("heat_group.lines")), "nothing acts: the lines' own group");
    }

    /**
     * U2, automatic (owner, 2026-12-01: "Automatic for columns"): a side a column serves offers no switch, mode or set point
     * (the column sets its flow, whatever the player's mode), whose Control says so; its feed's flow on the feed valve's
     * plate, and while its flow station is incomplete the station's own note under Lines. No side offers a Column mode.
     */
    @Test
    void aSideAColumnServesSetsNothingAndShowsTheFlowItsColumnSets() {
        var texts = new Recording();
        var ports = List.of(port("TUBE_INLET", 950.8), port("TUBE_OUTLET", 950.8), port("SHELL_INLET", 40), port("SHELL_OUTLET", 40));
        var lines = new FluidView.Lines("COMPLETE", 0, List.of());
        for (var mode : List.of(HeatUnit.Mode.OFF, HeatUnit.Mode.RATIO, HeatUnit.Mode.OUTLET_TEMPERATURE)) {
            var in = new HeatControlColumn.Input(heat("EXCHANGER", "TUBE", true, "column_valve", null, lines, ports), new HeatUnit.Control(mode, 330, 0, 0), true, true, mode, true, TemperatureUnit.CELSIUS);
            var column = HeatControlColumn.rows(in, texts);
            assertEquals(List.of("side:0", "side:1", "check_lines"), keys(column), "nothing to set in " + mode);
            assertTrue(choices(column).isEmpty(), "no mode");
            var control = control(column, texts);
            assertEquals(texts.get("heat_target.column.hint"), control.hint());
            assertEquals(List.of(new Column.Paragraph(texts.get("heat_served"), Palette.TEXT)), control.rows());
            assertTrue(flat(column).stream().anyMatch(r -> r instanceof Column.Line l && l.text().equals(texts.get("heat_effort.column_valve", "950.8"))), "the flow its column sets");
            assertTrue(groups(column).contains(texts.get("heat_acting.column_valve")));
        }
        var unserved = new HeatControlColumn.Input(heat("EXCHANGER", "TUBE", true, "feed_valve", null, lines, ports), new HeatUnit.Control(HeatUnit.Mode.RATIO, 1, 0, 0), true, true, HeatUnit.Mode.RATIO, true, TemperatureUnit.CELSIUS);
        assertEquals(List.of("outlet_temperature", "ratio"), HeatControlColumn.targets(unserved), "no Column mode");
        var checked = new HeatControlColumn.Input(heat("EXCHANGER", "TUBE", true, "column", null, new FluidView.Lines("CHECKED", 1, List.of()), ports), new HeatUnit.Control(HeatUnit.Mode.OFF, 0, 0, 0), true, true, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
        var rows = HeatControlColumn.rows(checked, texts);
        assertTrue(flat(rows).stream().anyMatch(r -> r instanceof Column.Paragraph p && p.text().equals(texts.get("lines_note.column.checked", 1))));
        assertTrue(groups(rows).contains(texts.get("heat_acting.column")), "its station's note under Flow station");
        assertTrue(flat(rows).stream().anyMatch(r -> r instanceof Column.Line l && l.text().equals(texts.get("heat_effort.column", "950.8"))), "the flow its line lets through");
        assertEquals(List.of("side:0", "side:1", "check_lines"), keys(rows));
    }

    /**
     * Stage 4a of batch 2026-11-10-column-failure-modes, automatic: a kettle's tubes a column serves as a reboiler's utility
     * set nothing, and their hint and lines note speak of the reboiler's utility, not water; unserved, they offer no Column mode.
     */
    @Test
    void aKettlesTubesAColumnServesAreAReboilersUtility() {
        var texts = new Recording();
        var ports = List.of(port("TUBE_INLET", 2.5), port("TUBE_OUTLET", 2.5));
        var off = new HeatControlColumn.Input(heat("KETTLE", "TUBE", true, "bypass", 0.1, null, List.of()), new HeatUnit.Control(HeatUnit.Mode.OUTLET_TEMPERATURE, 400, 0, 0), true, true, HeatUnit.Mode.OUTLET_TEMPERATURE, true, TemperatureUnit.CELSIUS);
        assertEquals(List.of(), HeatControlColumn.targets(off), "no Column mode, no Control mode group");
        var in = new HeatControlColumn.Input(heat("KETTLE", "TUBE", true, "column_valve", null, new FluidView.Lines("COMPLETE", 0, List.of()), ports), new HeatUnit.Control(HeatUnit.Mode.OFF, 0, 0, 0), true, true, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
        var column = HeatControlColumn.rows(in, texts);
        assertEquals(List.of("side:0", "side:1", "check_lines"), keys(column), "nothing to set");
        String hint = control(column, texts).hint();
        assertEquals(texts.get("heat_target.column_heating.hint"), hint, "the heating hint");
        assertTrue(hint.contains("utility") && !hint.contains("water"), hint);
        var checked = new HeatControlColumn.Input(in.heat().with("column", null, "NONE", ports, new FluidView.Lines("CHECKED", 1, List.of())), in.applied(), true, true, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
        String note = texts.get("lines_note.column_heating.checked", 1);
        assertTrue(flat(HeatControlColumn.rows(checked, texts)).stream().anyMatch(r -> r instanceof Column.Paragraph p && p.text().equals(note)), "the utility's lines note");
        assertTrue(note.contains("utility") && !note.contains("water"), note);
    }

    /** The Control group of {@code column}. */
    private static Column.Group control(List<Column.Row> column, Recording texts) {
        return column.stream().filter(Column.Group.class::isInstance).map(Column.Group.class::cast)
                .filter(g -> g.title().equals(texts.get("heat_group.control"))).findFirst().orElseThrow();
    }

    @Test
    void bothCoilsHaveTheSameReadingsFromEitherNozzle() {
        var t = new Recording();
        var ports = List.of(new FluidView.Port("CONVECTION_INLET", 323.15, 230000., 4, new double[3][0], new double[3]),
                new FluidView.Port("CONVECTION_OUTLET", 353.15, 200000., 4, new double[3][0], new double[3]));
        for (String side : List.of("RADIANT", "CONVECTION")) {
            boolean radiant = side.equals("RADIANT");
            var h = new FluidView.Heat("FIRED_HEATER", side, true, 350, radiant ? 700000 : 300000,
                    null, null, 1., 450., radiant ? 1000000. : null, null)
                    .with("burners", null, "NONE", ports, null)
                    .withPartnerCoil(new FluidView.Coil(radiant ? 300000 : 700000, radiant ? null : 1000000., null, null));
            var in = new HeatControlColumn.Input(h, null, false, false, HeatUnit.Mode.OFF, true, TemperatureUnit.CELSIUS);
            var readings = new java.util.HashMap<String,String>();
            for (var row : flat(HeatControlColumn.furnaceCoils(in,t)))
                if (row instanceof Column.Reading r) readings.put(r.key(), r.value());
            assertEquals("50.0", readings.get("convection:inlet"));
            assertEquals("230.0000", readings.get("convection:pin"));
            assertEquals("200.0000", readings.get("convection:pout"));
            assertEquals("30.0000", readings.get("convection:drop"));
            assertEquals("300.0", readings.get("convection:duty"));
            assertEquals("700.0", readings.get("radiant:duty"));
            assertEquals("—", readings.get("radiant:inlet"));
            assertTrue(HeatControlColumn.sideSelector(in,t).isEmpty());
        }
    }

    /** The rows, a group followed by its own rows. */
    private static List<Column.Row> flat(List<Column.Row> rows) {
        var out = new ArrayList<Column.Row>();
        for (var r : rows) {
            out.add(r);
            if (r instanceof Column.Group g) out.addAll(flat(g.rows()));
        }
        return out;
    }

    private static List<String> groups(List<Column.Row> rows) {
        return flat(rows).stream().filter(r -> r instanceof Column.Group).map(r -> ((Column.Group) r).title()).toList();
    }

    private static List<Column.Choice> choices(List<Column.Row> rows) {
        return flat(rows).stream().filter(r -> r instanceof Column.Choice).map(r -> (Column.Choice) r).toList();
    }

    private static List<Column.Button> buttons(List<Column.Row> rows) {
        return flat(rows).stream().filter(r -> r instanceof Column.Buttons).flatMap(r -> ((Column.Buttons) r).buttons().stream()).toList();
    }

    private static Column.Selector selector(List<Column.Row> rows) {
        return flat(rows).stream().filter(Column.Selector.class::isInstance).map(Column.Selector.class::cast).findFirst().orElseThrow();
    }

    private static List<Boolean> latched(List<Column.Row> rows) {
        return buttons(rows).stream().map(Column.Button::latched).toList();
    }

    private static List<Boolean> active(List<Column.Row> rows) {
        return buttons(rows).stream().map(Column.Button::active).toList();
    }

    private static List<String> keys(List<Column.Row> rows) {
        var keys = new ArrayList<String>();
        for (var r : flat(rows)) {
            if (r instanceof Column.Buttons b) for (var button : b.buttons()) keys.add(button.key());
            else if (r instanceof Column.Selector s) keys.add(s.key());
            else if (r instanceof Column.Field f) keys.add(f.key());
        }
        assertEquals(keys.size(), new HashSet<>(keys).size(), "widget keys are distinct");
        return keys;
    }
}
