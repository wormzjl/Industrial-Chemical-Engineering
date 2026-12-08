package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.fluid.network.CoolingTower;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.PhasePort;
import com.wormzjl.icheme.science.fluid.network.TowerExchange;
import com.wormzjl.icheme.science.fluid.network.TowerTransfer;
import com.wormzjl.icheme.science.fluid.network.VesselGeometry;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CoolingOverviewTest {
    private static final HeatControlColumn.Texts KEYS = (key, args) -> key;
    private static final FluidView WAITING = new FluidView(1, 1, 1, 1, "WAITING", null, 0, List.of());

    @Test
    void airCoolerKeepsTheRotaryAndItsOutletWithAcceptedCoolingReadings() {
        var meters = meters(Kind.AIR_COOLER, cooler(.38), KEYS);
        var manual = airRows(meters, true, true, KEYS);
        var selector = assertInstanceOf(Column.Selector.class, controls(manual).getFirst());
        assertTrue(selector.on().latched());
        assertEquals("power:off", selector.target().key());
        assertTrue(choices(manual).isEmpty(), "no Control mode group (owner, 2026-12-03)");
        assertEquals(List.of("heatTemperature"), fields(manual), "On: the outlet's set point");
        assertEquals(List.of("heat_group.control", "overview.cooling.key_data", "device_group.readings",
                "heat_acting.fans", "overview.cooling.fouling", "overview.corrosion"),
                manual.stream().map(Column.Group.class::cast).map(Column.Group::title).toList());
        assertEquals(List.of("reading:inlet_temperature", "reading:outlet_temperature", "reading:flow", "reading:inlet_pressure", "reading:duty",
                        "reading:pressure_drop", "reading:fan_speed_actual", "reading:fan_power",
                        "fouling:rf", "wall:rate", "wall:used", "wall:life"),
                readingKeys(manual));
        assertEquals("338.0", reading(manual, "reading:inlet_temperature").value());
        assertEquals("311.0", reading(manual, "reading:outlet_temperature").value());
        assertEquals("105.0000", reading(manual, "reading:inlet_pressure").value());
        assertEquals("kPa", reading(manual, "reading:inlet_pressure").unit());
        assertTrue(flatten(manual).stream().noneMatch(Column.Buttons.class::isInstance));
        assertEquals("38.0", reading(manual, "reading:fan_speed_actual").value());
        assertEquals("-800.0", reading(manual, "reading:duty").value(), "signed: the process stream gives up 800 kW");

        var off = airRows(meters, true, false, KEYS);
        assertTrue(choices(off).isEmpty());
        assertTrue(fields(off).isEmpty());
        assertTrue(assertInstanceOf(Column.Selector.class, controls(off).getFirst()).off().latched());

        var reader = airRows(meters, false, true, KEYS);
        assertEquals(List.of("heatTemperature"), fields(reader));
        assertTrue(choices(reader).isEmpty());
        var readerSwitch = assertInstanceOf(Column.Selector.class, controls(reader).getFirst());
        assertFalse(readerSwitch.off().active());
        assertFalse(readerSwitch.on().active());
        assertTrue(flatten(reader).stream().noneMatch(Column.Buttons.class::isInstance));
    }

    @Test
    void airCoolerTemperaturesUseOnlyMovingPortsFromCompletedIntervals() {
        var heat = cooler(0).heat();
        var initial = airRows(meters(Kind.AIR_COOLER, WAITING.withHeat(heat), KEYS),
                true, false, KEYS);
        assertEquals("—", reading(initial, "reading:inlet_temperature").value());
        assertEquals("—", reading(initial, "reading:outlet_temperature").value());
        assertEquals("—", reading(initial, "reading:inlet_pressure").value());

        var missing = heat.with("none", null, "NONE", List.of(port("PROCESS_INLET", 338.0, 0),
                port("PROCESS_OUTLET", null, 1)), null);
        var noReading = airRows(meters(Kind.AIR_COOLER, acceptedView().withHeat(missing), KEYS),
                true, false, KEYS);
        assertEquals("—", reading(noReading, "reading:inlet_temperature").value());
        assertEquals("—", reading(noReading, "reading:outlet_temperature").value());
        assertEquals("105.0000", reading(noReading, "reading:inlet_pressure").value());
    }

    @Test
    void bothTowerTypesGroupTheThreeTemperaturesAndPhysicalBasinReadings() {
        var induced = Kind.INDUCED_DRAFT_COOLING_TOWER;
        var natural = Kind.NATURAL_DRAFT_COOLING_TOWER;
        for (var kind : List.of(induced, natural)) {
            var rows = towerRows(kind, tower(kind, 8), true, KEYS);
            var thermal = group(rows, "overview.cooling.thermal");
            assertEquals(List.of("inlet_temperature", "overview.cooling.fill_outlet_temperature", "tower_basin_temperature"),
                    thermal.rows().stream().map(Column.Reading.class::cast).map(Column.Reading::label).toList());
            assertEquals("309.0", reading(rows, "reading:inlet_temperature").value(), "accepted spray nozzle");
            assertEquals("299.0", reading(rows, "reading:fill_outlet_temperature").value(), "water leaving the fill");
            assertEquals("300.0", reading(rows, "reading:tower_basin_temperature").value(), "stored water in the basin");
            var basin = group(rows, "overview.cooling.basin");
            assertEquals(List.of("reading:basin_fill", "reading:inlet_flow", "reading:outlet_flow"),
                    basin.rows().stream().map(Column.Reading.class::cast).map(Column.Reading::key).toList());
            assertEquals("50.0", reading(rows, "reading:basin_fill").value());
            assertEquals("%", reading(rows, "reading:basin_fill").unit());
            assertEquals("480.0", reading(rows, "reading:inlet_flow").value());
            assertEquals("375.0", reading(rows, "reading:outlet_flow").value(), "the external draw needn't match flow from the fill");
            assertEquals("kg/min", reading(rows, "reading:inlet_flow").unit());
            assertEquals("kg/min", reading(rows, "reading:outlet_flow").unit());
            assertEquals("-160.0", reading(rows, "reading:tower_cooling_duty").value(), "signed: the water gives up 160 kW");
            assertTrue(readingKeys(rows).containsAll(List.of("reading:tower_evaporation", "reading:tower_other_losses")));
            for (var key : List.of("reading:outlet_temperature", "reading:inlet_pressure", "reading:bottom_pressure",
                    "reading:tower_return", "power:store")) assertFalse(readingKeys(rows).contains(key), key);
        }

        var auto = towerRows(induced, tower(induced, 8), true, KEYS);
        assertEquals(List.of("heat_group.control", "overview.cooling.thermal", "overview.cooling.basin", "device_group.readings",
                "heat_acting.fans"), auto.stream().map(Column.Group.class::cast).map(Column.Group::title).toList());
        assertEquals(List.of("towerTemperature"), fields(auto));
        assertTrue(choices(auto).isEmpty());
        var setpoint = assertInstanceOf(Column.Field.class, group(auto, "heat_group.control").rows().getFirst());
        assertEquals("tower_auto", setpoint.label());
        assertEquals("tower_auto.hint", setpoint.hint());
        assertEquals("K", setpoint.unit());
        assertEquals("48.0", reading(auto, "reading:fan_speed_actual").value());

        var reader = towerRows(induced, tower(induced, 8), false, KEYS);
        assertTrue(fields(reader).isEmpty());
        var target = reading(reader, "reading:tower_target");
        assertEquals("tower_auto", target.label());
        assertEquals("299.0", target.value());
        assertEquals("K", target.unit());

        var passive = towerRows(natural, tower(natural, 8), true, KEYS);
        assertTrue(choices(passive).isEmpty());
        assertTrue(fields(passive).isEmpty());
        assertTrue(flatten(passive).stream().noneMatch(Column.Selector.class::isInstance));
        assertEquals(List.of("overview.cooling.thermal", "overview.cooling.basin", "device_group.readings"),
                passive.stream().map(Column.Group.class::cast).map(Column.Group::title).toList());
    }

    @Test
    void towerReadingsDistinguishAcceptedZeroFromUnavailableSamples() {
        var induced = Kind.INDUCED_DRAFT_COOLING_TOWER;
        var stopped = tower(induced, 0);
        var idle = towerRows(induced, stopped, true, KEYS);
        assertEquals("—", reading(idle, "reading:inlet_temperature").value());
        assertEquals("—", reading(idle, "reading:fill_outlet_temperature").value());
        assertEquals("300.0", reading(idle, "reading:tower_basin_temperature").value());
        assertEquals("50.0", reading(idle, "reading:basin_fill").value());
        assertEquals("0.0", reading(idle, "reading:inlet_flow").value());
        assertEquals("0.0", reading(idle, "reading:outlet_flow").value());

        var geometryOnly = WAITING.withTank(stopped.tank()).withOutlets(stopped.outlets());
        var waiting = towerRows(induced, geometryOnly, true, KEYS);
        for (var key : List.of("reading:inlet_temperature", "reading:fill_outlet_temperature", "reading:tower_basin_temperature",
                "reading:basin_fill", "reading:inlet_flow", "reading:outlet_flow", "reading:fan_speed_actual")) {
            assertEquals("—", reading(waiting, key).value(), key);
        }
        var empty = towerRows(induced, acceptedView().withTank(stopped.tank()), true, KEYS);
        assertEquals("0.0", reading(empty, "reading:basin_fill").value());
        assertEquals("—", reading(empty, "reading:tower_basin_temperature").value());
        assertEquals("—", reading(empty, "reading:outlet_flow").value(), "no published outlet connection");
    }

    @Test
    void theCoolingRowsKeepTextAndUnitsInTheSharedPaneAndWidgetSlotsAcrossReadings() {
        var texts = new HeatControlColumnTest.Recording();
        var measure = Measure.fixed(6);
        var coolerBefore = airRows(meters(Kind.AIR_COOLER, cooler(.38), texts), true, true, texts);
        var coolerAfter = airRows(meters(Kind.AIR_COOLER, cooler(0).withPower(null), texts), true, true, texts);
        var manual = airRows(meters(Kind.AIR_COOLER, cooler(.38), texts), true, true, texts);
        var induced = Kind.INDUCED_DRAFT_COOLING_TOWER;
        var natural = Kind.NATURAL_DRAFT_COOLING_TOWER;
        var fanTower = towerRows(induced, tower(induced, 8), true, texts);
        var naturalTower = towerRows(natural, tower(natural, 8), false, texts);
        var treated = waterRows(natural, treated(natural, .0008), true, List.of(), texts);
        var alarmed = waterRows(natural, treated(natural, .0008), true, List.of("HIGH DISSOLVED SOLIDS", "BLOWDOWN HELD"), texts);
        var treatedReader = waterRows(induced, treated(induced, null), false, List.of("BLOWDOWN HELD"), texts);
        for (int width = 300; width <= 790; width += 7) {
            int pane = CoolingOverview.layout(width, 254).readings().w();
            for (int available : new int[]{pane, pane - ScrollView.BAR - 4}) {
                for (var rows : List.of(coolerBefore, manual, fanTower, naturalTower, treated, alarmed, treatedReader)) {
                    var column = Column.place(rows, 0, 0, available, measure, Column.Metrics.COMPACT);
                    column.slots();
                    Integer valueX = null;
                    for (var placed : column.rows()) {
                        if (!(placed.row() instanceof Column.Group)) {
                            assertTrue(placed.rect().inside(column.bounds()), placed.toString());
                        }
                        if (placed.row() instanceof Column.Group) assertEquals(1, placed.texts().size(), placed.toString());
                        for (var line : placed.texts()) assertTrue(measure.width(line) <= placed.rect().w(), line);
                        String unit = switch (placed.row()) {
                            case Column.Field field -> field.unit();
                            case Column.Reading meter -> meter.unit();
                            default -> null;
                        };
                        if (unit == null) continue;
                        var box = placed.slots().values().iterator().next();
                        if (valueX == null) valueX = box.x();
                        assertEquals(valueX.intValue(), box.x(), placed.toString());
                        assertEquals(unit, placed.texts().getLast(), placed.toString());
                        assertTrue(box.right() + 3 + placed.unitWidth(measure) <= placed.rect().right(), placed.toString());
                    }
                }
                var before = Column.place(coolerBefore, 0, 0, available, measure, Column.Metrics.COMPACT).slots();
                var after = Column.place(coolerAfter, 0, 0, available, measure, Column.Metrics.COMPACT).slots();
                for (var key : List.of("power:on", "heatTemperature")) {
                    assertNotNull(before.get(key), key);
                    assertEquals(before.get(key), after.get(key), key);
                }
                var quiet = Column.place(treated, 0, 0, available, measure, Column.Metrics.COMPACT).slots();
                var loud = Column.place(alarmed, 0, 0, available, measure, Column.Metrics.COMPACT).slots();
                assertNotNull(quiet.get(CoolingOverview.TOWER_TDS));
                assertEquals(quiet.get(CoolingOverview.TOWER_TDS), loud.get(CoolingOverview.TOWER_TDS), "alarms never move the entry");
            }
        }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    @Test
    void aTowerShowsItsWaterTreatmentWithTheBlowdownTargetEntryAndTheControllersLine() {
        var natural = Kind.NATURAL_DRAFT_COOLING_TOWER;
        var editor = waterRows(natural, treated(natural, .0008), true, List.of("HIGH DISSOLVED SOLIDS"), KEYS);
        var water = group(editor, "overview.cooling.water_treatment");
        assertSame(water, editor.getFirst(), "above every live row, so no reading moves the entry");
        assertEquals(List.of(CoolingOverview.TOWER_TDS), fields(List.of(water)), "an editor types the target");
        var held = water.rows().stream().filter(Column.Paragraph.class::isInstance).map(Column.Paragraph.class::cast).toList();
        assertEquals(2, held.size(), "the controller's line and the alarm");
        assertEquals("HIGH DISSOLVED SOLIDS", held.getLast().text());
        assertEquals(DeviceMeters.value(1300), reading(editor, "reading:tower_dissolved_solids").value(), "kg/kg in mg/kg");
        assertEquals("mg/kg", reading(editor, "reading:tower_dissolved_solids").unit());
        assertEquals(DeviceMeters.value(1.8), reading(editor, "reading:tower_makeup").value(), "0.03 kg/s per minute");
        assertEquals(DeviceMeters.value(.6), reading(editor, "reading:tower_blowdown").value(), "0.01 kg/s per minute");

        var reader = waterRows(Kind.INDUCED_DRAFT_COOLING_TOWER, treated(Kind.INDUCED_DRAFT_COOLING_TOWER, null), false, List.of(), KEYS);
        assertEquals("overview.cooling.water_treatment", assertInstanceOf(Column.Group.class, reader.get(1)).title(), "after the fan control");
        assertEquals(DeviceMeters.value(550), reading(reader, "meter:" + CoolingOverview.TOWER_TDS).value(), "a reader sees the stored target");
        assertTrue(group(reader, "overview.cooling.water_treatment").rows().stream().noneMatch(Column.Paragraph.class::isInstance),
                "no controller line where no plan holds the target, and no alarm");
        assertTrue(towerRows(natural, tower(natural, 8), true, KEYS).stream().map(Column.Group.class::cast)
                .noneMatch(g -> g.title().equals("overview.cooling.water_treatment")), "no group without a published tower water");
    }

    private static FluidView treated(Kind kind, Double held) {
        var view = tower(kind, 8);
        return view.withTower(new FluidView.Tower(view.tower().specification(), view.tower().rates(),
                new FluidView.TowerWater(550e-6, held, .0013, .03, .01, List.of())));
    }

    private static List<Column.Row> waterRows(Kind kind, FluidView view, boolean edit, List<String> alarms,
                                              HeatControlColumn.Texts texts) {
        var control = kind == Kind.INDUCED_DRAFT_COOLING_TOWER ? new DeviceColumn.TowerControl(edit, "299.0", "K") : null;
        return CoolingOverview.rows(kind, meters(kind, view, texts), null, control, null,
                new CoolingOverview.WaterControls(edit, alarms), texts);
    }

    private static FluidView cooler(double fanSpeed) {
        var heat = new FluidView.Heat("AIR_COOLER", "PROCESS", false, 310, -800_000, fanSpeed, 5400.0,
                null, null, null, null).withFouling(.0006).withConductance(12_000.0, 14_000.0);
        heat = heat.with("fans", fanSpeed, "NONE", List.of(port("PROCESS_INLET", 338.0, 8),
                port("PROCESS_OUTLET", 311.0, 8)), null);
        return acceptedView().withHeat(heat).withPower(new FluidView.Power(7000, 350, .64, ""))
                .withIntegrity(new FluidView.Integrity(.12, .08, "", null, ""), null);
    }

    private static FluidView tower(Kind kind, double feed) {
        boolean induced = kind == Kind.INDUCED_DRAFT_COOLING_TOWER;
        var tower = induced ? CoolingTower.induced(10, 2, 1, 1) : CoolingTower.natural(40);
        double duty = feed > 0 ? 150_000 : 0;
        double[] losses = feed > 0 ? new double[]{.01, .06} : new double[2];
        var fill = new TowerTransfer.Result(299, losses, duty, duty, 10, induced ? 1300 : 0,
                induced ? .48 : 0, 300, .012);
        var inlet = new FluidView.VesselNozzle(new Position("world", 0, 4, 0), Direction.NORTH, true, true,
                feed > 0 ? port("SPRAY", 309.0, feed) : null, null);
        double outletFlow = feed > 0 ? 6.25 : 0;
        var outlet = new FluidView.VesselNozzle(new Position("world", 0, 0, 0), Direction.SOUTH, true, true,
                null, outletFlow > 0 ? port("LIQUID", 301.0, outletFlow) : null);
        var connections = List.of(
                new FluidView.Outlet(2, Direction.NORTH, PhasePort.SPRAY, 0.0 - feed, 0.0 - feed / .018, FluidView.Outlet.NONE, 0),
                new FluidView.Outlet(3, Direction.SOUTH, PhasePort.LIQUID, outletFlow, outletFlow / .018,
                        outletFlow > 0 ? 1 : FluidView.Outlet.NONE, 0));
        var tank = new FluidView.Tank(1, true, 0, 0, 2, 101_325.0, 105_000.0, VesselGeometry.prism(2, 1),
                null, List.of(outlet, inlet));
        var state = new FluidView.State(101_325, 300, 1, 1000, new double[]{0, 1, 0},
                new double[][]{{0, 0}, {0, 55_500}, {0, 0}}, SolidInventory.EMPTY, 2);
        return new FluidView(1, 1, 1, 1, "RUNNING", state, feed, List.of(), null, 5, List.of(), null)
                .withTank(tank).withOutlets(connections)
                .withTower(new FluidView.Tower(tower, new TowerExchange.Rates(fill, 10_000, 308, Math.max(0, feed - .25), "RUNNING")));
    }

    private static FluidView acceptedView() {
        return new FluidView(1, 1, 1, 1, "RUNNING", null, 8, List.of(), null, 5, List.of(), null);
    }

    private static FluidView.Port port(String role, Double temperature, double flow) {
        return new FluidView.Port(role, temperature, 105_000.0, flow,
                new double[][]{{0, 0}, {0, flow / .018}, {0, 0}}, new double[]{0, flow / 1000, 0});
    }

    private static DeviceMeters meters(Kind kind, FluidView view, HeatControlColumn.Texts texts) {
        var node = kind == Kind.AIR_COOLER ? TopologyCompiler.Kind.HEAT_SIDE : TopologyCompiler.Kind.RESERVOIR;
        var data = new DeviceMeters.Data(node, view, List.of("Ethanol", "Water"), List.of(.046, .018),
                true, null, kind.coolingTower(), List.of());
        return new DeviceMeters(data, null, DeviceMeters.PhaseRatioBasis.VOLUME, TemperatureUnit.KELVIN,
                PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, false, texts);
    }

    private static List<Column.Row> airRows(DeviceMeters meters, boolean edit, boolean on, HeatControlColumn.Texts texts) {
        return CoolingOverview.rows(Kind.AIR_COOLER, meters, new CoolingOverview.AirControls(edit, on, "K"),
                null, meters.wall(KEYS), texts);
    }

    private static List<Column.Row> towerRows(Kind kind, FluidView view, boolean edit, HeatControlColumn.Texts texts) {
        var control = kind == Kind.INDUCED_DRAFT_COOLING_TOWER ? new DeviceColumn.TowerControl(edit, "299.0", "K") : null;
        return CoolingOverview.rows(kind, meters(kind, view, texts), null, control, null, texts);
    }

    private static Column.Group group(List<Column.Row> rows, String title) {
        return rows.stream().map(Column.Group.class::cast).filter(group -> group.title().equals(title)).findFirst().orElseThrow();
    }

    private static List<Column.Row> controls(List<Column.Row> rows) {
        return assertInstanceOf(Column.Group.class, rows.getFirst()).rows();
    }

    private static List<Column.Row> flatten(List<Column.Row> rows) {
        return rows.stream().map(Column.Group.class::cast).flatMap(group -> group.rows().stream()).toList();
    }

    private static List<Column.Choice> choices(List<Column.Row> rows) {
        return flatten(rows).stream().filter(Column.Choice.class::isInstance).map(Column.Choice.class::cast).toList();
    }

    private static List<String> fields(List<Column.Row> rows) {
        return flatten(rows).stream().filter(Column.Field.class::isInstance).map(Column.Field.class::cast).map(Column.Field::key).toList();
    }

    private static List<Column.Reading> readings(List<Column.Row> rows) {
        return flatten(rows).stream().filter(Column.Reading.class::isInstance).map(Column.Reading.class::cast).toList();
    }

    private static List<String> readingKeys(List<Column.Row> rows) {
        return readings(rows).stream().map(Column.Reading::key).toList();
    }

    private static Column.Reading reading(List<Column.Row> rows, String key) {
        return readings(rows).stream().filter(reading -> reading.key().equals(key)).findFirst().orElseThrow();
    }
}
