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
    void airCoolerKeepsTheRotaryAndTwoModesWithAcceptedCoolingReadings() {
        var meters = meters(Kind.AIR_COOLER, cooler(.38), KEYS);
        var manual = airRows(meters, true, true, HeatUnit.Mode.OFF, KEYS);
        var selector = assertInstanceOf(Column.Selector.class, controls(manual).getFirst());
        assertTrue(selector.on().latched());
        assertEquals("power:off", selector.target().key());
        assertEquals(List.of("target:outlet_temperature", "target:fan_speed"), choices(manual).stream().map(Column.Choice::action).toList());
        assertTrue(choices(manual).getLast().selected());
        assertEquals(List.of("fans"), fields(manual));
        assertEquals(List.of("heat_group.control", "overview.cooling.key_data", "device_group.readings",
                "heat_acting.fans", "overview.cooling.fouling", "overview.corrosion"),
                manual.stream().map(Column.Group.class::cast).map(Column.Group::title).toList());
        assertEquals(List.of("reading:inlet_temperature", "reading:outlet_temperature", "reading:inlet_pressure", "reading:duty",
                        "reading:pressure_drop", "reading:fan_speed_actual", "reading:fan_power", "power:store",
                        "fouling:rf", "wall:rate", "wall:used", "wall:life"),
                readingKeys(manual));
        assertEquals("338.0", reading(manual, "reading:inlet_temperature").value());
        assertEquals("311.0", reading(manual, "reading:outlet_temperature").value());
        assertEquals("105.0000", reading(manual, "reading:inlet_pressure").value());
        assertEquals("kPa", reading(manual, "reading:inlet_pressure").unit());
        assertTrue(flatten(manual).stream().noneMatch(Column.Buttons.class::isInstance));
        assertEquals("38.0", reading(manual, "reading:fan_speed_actual").value());
        assertEquals("800.0", reading(manual, "reading:duty").value());

        var legacy = airRows(meters, true, true, HeatUnit.Mode.DUTY, KEYS);
        assertTrue(choices(legacy).stream().noneMatch(Column.Choice::selected));
        assertTrue(fields(legacy).isEmpty());
        assertTrue(controls(legacy).stream().anyMatch(row -> row instanceof Column.Paragraph line
                && line.text().equals("overview.cooling.legacy_duty")));
        assertEquals(readingKeys(manual), readingKeys(legacy));

        var off = airRows(meters, true, false, HeatUnit.Mode.OFF, KEYS);
        assertTrue(choices(off).isEmpty());
        assertTrue(fields(off).isEmpty());
        assertTrue(assertInstanceOf(Column.Selector.class, controls(off).getFirst()).off().latched());

        var reader = airRows(meters, false, true, HeatUnit.Mode.OUTLET_TEMPERATURE, KEYS);
        assertEquals(List.of("heatTemperature"), fields(reader));
        assertTrue(choices(reader).stream().allMatch(choice -> choice.action() == null));
        var readerSwitch = assertInstanceOf(Column.Selector.class, controls(reader).getFirst());
        assertFalse(readerSwitch.off().active());
        assertFalse(readerSwitch.on().active());
        assertTrue(flatten(reader).stream().noneMatch(Column.Buttons.class::isInstance));
    }

    @Test
    void airCoolerTemperaturesUseOnlyMovingPortsFromCompletedIntervals() {
        var heat = cooler(0).heat();
        var initial = airRows(meters(Kind.AIR_COOLER, WAITING.withHeat(heat), KEYS),
                true, false, HeatUnit.Mode.OFF, KEYS);
        assertEquals("—", reading(initial, "reading:inlet_temperature").value());
        assertEquals("—", reading(initial, "reading:outlet_temperature").value());
        assertEquals("—", reading(initial, "reading:inlet_pressure").value());

        var missing = heat.with("none", null, "NONE", List.of(port("PROCESS_INLET", 338.0, 0),
                port("PROCESS_OUTLET", null, 1)), null);
        var noReading = airRows(meters(Kind.AIR_COOLER, acceptedView().withHeat(missing), KEYS),
                true, false, HeatUnit.Mode.OFF, KEYS);
        assertEquals("—", reading(noReading, "reading:inlet_temperature").value());
        assertEquals("—", reading(noReading, "reading:outlet_temperature").value());
        assertEquals("105.0000", reading(noReading, "reading:inlet_pressure").value());
    }

    @Test
    void onlyInducedDraftShowsFanControlsAndFillTemperaturesRequireSpray() {
        var induced = Kind.INDUCED_DRAFT_COOLING_TOWER;
        var natural = Kind.NATURAL_DRAFT_COOLING_TOWER;
        var auto = towerRows(induced, tower(induced, 8), true, true, KEYS);
        assertEquals("heat_group.control", assertInstanceOf(Column.Group.class, auto.getFirst()).title());
        assertEquals("overview.cooling.key_data", assertInstanceOf(Column.Group.class, auto.get(1)).title());
        assertEquals(List.of("towerTemperature"), fields(auto));
        assertEquals(List.of("tower:manual", "tower:auto"), choices(auto).stream().map(Column.Choice::action).toList());
        assertTrue(choices(auto).getLast().selected());
        assertEquals("309.0", reading(auto, "reading:inlet_temperature").value());
        assertEquals("301.0", reading(auto, "reading:outlet_temperature").value());
        assertEquals("105.0000", reading(auto, "reading:inlet_pressure").value());
        assertEquals("299.0", reading(auto, "reading:fill_outlet_temperature").value());
        assertEquals("300.0", reading(auto, "reading:tower_basin_temperature").value());
        assertEquals("48.0", reading(auto, "reading:fan_speed_actual").value());
        assertEquals("160.0", reading(auto, "reading:tower_cooling_duty").value());

        var manual = towerRows(induced, tower(induced, 0), true, false, KEYS);
        assertEquals(List.of("towerSpeed"), fields(manual));
        assertEquals("—", reading(manual, "reading:inlet_temperature").value());
        assertEquals("—", reading(manual, "reading:outlet_temperature").value());
        assertEquals("—", reading(manual, "reading:fill_outlet_temperature").value());
        assertEquals("—", reading(manual, "reading:inlet_pressure").value());
        assertEquals("0.0", reading(manual, "reading:tower_return").value());
        var waiting = towerRows(induced, WAITING, true, false, KEYS);
        assertEquals("—", reading(waiting, "reading:tower_return").value());
        assertEquals("—", reading(waiting, "reading:fan_speed_actual").value());

        var passive = towerRows(natural, tower(natural, 8), true, true, KEYS);
        assertTrue(choices(passive).isEmpty());
        assertTrue(fields(passive).isEmpty());
        assertTrue(flatten(passive).stream().noneMatch(Column.Selector.class::isInstance));
        assertEquals("overview.cooling.key_data", assertInstanceOf(Column.Group.class, passive.getFirst()).title());
        assertEquals(List.of("reading:inlet_temperature", "reading:outlet_temperature", "reading:inlet_pressure",
                "reading:fill_outlet_temperature", "reading:tower_basin_temperature", "reading:tower_cooling_duty", "reading:tower_return",
                "reading:tower_evaporation", "reading:tower_other_losses", "reading:bottom_pressure"), readingKeys(passive));
    }

    @Test
    void theCoolingRowsKeepTextAndUnitsInTheSharedPaneAndWidgetSlotsAcrossReadings() {
        var texts = new HeatControlColumnTest.Recording();
        var measure = Measure.fixed(6);
        var coolerBefore = airRows(meters(Kind.AIR_COOLER, cooler(.38), texts), true, true, HeatUnit.Mode.OUTLET_TEMPERATURE, texts);
        var coolerAfter = airRows(meters(Kind.AIR_COOLER, cooler(0).withPower(null), texts), true, true, HeatUnit.Mode.OUTLET_TEMPERATURE, texts);
        var legacy = airRows(meters(Kind.AIR_COOLER, cooler(.38), texts), true, true, HeatUnit.Mode.DUTY, texts);
        var induced = Kind.INDUCED_DRAFT_COOLING_TOWER;
        var natural = Kind.NATURAL_DRAFT_COOLING_TOWER;
        var fanTower = towerRows(induced, tower(induced, 8), true, true, texts);
        var naturalTower = towerRows(natural, tower(natural, 8), false, true, texts);
        for (int width = 300; width <= 790; width += 7) {
            int pane = CoolingOverview.layout(width, 254).readings().w();
            for (int available : new int[]{pane, pane - ScrollView.BAR - 4}) {
                for (var rows : List.of(coolerBefore, legacy, fanTower, naturalTower)) {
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
                        assertTrue(box.right() + 3 + Math.ceil(measure.width(unit) * placed.unitScale()) <= placed.rect().right(), placed.toString());
                    }
                }
                var before = Column.place(coolerBefore, 0, 0, available, measure, Column.Metrics.COMPACT).slots();
                var after = Column.place(coolerAfter, 0, 0, available, measure, Column.Metrics.COMPACT).slots();
                for (var key : List.of("power:on", "heatTemperature")) {
                    assertNotNull(before.get(key), key);
                    assertEquals(before.get(key), after.get(key), key);
                }
            }
        }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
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
        var outlet = new FluidView.VesselNozzle(new Position("world", 0, 0, 0), Direction.SOUTH, true, true,
                null, feed > 0 ? port("LIQUID", 301.0, feed - .07) : null);
        var tank = new FluidView.Tank(1, true, 0, 0, 2, 101_325.0, 105_000.0, VesselGeometry.prism(2, 1),
                null, List.of(outlet, inlet));
        var state = new FluidView.State(101_325, 300, 1, 1000, new double[]{0, 1, 0},
                new double[][]{{0, 0}, {0, 55_500}, {0, 0}}, SolidInventory.EMPTY, 2);
        return new FluidView(1, 1, 1, 1, "RUNNING", state, feed, List.of(), null, 5, List.of(), null)
                .withTank(tank).withTower(new FluidView.Tower(tower, new TowerExchange.Rates(fill, 10_000, 308, feed, "RUNNING")));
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

    private static List<Column.Row> airRows(DeviceMeters meters, boolean edit, boolean on, HeatUnit.Mode mode, HeatControlColumn.Texts texts) {
        return CoolingOverview.rows(Kind.AIR_COOLER, meters, new CoolingOverview.AirControls(edit, on, mode, "K"),
                null, meters.wall(KEYS), texts);
    }

    private static List<Column.Row> towerRows(Kind kind, FluidView view, boolean edit, boolean target, HeatControlColumn.Texts texts) {
        return CoolingOverview.rows(kind, meters(kind, view, texts), null, new CoolingOverview.TowerControls(edit, target, "K"), null, texts);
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
