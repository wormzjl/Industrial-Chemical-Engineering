package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.ScrollView;
import com.wormzjl.icheme.runtime.fluid.FluidView;
import com.wormzjl.icheme.science.display.DisplayUnit.FlowRateUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.PressureUnit;
import com.wormzjl.icheme.science.display.DisplayUnit.TemperatureUnit;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.HeatSides.Side;
import com.wormzjl.icheme.science.fluid.network.Burners;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FurnaceOverviewTest {
    private static final HeatControlColumn.Texts KEYS = (key, args) -> key;
    private static final FurnaceOverview.Controls ON = new FurnaceOverview.Controls(true, true, TemperatureUnit.CELSIUS);
    private static final FurnaceOverview.Controls OFF = new FurnaceOverview.Controls(true, false, TemperatureUnit.CELSIUS);
    private static final FluidView.Integrity RADIANT_WALL = new FluidView.Integrity(.2, .08, "", 120.0, "");
    private static final FluidView.Integrity CONVECTION_WALL = new FluidView.Integrity(.1, .01, "", null, "");
    private static final List<FluidView.Port> PORTS = List.of(
            port(Role.CONVECTION_INLET, 505.15, 520_000.0, 8),
            port(Role.CONVECTION_OUTLET, 540.15, 490_000.0, 8),
            port(Role.RADIANT_INLET, 550.15, 460_000.0, 12),
            port(Role.RADIANT_OUTLET, 665.15, 380_000.0, 12));

    @Test
    void burnerControlsKeepTheTargetVisibleWhileOffAndForReaders() {
        for (var controls : List.of(ON, OFF, new FurnaceOverview.Controls(false, true, TemperatureUnit.KELVIN))) {
            var rows = rows(null, controls, KEYS);
            assertEquals(List.of("heat_acting.burners", "heat_side.radiant", "heat_side.convection", "overview.furnace.coil_duty",
                    "overview.furnace.combustion", "overview.furnace.hydraulics", "overview.furnace.fouling",
                    "overview.corrosion"), rows.stream().map(Column.Group.class::cast).map(Column.Group::title).toList());
            var burners = assertInstanceOf(Column.Group.class, rows.getFirst());
            var selector = assertInstanceOf(Column.Selector.class, burners.rows().getFirst());
            assertEquals(controls.powerOn(), selector.on().latched());
            assertEquals(!controls.powerOn(), selector.off().latched());
            assertEquals(controls.canEdit(), selector.target().active());
            assertEquals(controls.powerOn() ? "power:off" : "power:on", selector.target().key());
            var field = assertInstanceOf(Column.Field.class, burners.rows().getLast());
            assertEquals("temperature", field.key());
            assertEquals(controls.temperatureUnit().symbol(), field.unit());
            assertEquals(List.of(field), contents(rows).stream().filter(Column.Field.class::isInstance).toList());
            assertTrue(contents(rows).stream().noneMatch(Column.Buttons.class::isInstance));
        }
    }

    @Test
    void bothCoilMenusShowTheSameReadingsInSelectedUnits() {
        var fuel = new FluidView.Fuel(.15, 40e6, 6e6, 7.5e6, 4800, List.of("LOW FUEL"));
        var radiant = rows(view(Side.RADIANT, PORTS, fuel), ON, KEYS);
        assertEquals(radiant, rows(view(Side.CONVECTION, PORTS, fuel), ON, KEYS));
        // Each coil's flow beside its temperatures (owner, 2026-12-01).
        assertEquals(List.of("reading:radiant_outlet", "reading:radiant_inlet", "reading:radiant_flow", "reading:convection_outlet",
                "reading:convection_inlet", "reading:convection_flow"), radiant.subList(1, 3).stream().flatMap(group -> ((Column.Group) group).rows().stream())
                .map(Column.Reading.class::cast).map(Column.Reading::key).toList());
        assertReading(radiant, "reading:radiant_outlet", "392.0", "°C");
        assertReading(radiant, "reading:radiant_inlet", "277.0", "°C");
        assertReading(radiant, "reading:convection_inlet", "232.0", "°C");
        assertReading(radiant, "reading:convection_outlet", "267.0", "°C");
        assertReading(radiant, "reading:radiant_flow", "720.0", "kg/min");
        assertReading(radiant, "reading:convection_flow", "480.0", "kg/min");
        assertReading(radiant, "radiant:duty", "3500.0", "kW");
        assertReading(radiant, "convection:duty", "800.0", "kW");
        assertReading(radiant, "radiant:limit", "5000.0", "kW");
        assertReading(radiant, "combustion:fired", "6000.0", "kW");
        assertReading(radiant, "combustion:load", "60.0", "%");
        assertTrue(contents(radiant).stream().noneMatch(row -> row instanceof Column.Reading reading
                && reading.key().equals("combustion:requested")));
        assertReading(radiant, "combustion:flow", "9.0", "kg/min");
        assertReading(radiant, "combustion:fan_power", "4.8", "kW");
        assertReading(radiant, "radiant:drop", "80.0000", "kPa");
        assertReading(radiant, "convection:drop", "30.0000", "kPa");
        assertReading(radiant, "radiant:deposit", "0.6", "m²K/kW");
        assertReading(radiant, "convection:deposit", "0.1", "m²K/kW");
        // One wall for the heater (owner, 2026-11-29): one reading, the radiant coil's record, which both coils read.
        assertReading(radiant, "wall:left", "80.0", "%");
        assertTrue(contents(radiant).stream().noneMatch(row -> row instanceof Column.Reading reading && reading.key().endsWith(":wall:left")));
        assertTrue(contents(radiant).stream().noneMatch(row -> row instanceof Column.Reading reading
                && reading.label().equals("overview.furnace.radiant_target")));
    }

    @Test
    void missingCoilAndFuelDataStayUnavailableWhileAnAcceptedIdleDutyIsZero() {
        var pending = rows(null, OFF, KEYS);
        assertTrue(contents(pending).stream().filter(Column.Reading.class::isInstance)
                .map(Column.Reading.class::cast).allMatch(row -> row.value().equals("—")));

        var missing = view(Side.CONVECTION, PORTS.subList(0, 2), null);
        assertNull(FurnaceOverview.port(missing, Role.RADIANT_OUTLET));
        var partial = rows(missing, OFF, KEYS);
        assertEquals(partial, rows(view(Side.RADIANT, PORTS.subList(0, 2), null, 0), OFF, KEYS));
        assertReading(partial, "reading:radiant_outlet", "—", "°C");
        assertReading(partial, "radiant:drop", "—", "kPa");
        assertReading(partial, "radiant:duty", "—", "kW");
        assertReading(partial, "radiant:limit", "—", "kW");
        assertReading(partial, "convection:duty", "800.0", "kW");
        assertReading(partial, "combustion:fired", "—", "kW");
        assertReading(partial, "combustion:load", "—", "%");
        assertReading(partial, "combustion:flow", "—", "kg/min");
        assertReading(partial, "combustion:fan_power", "—", "kW");

        var idlePorts = List.of(port(Role.RADIANT_INLET, null, null, 0), port(Role.RADIANT_OUTLET, null, null, 0));
        var idle = new FluidView.Heat("FIRED_HEATER", "RADIANT", true, 665.15, 0, null, null,
                0.0, 710.0, 5000e3, null).with("burners", 0.0, "NONE", idlePorts, null);
        var idleRows = rows(acceptedView(20).withHeat(idle), OFF, KEYS);
        assertReading(idleRows, "reading:radiant_outlet", "—", "°C");
        assertReading(idleRows, "radiant:drop", "—", "kPa");
        assertReading(idleRows, "radiant:duty", "0.0", "kW");
        assertReading(idleRows, "convection:duty", "—", "kW");
    }

    @Test
    void firingLoadUsesTheBuiltRatingAndDistinguishesZeroFromAnUnknownRating() {
        for (var kind : List.of(EquipmentShape.Kind.VERTICAL_HEATER, EquipmentShape.Kind.CABIN_HEATER)) {
            var shape = EquipmentShape.unit(kind, 5, 12, EquipmentShape.Heading.NORTH, 3);
            double area = HeatSides.of(shape).stream().filter(side -> side.side() == Side.RADIANT).findFirst().orElseThrow().area();
            double rating = Burners.fired(HeatSides.coilDuty(Side.RADIANT, area, 1));
            assertEquals(rating, FurnaceOverview.ratedFiring(shape));
            var fuel = new FluidView.Fuel(.15, 40e6, 1.1 * rating, .5 * rating, 4800, List.of());
            var flowing = view(Side.RADIANT, PORTS, fuel);
            assertReading(FurnaceOverview.rows(flowing, ON, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, rating, KEYS),
                    "combustion:load", "110.0", "%");
            assertReading(FurnaceOverview.rows(flowing, ON, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE,
                    FurnaceOverview.ratedFiring(null), KEYS), "combustion:load", "—", "%");
        }
        assertReading(rows(view(Side.RADIANT, PORTS, fuel(null)), OFF, KEYS), "combustion:load", "0.0", "%");
    }

    @Test
    void drawingShowsAcceptedPowersAndTheirSharesAboveZero() {
        var firing = FurnaceOverview.figure(null, List.of(), view(Side.RADIANT, PORTS, null), KEYS);
        assertEquals("800.0 kW", firing.convection().duty());
        assertEquals("19%", firing.convection().share());
        assertEquals("3.50 MW", firing.radiant().duty());
        assertEquals("81%", firing.radiant().share());

        var partial = FurnaceOverview.figure(null, List.of(), view(Side.CONVECTION, PORTS.subList(0, 2), null), KEYS);
        assertEquals("800.0 kW", partial.convection().duty());
        assertEquals("", partial.convection().share());
        assertEquals("—", partial.radiant().duty());
        assertEquals("", partial.radiant().share());
        var idle = new FluidView.Heat("FIRED_HEATER", "RADIANT", true, 665.15, 0, null, null,
                0.0, 710.0, 5e6, null).with("burners", 0.0, "NONE", PORTS, null)
                .withPartnerCoil(new FluidView.Coil(0, null, null, null));
        var stopped = FurnaceOverview.figure(null, List.of(), acceptedView(20).withHeat(idle), KEYS);
        assertEquals("0.0 kW", stopped.radiant().duty());
        assertEquals("", stopped.radiant().share());
        assertEquals("", stopped.convection().share());
    }

    @Test
    void fuelBufferGaugeUsesPublishedPressureAndShowsEmptyWithoutClippingAboveFill() {
        double half = (Burners.PRESSURE + Burners.RESERVE_FILL_PRESSURE) / 2;
        double overfill = Burners.RESERVE_FILL_PRESSURE + (Burners.RESERVE_FILL_PRESSURE - Burners.PRESSURE) / 5;
        HeatControlColumn.Texts args = (key, values) -> key + List.of(values);
        var halfRows = rows(view(Side.RADIANT, PORTS, fuel(half)), ON, args);
        var charge = reading(halfRows, "combustion:buffer_charge");
        assertEquals("50.0", charge.value());
        assertEquals("%", charge.unit());
        assertEquals("overview.furnace.buffer_charge.hint[300.6625 kPa, 400.0000 kPa, 201.3250 kPa]", charge.hint());
        assertReading(rows(view(Side.RADIANT, PORTS, fuel(overfill)), ON, KEYS), "combustion:buffer_charge", "120.0", "%");
        assertReading(rows(view(Side.RADIANT, PORTS, fuel(0.0)), OFF, KEYS), "combustion:buffer_charge", "0.0", "%");
        assertReading(rows(view(Side.RADIANT, PORTS, fuel(null)), OFF, KEYS), "combustion:buffer_charge", "—", "%");
    }

    @Test
    void overviewRowsKeepTheirSlotsAndUnitAlignmentWithTheScrollbar() {
        var texts = new HeatControlColumnTest.Recording();
        var measure = Measure.fixed(6);
        var ready = rows(view(Side.RADIANT, PORTS, fuel(Burners.RESERVE_FILL_PRESSURE)), ON, texts);
        var waiting = rows(null, OFF, texts);
        for (int width : new int[]{320, 464}) {
            int pane = FurnaceOverview.layout(width, 240).readings().w();
            for (int available : new int[]{pane, pane - ScrollView.BAR - 4}) {
                var on = Column.place(ready, 0, 0, available, measure, Column.Metrics.COMPACT);
                var off = Column.place(waiting, 0, 0, available, measure, Column.Metrics.COMPACT);
                int targetX = on.slots().get("temperature").x();
                for (var placed : on.rows()) {
                    for (var line : placed.texts()) assertTrue(measure.width(line) <= placed.rect().w(), line);
                    if (placed.row() instanceof Column.Reading meter) {
                        var box = placed.slots().get(meter.key());
                        assertEquals(targetX, box.x(), placed.toString());
                        assertEquals(meter.unit(), placed.texts().getLast(), placed.toString());
                        assertTrue(box.right() + 3 + placed.unitWidth(measure) <= placed.rect().right(), placed.toString());
                    }
                }
                for (var key : List.of("power:on", "temperature")) {
                    assertNotNull(on.slots().get(key), key);
                    assertEquals(on.slots().get(key), off.slots().get(key), key);
                }
            }
        }
        assertTrue(texts.missing.isEmpty(), texts.missing.toString());
    }

    private static List<Column.Row> rows(FluidView view, FurnaceOverview.Controls controls, HeatControlColumn.Texts texts) {
        return FurnaceOverview.rows(view, controls, PressureUnit.KILOPASCAL, FlowRateUnit.PER_MINUTE, 10e6, texts);
    }

    private static List<Column.Row> contents(List<Column.Row> rows) {
        return rows.stream().map(Column.Group.class::cast).flatMap(group -> group.rows().stream()).toList();
    }

    private static Column.Reading reading(List<Column.Row> rows, String key) {
        return contents(rows).stream().filter(Column.Reading.class::isInstance).map(Column.Reading.class::cast)
                .filter(reading -> reading.key().equals(key)).findFirst().orElseThrow();
    }

    private static void assertReading(List<Column.Row> rows, String key, String value, String unit) {
        var meter = reading(rows, key);
        assertEquals(value, meter.value(), key);
        assertEquals(unit, meter.unit(), key);
    }

    private static FluidView view(Side opened, List<FluidView.Port> ports, FluidView.Fuel fuel) {
        return view(opened, ports, fuel, opened == Side.RADIANT ? 20 : 16);
    }

    private static FluidView view(Side opened, List<FluidView.Port> ports, FluidView.Fuel fuel, double interval) {
        var radiant = new FluidView.Coil(3.5e6, 5e6, .0006, RADIANT_WALL);
        var convection = new FluidView.Coil(.8e6, null, .0001, CONVECTION_WALL);
        boolean radiantMenu = opened == Side.RADIANT;
        var local = radiantMenu ? radiant : convection;
        var heat = new FluidView.Heat("FIRED_HEATER", opened.name(), true, radiantMenu ? 665.15 : 540.15,
                local.heatWatt(), null, null, .6, 710.0, local.maximumWatt(), null)
                .withFouling(local.fouling()).with("burners", .6, "NONE", ports, null)
                .withFuel(fuel).withPartnerCoil(radiantMenu ? convection : radiant);
        return acceptedView(interval).withHeat(heat).withIntegrity(local.wall(), null);
    }

    private static FluidView acceptedView(double interval) {
        return new FluidView(1, 1, 1, 1, "RUNNING", null, 0, List.of(), null, interval, List.of(), null);
    }

    private static FluidView.Port port(Role role, Double temperature, Double pressure, double flow) {
        return new FluidView.Port(role.name(), temperature, pressure, flow,
                new double[][]{{0}, {0}, {flow}}, new double[]{0, 0, flow});
    }

    private static FluidView.Fuel fuel(Double pressure) {
        return new FluidView.Fuel(0, 0, 0, 0, 0, List.of(), pressure);
    }
}
