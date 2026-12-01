package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.ExchangerFigure.Flow;
import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit.Mode;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExchangerOverviewTest {
    private static final Measure FONT = Measure.fixed(6);
    private static final HeatControlColumn.Texts KEYS = (key, args) -> key;
    private static final ExchangerOverview.Readings WAITING = new ExchangerOverview.Readings(null, null, null, null, null, null, null);
    private static final ExchangerOverview.Readings RUNNING = new ExchangerOverview.Readings(375.15, 419.95, 4.2,
            630_000.0, 22_000.0, .00018, new FluidView.Integrity(.012, .05, "sulfidation", null, "carbon_steel"));

    @Test
    void automaticTrimStaysOnTheFittedSideWhenInspectingTheOtherPassage() {
        var trim = new ExchangerOverview.Trim(Side.SHELL, true, true, Mode.OUTLET_TEMPERATURE, 1.08, .18, .55, null, null);
        var rows = rows(RUNNING, trim, KEYS);
        // Individual sections (owner, 2026-12-01): Tube, Shell and the fitted side's bypass; Corrosion last.
        assertEquals(List.of("overview.exchanger.trim", "overview.exchanger.tube", "overview.exchanger.shell", "overview.exchanger.shell_bypass",
                        "overview.exchanger.fouling", "overview.corrosion"),
                rows.stream().map(Column.Group.class::cast).map(Column.Group::title).toList());
        var controls = group(rows, 0);
        var selector = assertInstanceOf(Column.Selector.class, controls.getFirst());
        assertTrue(selector.on().latched());
        assertEquals("trim:manual", selector.target().key());
        assertEquals(new Column.Gap(4), controls.get(1));
        var modes = assertInstanceOf(Column.Buttons.class, controls.get(2)).buttons();
        assertEquals(List.of("trim:outlet_temperature", "trim:duty"), modes.stream().map(Column.Button::key).toList());
        assertTrue(modes.getFirst().latched());
        assertEquals(new Column.Gap(2), controls.get(3));
        var target = assertInstanceOf(Column.Field.class, controls.get(4));
        assertEquals("trimTemperature", target.key());
        assertEquals("overview.exchanger.shell_temperature", target.label());

        assertEquals(List.of("tube:inlet_temperature", "tube:outlet_temperature", "tube:flow", "tube:duty", "tube:pressure_drop"),
                group(rows, 1).stream().map(Column.Reading.class::cast).map(Column.Reading::key).toList());
        assertEquals(List.of("shell:inlet_temperature", "shell:outlet_temperature", "shell:flow", "shell:duty", "shell:pressure_drop"),
                group(rows, 2).stream().map(Column.Reading.class::cast).map(Column.Reading::key).toList());
        assertEquals(List.of("bypass:total", "bypass:mixed_temperature", "bypass:flow", "bypass:share", "bypass:cv1", "bypass:cv2"),
                group(rows, 3).stream().map(Column.Reading.class::cast).map(Column.Reading::key).toList());
        assertEquals("146.8", reading(rows, "tube:outlet_temperature").value());
        assertEquals("22.0000", reading(rows, "tube:pressure_drop").value());
        assertEquals("552.0", reading(rows, "shell:flow").value(), "through the shell, the branch not counted");
        assertEquals("630.0", reading(rows, "tube:duty").value(), "signed (owner, 2026-12-01): the tubes take up 630 kW");
        assertEquals("-630.0", reading(rows, "shell:duty").value(), "the shell gives up 630 kW");
        assertEquals("duty.cooled", reading(rows, "shell:duty").hint());
        assertEquals("690.0", reading(rows, "bypass:total").value(), "the whole stream at the inlet tee");
        assertEquals("142.0", reading(rows, "bypass:mixed_temperature").value());
        assertEquals("64.8", reading(rows, "bypass:flow").value());
        assertEquals("18.0", reading(rows, "bypass:share").value());
        assertEquals(List.of("tube:wall:used", "tube:wall:rate", "shell:wall:used", "shell:wall:rate"),
                group(rows, 5).stream().map(Column.Reading.class::cast).map(Column.Reading::key).toList());
    }

    @Test
    void manualReaderAndMissingHardwareKeepTheirOwnControlsAndAcceptedReadings() {
        var trim = new ExchangerOverview.Trim(Side.TUBE, false, false, Mode.OFF, 0.0, null, null, "Dry", null);
        var rows = rows(WAITING, trim, KEYS);
        var controls = group(rows, 0);
        var selector = assertInstanceOf(Column.Selector.class, controls.getFirst());
        assertTrue(selector.off().latched());
        assertFalse(selector.target().active());
        var target = assertInstanceOf(Column.Field.class, controls.getLast());
        assertEquals("trimBypass", target.key());
        assertEquals("overview.exchanger.tube_share", target.label());
        assertEquals("0.0", reading(rows, "bypass:flow").value());
        assertEquals("—", reading(rows, "bypass:share").value());
        assertEquals("—", reading(rows, "tube:outlet_temperature").value());
        assertEquals("—", reading(rows, "tube:flow").value());
        assertEquals("—", reading(rows, "tube:pressure_drop").value());
        assertEquals("—", reading(rows, "bypass:total").value());
        assertEquals("—", reading(rows, "bypass:mixed_temperature").value());

        var unfitted = rows(WAITING, null, KEYS);
        assertEquals(List.of("overview.exchanger.tube", "overview.exchanger.shell", "overview.exchanger.fouling", "overview.corrosion"),
                unfitted.stream().map(Column.Group.class::cast).map(Column.Group::title).toList());
    }

    @Test
    void englishPlatesAndSlotsFitAtEveryOverviewWidth() {
        var texts = new HeatControlColumnTest.Recording();
        var cases = List.of(rows(WAITING, null, texts),
                rows(WAITING, new ExchangerOverview.Trim(Side.TUBE, true, false, Mode.OFF, null, null, null, null, null), texts),
                rows(RUNNING, new ExchangerOverview.Trim(Side.SHELL, false, true, Mode.DUTY, 1.08, .18, 1.0, null, 0.0), texts),
                rows(RUNNING, new ExchangerOverview.Trim(Side.TUBE, true, true, Mode.OUTLET_TEMPERATURE, 1.08, .18, .55, null, .7), texts));
        for (int width = 300; width <= 790; width += 7) {
            var layout = ExchangerOverview.layout(width, 254);
            assertEquals(layout.compact(), layout.readings().equals(layout.figure()));
            assertFalse(layout.figure().overlaps(layout.composition()));
            for (var rows : cases) {
                for (int doorWidth : new int[]{layout.readings().w(), layout.readings().w() - ScrollView.BAR - 4}) {
                    var column = Column.place(rows, 0, 0, doorWidth, FONT, Column.Metrics.COMPACT);
                    column.slots();
                    Integer valueX = null;
                    for (var placed : column.rows()) {
                        if (placed.row() instanceof Column.Group) assertEquals(1, placed.texts().size());
                        else assertTrue(placed.rect().inside(column.bounds()));
                        if (placed.row() instanceof Column.Selector || placed.row() instanceof Column.Buttons) {
                            for (var slot : placed.slots().values()) {
                                assertTrue(slot.inside(placed.rect()));
                                assertTrue(slot.w() >= 40);
                            }
                        }
                        String unit = switch (placed.row()) {
                            case Column.Field field -> field.unit();
                            case Column.Reading reading -> reading.unit();
                            default -> null;
                        };
                        if (unit == null) continue;
                        var box = placed.slots().values().iterator().next();
                        if (valueX == null) valueX = box.x();
                        assertEquals(valueX.intValue(), box.x());
                        assertEquals(unit, placed.texts().getLast());
                        assertTrue(box.right() + 3 + placed.unitWidth(FONT) <= placed.rect().right());
                    }
                }
            }
        }
        assertEquals(Set.of(), texts.missing);
    }

    @Test
    void tieInSelectionAndBranchHoversAreDistinctForBothInstallations() {
        var area = new Rect(5, 20, 124, 120);
        var ports = List.of(connection("tube_in", Side.TUBE, true), connection("tube_out", Side.TUBE, false),
                connection("shell_in", Side.SHELL, true), connection("shell_out", Side.SHELL, false));
        for (var side : List.of(Side.TUBE, Side.SHELL)) {
            var branch = new ExchangerFigure.Branch(side, Flow.IDLE, List.of("nozzle inlet"), List.of("nozzle outlet"),
                    List.of("splitter"), List.of("mixer"), List.of("valve"), List.of("meter"), List.of("exchanger valve"));
            var layout = ExchangerFigure.layout(area, new ExchangerFigure.Input(ports, branch), FONT);
            assertEquals("tube_in", layout.hit(42, 114));
            assertEquals("tube_out", layout.hit(42, 46));
            assertEquals("shell_in", layout.hit(91, 46));
            assertEquals("shell_out", layout.hit(76, 114));
            assertEquals(List.of("tube_in"), layout.tip(42, 114));
            int inlet = side == Side.TUBE ? 42 : 91;
            int sign = side == Side.TUBE ? 1 : -1;
            int rail = side == Side.TUBE ? 23 : 111;
            assertEquals(List.of("nozzle inlet"), layout.tip(inlet, 80 + sign * 11));
            assertEquals(List.of("splitter"), layout.tip(inlet, 80 + sign * 21));
            assertEquals(List.of("exchanger valve"), layout.tip(inlet, 80 + sign * 16));
            assertEquals(List.of("valve"), layout.tip(rail, 80 - sign * 20));
            assertEquals(List.of("meter"), layout.tip(rail, 87));
            assertNull(layout.hit(inlet, 80 + sign * 21));
        }
        var unfitted = ExchangerFigure.layout(area, new ExchangerFigure.Input(ports, null), FONT);
        assertEquals(List.of(), unfitted.tip(23, 74));
        assertEquals(List.of(), unfitted.tip(111, 74));
    }

    @Test
    void pairedTrimPresentsBothActualValvePositionsAndTheirSeparateHoverTargets() {
        var trim = new ExchangerOverview.Trim(Side.SHELL, true, true, Mode.OUTLET_TEMPERATURE, 1.08, .18, .55, null, .7);
        var rows = rows(RUNNING, trim, KEYS);
        assertEquals("70.0", reading(rows, "bypass:cv1").value());
        assertEquals("55.0", reading(rows, "bypass:cv2").value());

        var ports = List.of(connection("tube_in", Side.TUBE, true), connection("tube_out", Side.TUBE, false),
                connection("shell_in", Side.SHELL, true), connection("shell_out", Side.SHELL, false));
        var branch = new ExchangerFigure.Branch(Side.SHELL, Flow.IN, List.of("nozzle inlet"), List.of("nozzle outlet"),
                List.of("splitter"), List.of("mixer"), List.of("CV2"), List.of("meter"), List.of("CV1"));
        var layout = ExchangerFigure.layout(new Rect(5, 20, 124, 120), new ExchangerFigure.Input(ports, branch), FONT);
        assertEquals(List.of("CV1"), layout.tip(91, 64));
        assertEquals(List.of("CV2"), layout.tip(111, 100));
        assertNull(layout.hit(91, 64));
        assertNull(layout.hit(111, 100));
    }

    @Test
    void compactDiagramKeepsEveryPairedHitTargetAndItsFullLabel() {
        var ports = java.util.Arrays.stream(com.wormzjl.icheme.science.equipment.ExchangerPlantPorts.Id.values()).map(id -> {
            String title = id.name() + " · " + (id.side() == Side.TUBE ? "Tube" : "Shell") + (id.inlet() ? " inlet" : " outlet");
            return new ExchangerFigure.Connection(id.name(), id.side(), id.inlet(), Flow.UNAVAILABLE, title, List.of(title), true);
        }).toList();
        var branch = new ExchangerFigure.Branch(Side.TUBE, Flow.IN, List.of("nozzle inlet"), List.of("nozzle outlet"),
                List.of("splitter"), List.of("mixer"), List.of("CV2"), List.of("meter"), List.of("CV1"));
        var area = new Rect(0, 0, 118, 73);
        var layout = ExchangerFigure.layout(area, new ExchangerFigure.Input(ports, branch), FONT);
        var hits = new java.util.HashMap<String, List<String>>();
        var hovers = new java.util.HashSet<List<String>>();
        for (int y = area.y(); y < area.bottom(); y++) {
            for (int x = area.x(); x < area.right(); x++) {
                var hit = layout.hit(x, y);
                var tip = layout.tip(x, y);
                if (hit != null) hits.put(hit, tip);
                hovers.add(tip);
            }
        }
        assertEquals(Set.of("T1", "T2", "S1", "S2"), hits.keySet());
        for (var port : ports) assertEquals(List.of(port.label()), hits.get(port.key()));
        assertTrue(hovers.containsAll(List.of(List.of("CV1"), List.of("CV2"))));
    }

    @Test
    void acceptedFlowDirectionCanReverseAndDistinguishesZeroFromWaiting() {
        assertEquals(Flow.IN, Flow.at(true, 2.0));
        assertEquals(Flow.OUT, Flow.at(false, 2.0));
        assertEquals(Flow.OUT, Flow.at(true, -2.0));
        assertEquals(Flow.IN, Flow.at(false, -2.0));
        assertEquals(Flow.IDLE, Flow.at(true, 0.0));
        assertEquals(Flow.UNAVAILABLE, Flow.at(true, null));
    }

    private static ExchangerFigure.Connection connection(String key, Side side, boolean inlet) {
        return new ExchangerFigure.Connection(key, side, inlet, Flow.IDLE, key, List.of(key));
    }

    /** The shell's readings: 11.5 kg/s through it, cooled 630 kW. */
    private static final ExchangerOverview.Readings SHELL = new ExchangerOverview.Readings(437.15, 410.15, 9.2,
            -630_000.0, 31_000.0, .00009, new FluidView.Integrity(.03, .11, "uniform", null, "carbon_steel"));

    /** Both sides as {@code readings} gives them (the tube's; the shell's running or waiting), the whole stream where a bypass is fitted. */
    private static List<Column.Row> rows(ExchangerOverview.Readings readings, ExchangerOverview.Trim trim, HeatControlColumn.Texts texts) {
        var stream = trim == null ? null : new ExchangerOverview.Stream(readings == WAITING ? null : 11.5, readings == WAITING ? null : 415.15);
        return ExchangerOverview.rows(new ExchangerOverview.Input(readings, readings == WAITING ? WAITING : SHELL, stream, trim,
                TemperatureUnit.CELSIUS, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE), texts);
    }

    private static List<Column.Row> group(List<Column.Row> rows, int index) {
        return ((Column.Group) rows.get(index)).rows();
    }

    private static Column.Reading reading(List<Column.Row> rows, String key) {
        return rows.stream().map(Column.Group.class::cast).flatMap(group -> group.rows().stream())
                .filter(Column.Reading.class::isInstance).map(Column.Reading.class::cast)
                .filter(row -> row.key().equals(key)).findFirst().orElseThrow();
    }
}
