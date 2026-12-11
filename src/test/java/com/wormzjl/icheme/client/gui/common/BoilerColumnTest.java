package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A boiler unit's pane (steam generation batch, WP8): one pane for every boiler kind; its set points lead, then on a fired or
 * electric drum its On and Off keys (boiler revision); the controller's line under each set point a plan holds; every text has its
 * English line; boxes in line and no text cut at every width the Overview's pane takes; no widget moves while the readings
 * change or before the first publication.
 */
public class BoilerColumnTest {
    private static final Measure M = Measure.fixed(6);
    static final BoilerColumn.Units UNITS = new BoilerColumn.Units() {
        public String pressure(double pascals) { return com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit.BAR.number(pascals); }
        public String pressureSymbol() { return "bar"; }
        public String temperature(double kelvin) { return String.format(java.util.Locale.ROOT, "%.1f", kelvin - 273.15); }
        public String temperatureSymbol() { return "°C"; }
        public String number(double value) { return DeviceMeters.value(value); }
        public String flow(double kgPerSecond) { return DeviceMeters.value(kgPerSecond * 3600); }
        public String flowSymbol() { return "kg/h"; }
    };

    /** A 5 t/h drum at its rated steam ({@code reading}), or before its first cycle; {@code held} a controller's plans. */
    static FluidView.Boiler page(String heater, boolean reading, FluidView.BoilerHeld held) {
        return page(heater, reading, held, true);
    }

    static FluidView.Boiler page(String heater, boolean reading, FluidView.BoilerHeld held, boolean on) {
        boolean fired = !heater.equals("PROCESS") && !heater.equals("COLUMN");
        return new FluidView.Boiler(heater, 10.2e5, 11.22e5, 3000e-6, on, 2.4, 1.56,
                reading ? 10.17e5 : null, reading ? 453.4 : null, reading ? 1.56 : null, reading ? 1.389 : null, reading ? 1.442 : null,
                reading ? .053 : null, reading && fired ? 3.26e6 : null, reading ? 2980e-6 : null, reading ? 12e-6 : null,
                reading && fired ? 553.0 : null, 4.2, .07, 5e-5, List.of(), held);
    }

    /** {@code page} with its safety valve's flow over the last cycle, kg/s. */
    private static FluidView.Boiler relieving(FluidView.Boiler p, double flow) {
        return new FluidView.Boiler(p.heater(), p.set(), p.high(), p.tdsTarget(), p.on(), p.height(), p.levelSet(), p.pressure(),
                p.temperature(), p.level(), p.steam(), p.feed(), p.blowdown(), p.firing(), p.tds(), p.hardness(), p.metalTemperature(),
                p.scaleKg(), p.scaleLoad(), p.resistance(), p.alarms(), p.held(), p.inventory(), p.supply(), flow);
    }

    private static List<Column.Row> setPoints(List<Column.Row> rows) {
        return ((Column.Group) rows.getFirst()).rows();
    }

    @Test
    void aFiredDrumLeadsWithItsSwitchThenItsTwoSetPointsAKettleWithTheSetPoints() {
        var texts = new HeatControlColumnTest.Recording();
        var fired = BoilerColumn.rows(page("FUEL", true, null), true, UNITS, texts);
        var rows = setPoints(fired);
        // No delivery pressure since batch 2026-12-11-boiler-one-pressure: the drum set and the target (were three entries).
        assertEquals(List.of(BoilerColumn.SET, BoilerColumn.TDS),
                rows.subList(1, 3).stream().map(r -> assertInstanceOf(Column.Field.class, r).key()).toList());
        // The switch first, as a furnace's burners and a cooler's fans: in view at the page's smallest size.
        var selector = assertInstanceOf(Column.Selector.class, rows.getFirst(), "the switch first");
        assertEquals(List.of(BoilerColumn.OFF, BoilerColumn.ON), List.of(selector.off().key(), selector.on().key()));
        assertEquals(texts.get("boiler_switch.fuel"), selector.title());
        assertTrue(selector.on().latched() && !selector.on().active() && selector.off().active(), "on: Off is the key to press");
        assertEquals(3, rows.size(), "the switch and two set points (was 4 with the delivery pressure)");
        var kettle = BoilerColumn.rows(page("PROCESS", true, null), true, UNITS, texts);
        assertEquals(List.of(BoilerColumn.SET, BoilerColumn.TDS),
                setPoints(kettle).stream().map(r -> assertInstanceOf(Column.Field.class, r).key()).toList(), "a kettle has no switch");
        var reader = BoilerColumn.rows(page("ELECTRIC", true, null), false, UNITS, texts);
        assertTrue(setPoints(reader).subList(1, 3).stream().allMatch(Column.Reading.class::isInstance), "a reader sees meters");
        var shown = assertInstanceOf(Column.Selector.class, setPoints(reader).getFirst());
        assertFalse(shown.off().active() || shown.on().active(), "a reader cannot switch");
        assertEquals("3000.0", ((Column.Reading) setPoints(reader).get(2)).value(), "the target in mg/kg");
        // A queued switch shows the state it asks.
        var queued = assertInstanceOf(Column.Selector.class, setPoints(BoilerColumn.rows(page("SOLID", true, null), true, false, UNITS, texts)).getFirst());
        assertTrue(queued.off().latched() && queued.on().active(), "a queued Off shows Off");
        assertEquals(texts.get("boiler_switch.solid"), queued.title());
        assertEquals(List.of(texts.get("device_group.boiler_controls"), texts.get("device_group.boiler_drum"), texts.get("device_group.boiler_water"),
                texts.get("device_group.boiler_flows"), texts.get("device_group.boiler_scale")), fired.stream().map(r -> ((Column.Group) r).title()).toList());
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    /** A drum switched off says so on the status line, in its switch's words; the engine's words stand otherwise. */
    @Test
    void aSwitchedOffDrumsStatusSaysItIsOff() {
        var texts = new HeatControlColumnTest.Recording();
        assertEquals(texts.get("boiler_status.off.solid"), BoilerColumn.status(page("SOLID", true, null, false), "STEADY", texts));
        assertEquals(texts.get("boiler_status.off.fuel"), BoilerColumn.status(page("FUEL", true, null, false), "STEADY", texts));
        assertEquals(texts.get("boiler_status.off.electric"), BoilerColumn.status(page("ELECTRIC", true, null, false), "STEADY", texts));
        assertNull(BoilerColumn.status(page("FUEL", true, null, true), "STEADY", texts), "on: the engine's words");
        assertNull(BoilerColumn.status(page("PROCESS", true, null, false), "STEADY", texts), "a kettle has no switch");
        assertNull(BoilerColumn.status(page("FUEL", true, null, false), "HELD: the island waits", texts), "a hold first");
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    @Test
    void aControllersLineStandsUnderEachSetPointAPlanHolds() {
        var texts = new HeatControlColumnTest.Recording();
        var rows = setPoints(BoilerColumn.rows(page("FUEL", true, new FluidView.BoilerHeld(10.1e5, null)), true, UNITS, texts));
        assertInstanceOf(Column.Selector.class, rows.get(0), "the switch first");
        assertInstanceOf(Column.Paragraph.class, rows.get(2), "under the drum set (row 3 before the delivery pressure left)");
        assertInstanceOf(Column.Field.class, rows.get(3), "no line under the target");
        assertEquals(4, rows.size(), "was 5 with the delivery pressure");
        assertEquals(3, setPoints(BoilerColumn.rows(page("FUEL", true, null), true, UNITS, texts)).size(), "no plan, no line");
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    @Test
    void thePaneFitsAndKeepsItsWidgetsAtEveryWidth() {
        var texts = new HeatControlColumnTest.Recording();
        for (var heater : List.of("SOLID", "FUEL", "ELECTRIC", "PROCESS"))
            for (boolean edit : new boolean[]{true, false}) {
                // A fitted safety valve: its flow published at the first cycle, its meter there before it.
                var rows = BoilerColumn.rows(relieving(page(heater, true, new FluidView.BoilerHeld(10.1e5, 2500e-6)), .42), edit, null, true, UNITS, texts);
                var waitingRows = BoilerColumn.rows(page(heater, false, new FluidView.BoilerHeld(10.1e5, 2500e-6)), edit, null, true, UNITS, texts);
                String what = heater + (edit ? " editor" : " reader");
                for (int width = 300; width <= 790; width += 7) {
                    int available = VesselOverview.layout(width, 254).readings().w() - ScrollView.BAR - 4;
                    var column = Column.place(BoilerColumn.aligned(rows), 0, 0, available, M, Column.Metrics.COMPACT);
                    Integer x = null;
                    for (var placed : column.rows()) {
                        if (!(placed.row() instanceof Column.Reading || placed.row() instanceof Column.Field)) continue;
                        String unit = placed.row() instanceof Column.Reading r ? r.unit() : ((Column.Field) placed.row()).unit();
                        // A unit whole after its box, or broken at its slash there (mg/kg, µS/cm, m²K/kW); never cut.
                        var slot = placed.unitSlot();
                        if (slot != null) for (var line : placed.unitLines())
                            assertTrue(M.width(line) <= slot.w(), what + " a unit wider than its slot at " + width + ": " + unit);
                        else if (!unit.isEmpty()) assertTrue(placed.texts().subList(0, placed.lead()).contains(unit), what + " a unit lost: " + unit);
                        var labelBox = placed.slots().values().iterator().next();
                        if (labelBox.y() == placed.rect().y()) assertTrue(placed.lead() <= 2, what + " three lines beside a box: " + placed.texts());
                        for (var t : placed.texts()) assertTrue(M.width(t) <= placed.rect().w(), what + " a text cut at " + width + ": " + t);
                        var box = placed.slots().values().iterator().next();
                        if (x == null) x = box.x();
                        assertEquals(x, box.x(), what + " a box out of line at " + width + ": " + placed.row());
                    }
                    var waiting = Column.place(BoilerColumn.aligned(waitingRows), 0, 0, available, M, Column.Metrics.COMPACT);
                    assertEquals(column.rows().size(), waiting.rows().size(), what);
                    for (int i = 0; i < column.rows().size(); i++)
                        assertEquals(column.rows().get(i).slots(), waiting.rows().get(i).slots(), what + ": a widget moved at " + width);
                }
            }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    @Test
    void aReadingNotYetPublishedShowsADash() {
        var texts = new HeatControlColumnTest.Recording();
        var readings = new ArrayList<Column.Row>();
        for (var g : BoilerColumn.readings(page("FUEL", false, null), UNITS, texts)) readings.addAll(((Column.Group) g).rows());
        var drum = (Column.Reading) readings.getFirst();
        assertEquals("—", drum.value());
        assertEquals("4.2", DeviceMeters.value(4.2), "the scale is a fact, shown before the first cycle");
        assertTrue(readings.stream().anyMatch(r -> r instanceof Column.Reading reading && reading.key().equals("boiler:scale_load") && !reading.value().equals("—")));
    }
    /**
     * A shell boiler's heater shows what it fires with (after WP4): a solid heater's Fuel group after Controls (Open feeder,
     * D8; the item, the three slots' items, the time they last: 136 coal at 2.31 GJ and 12 MJ burning, 314.2 GJ over 3.26 MW / 0.75, 20.1 h), a
     * fuel heater's fuel flow (0.0767 kg/s, 276.1 kg/h) and an electric heater's store (1.8 GJ, 1800 MJ) under Flows; a kettle
     * none. Open feeder is an editor's key.
     */
    @Test
    void eachHeaterShowsWhatItFiresWith() {
        var texts = new HeatControlColumnTest.Recording();
        var solid = BoilerColumn.rows(supplied("SOLID", new FluidView.BoilerSupply("minecraft:coal", 64 + 64 + 8, (64 + 64 + 8) * 2.31e9, 12e6, null, null, null)), true, UNITS, texts);
        var fuel = (Column.Group) solid.get(1);
        assertEquals(texts.get("still_group.fuel"), fuel.title());
        var keys = assertInstanceOf(Column.Buttons.class, fuel.rows().getFirst()).buttons().stream().map(Column.Button::key).toList();
        assertEquals(List.of(BoilerColumn.OPEN_FEEDER), keys);
        // The three fuel slots' items (64, 64 and 8 coal) and their heat with the burning item's, 314.2 GJ over 3.26 MW / 0.75.
        assertEquals("136", reading(solid, "boiler:fuel_count").value());
        assertEquals("20.1", reading(solid, "boiler:fuel_left").value());
        var reader = (Column.Group) BoilerColumn.rows(supplied("SOLID", new FluidView.BoilerSupply("", 0, 0, 0, null, null, null)), false, UNITS, texts).get(1);
        assertFalse(((Column.Buttons) reader.rows().getFirst()).buttons().getFirst().active(), "a reader opens no feeder");
        var burner = BoilerColumn.rows(supplied("FUEL", new FluidView.BoilerSupply("", 0, 0, 0, 3.26e6 / .85 / 50e6, null, .5)), true, UNITS, texts);
        assertEquals("276.1", reading(burner, "boiler:fuel_flow").value());
        assertEquals("50.0", reading(burner, "boiler:fuel_buffer").value(), "the buffer's fill (D9)");
        var elements = BoilerColumn.rows(supplied("ELECTRIC", new FluidView.BoilerSupply("", 0, 0, 0, null, 1.8e9, null)), true, UNITS, texts);
        assertEquals("1800.0", reading(elements, "boiler:stored_energy").value());
        assertEquals("—", reading(BoilerColumn.rows(page("ELECTRIC", true, null), true, UNITS, texts), "boiler:stored_energy").value(), "no store read");
        var kettle = BoilerColumn.rows(page("PROCESS", true, null), true, UNITS, texts);
        for (String key : List.of("boiler:fuel_flow", "boiler:stored_energy", "boiler:fuel_count"))
            assertNull(find(kettle, key), "a kettle has no " + key);
        assertNull(find(burner, "boiler:stored_energy"));
        assertNull(find(elements, "boiler:fuel_flow"));
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    private static FluidView.Boiler supplied(String heater, FluidView.BoilerSupply supply) {
        var p = page(heater, true, null);
        return new FluidView.Boiler(p.heater(), p.set(), p.high(), p.tdsTarget(), p.on(), p.height(), p.levelSet(), p.pressure(),
                p.temperature(), p.level(), p.steam(), p.feed(), p.blowdown(), p.firing(), p.tds(), p.hardness(), p.metalTemperature(), p.scaleKg(),
                p.scaleLoad(), p.resistance(), p.alarms(), p.held(), null, supply);
    }

    private static Column.Reading find(List<Column.Row> rows, String key) {
        for (var row : rows)
            if (row instanceof Column.Group g) for (var r : g.rows()) if (r instanceof Column.Reading reading && reading.key().equals(key)) return reading;
        return null;
    }

    private static Column.Reading reading(List<Column.Row> rows, String key) {
        var found = find(rows, key);
        assertNotNull(found, key);
        return found;
    }
}
