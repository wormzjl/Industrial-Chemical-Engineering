package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.*;
import com.wormzjl.icheme.runtime.instrument.*;
import com.wormzjl.icheme.science.equipment.*;

import org.junit.jupiter.api.Test;

import java.util.*;

class BuiltInInputsTest {
    private static BuiltInInputs.Binding binding(EquipmentShape shape, long... nodes) {
        return new BuiltInInputs.Binding(
                77,
                shape,
                new PhysicalFluidTopology.Position("minecraft:overworld", 2, 3, 4),
                Arrays.stream(nodes).boxed().toList());
    }

    @Test
    void equipmentChannelsKeepIdsAcrossHeadingAndFluidSideRebinding() {
        var shape =
                EquipmentShape.unit(
                        EquipmentShape.Kind.EXCHANGER, 1, 6, EquipmentShape.Heading.NORTH, 2);
        var a = BuiltInInputs.channels(binding(shape, 10, 11));
        var b = BuiltInInputs.channels(binding(shape, 20, 21));
        // Each side's inlet and outlet pressure, temperature and flow rate, and its duty (brief 9).
        assertEquals(14, a.size());
        assertEquals(
                a.stream().map(ControlInput::instance).toList(),
                b.stream().map(ControlInput::instance).toList());
        assertEquals(14, a.stream().map(ControlInput::instance).distinct().count());
        assertEquals(
                Set.of(10L, 11L),
                a.stream().map(ControlInput::source).collect(java.util.stream.Collectors.toSet()));
        assertTrue(a.stream().allMatch(i -> i.host() == 77));
        var p =
                a.stream()
                        .filter(i -> i.channel().equals("shell_outlet_temperature"))
                        .findFirst()
                        .orElseThrow();
        assertEquals(11, p.source());
        assertEquals("HEAT:SHELL_OUTLET", p.role());
        var duty = a.stream().filter(i -> i.channel().equals("shell_duty")).findFirst().orElseThrow();
        assertEquals(11, duty.source());
        assertEquals(BuiltInInputs.HEAT_DUTY, duty.role());
    }

    @Test
    void towersOwnLevelWhileRotatingUnitsOwnPressureTemperatureFlowAndSpeed() {
        for (var kind :
                List.of(
                        EquipmentShape.Kind.PUMP,
                        EquipmentShape.Kind.COMPRESSOR,
                        EquipmentShape.Kind.CENTRIFUGAL_COMPRESSOR)) {
            var design = UnitDesign.of(kind);
            double d = design.minSize();
            var shape =
                    EquipmentShape.unit(
                            kind,
                            d,
                            design.minLength(d),
                            EquipmentShape.Heading.NORTH,
                            design.minSupport(d, design.minLength(d)));
            var inputs = BuiltInInputs.channels(binding(shape, 10));
            // With the shaft's power and the train's demand beside the speed (control system, brief 2).
            assertEquals(8, inputs.size());
            assertEquals(
                    Set.of(
                            Sensor.Kind.PRESSURE,
                            Sensor.Kind.TEMPERATURE,
                            Sensor.Kind.FLOW,
                            Sensor.Kind.SPEED,
                            Sensor.Kind.POWER),
                    inputs.stream()
                            .map(ControlInput::kind)
                            .collect(java.util.stream.Collectors.toSet()));
            assertTrue(EquipmentInstruments.of(shape).probes().isEmpty());
        }
        var tower =
                EquipmentShape.unit(
                        EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER,
                        8,
                        2,
                        EquipmentShape.Heading.NORTH,
                        0);
        var channels = BuiltInInputs.channels(binding(tower, 10));
        assertEquals(1, channels.stream().filter(p -> p.kind() == Sensor.Kind.LEVEL).count());
    }

    @Test
    void columnChannelsHaveUniqueStableRolesForNativeAndExternalStreams() {
        var column =
                EquipmentShape.column(
                        4, ColumnTrays.simple(20, 10), EquipmentShape.Heading.NORTH, 4);
        var inputs = BuiltInInputs.channels(binding(column));
        assertEquals(inputs.size(), inputs.stream().map(ControlInput::instance).distinct().count());
        var names =
                inputs.stream()
                        .map(ControlInput::channel)
                        .collect(java.util.stream.Collectors.toSet());
        assertTrue(
                names.containsAll(
                        Set.of(
                                "top_pressure",
                                "top_temperature",
                                "bottom_pressure",
                                "bottom_temperature",
                                "reflux_pressure",
                                "reflux_temperature",
                                "reflux_flow_rate",
                                "boundary_feed_flow_rate",
                                "boundary_distillate_pressure",
                                "boundary_off_gas_temperature",
                                "boundary_sour_water_flow_rate",
                                "boundary_bottoms_flow_rate")));
        assertTrue(inputs.stream().filter(i -> i.role().equals("REFLUX")).count() == 3);
        // The live pressure drop over the trays (W3.3): one pressure channel, no volume.
        var drop = inputs.stream().filter(i -> i.channel().equals("differential_pressure")).toList();
        assertEquals(1, drop.size());
        assertEquals(Sensor.Kind.PRESSURE, drop.getFirst().kind());
        assertEquals(com.wormzjl.icheme.runtime.fluid.ColumnOperation.DIFFERENTIAL, drop.getFirst().role());
        assertFalse(BuiltInInputs.volumeAvailable(drop.getFirst()));
        // A running column's alarms (W6.1): one channel per column alarm, on the column's host.
        var alarms = inputs.stream().filter(i -> i.kind() == com.wormzjl.icheme.runtime.instrument.Sensor.Kind.ALARM).toList();
        assertEquals(com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.COLUMN.size(), alarms.size());
        assertTrue(names.containsAll(Set.of("alarm_blocked", "alarm_low_feed", "alarm_low_steam", "alarm_cooling_limited", "alarm_heating_limited",
                "alarm_off_table", "alarm_upset", "alarm_flooding", "alarm_no_power")), names.toString());
        assertTrue(alarms.stream().allMatch(i -> i.role().startsWith("ALARM:") && !BuiltInInputs.volumeAvailable(i)));
        // The conditions a column's cycle finds raise its alarms: a blocked product BLOCKED, a pending solve none.
        var raised = com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.column(List.of(
                new com.wormzjl.icheme.science.plant.column.Condition.Active(com.wormzjl.icheme.science.plant.column.Condition.PRODUCT_FULL, 0, 0, ""),
                new com.wormzjl.icheme.science.plant.column.Condition.Active(com.wormzjl.icheme.science.plant.column.Condition.OFF_TABLE, "composition")));
        assertEquals(Set.of(com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.BLOCKED), raised);
        for (var c : com.wormzjl.icheme.science.plant.column.Condition.values()) {
            var alarm = com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.of(c);
            assertTrue(alarm == null || com.wormzjl.icheme.runtime.fluid.EquipmentAlarm.COLUMN.contains(alarm), c + " raises a column alarm");
        }
        assertFalse(
                BuiltInInputs.volumeAvailable(
                        inputs.stream()
                                .filter(i -> i.channel().equals("reflux_flow_rate"))
                                .findFirst()
                                .orElseThrow()));
        var air =
                EquipmentShape.unit(
                        EquipmentShape.Kind.AIR_COOLER, 3, 6, EquipmentShape.Heading.NORTH, 4);
        assertEquals(
                6,
                BuiltInInputs.member(binding(air, 10)).stream()
                        .filter(i -> i.role().startsWith("AIR:"))
                        .count());
    }

    @Test
    void builtInsDoNotAllocateAccessoryFactsOrChangePhysicalSensorIdentity() {
        var physical =
                new Sensor.Installed(
                        new Instrument.Key(42, "pressure_top"),
                        new UUID(5, 8),
                        1,
                        Sensor.Kind.PRESSURE);
        var input = ControlInput.installed(physical);
        assertEquals(physical.instance(), input.instance());
        assertEquals(42, input.source());
        assertNotEquals(
                ControlInput.builtIn(42, 42, "inlet_pressure", Sensor.Kind.PRESSURE, "MOVER:INLET")
                        .instance(),
                ControlInput.builtIn(43, 42, "inlet_pressure", Sensor.Kind.PRESSURE, "MOVER:INLET")
                        .instance());
    }

    /**
     * A fluid converter's channels (batch 2026-11-12-fluid-conversion, W4): both tanks' levels, its booked rate, its direction
     * and its six alarms, all on its process vessel; its cabinet carries the data socket that reaches them.
     */
    @Test
    void aConverterReadsBothLevelsItsRateDirectionAndAlarms() {
        for (var kind : List.of(EquipmentShape.Kind.FLUID_CONVERTER, EquipmentShape.Kind.GAS_CONVERTER)) {
            var design = UnitDesign.of(kind);
            double d = design.minSize();
            var shape = EquipmentShape.unit(kind, d, design.defaultLength(d), EquipmentShape.Heading.NORTH, design.minSupport(d, design.defaultLength(d)));
            var inputs = BuiltInInputs.channels(binding(shape, 10));
            var names = inputs.stream().map(ControlInput::channel).toList();
            assertEquals(List.of("level_icheme", "level_forge", "rate", "direction", "alarm_no_rule", "alarm_off_spec", "alarm_source_empty",
                    "alarm_destination_full", "alarm_level_high", "alarm_level_low"), names, kind.name());
            assertTrue(inputs.stream().allMatch(i -> i.source() == 10 && i.host() == 77), "every channel reads the vessel");
            assertEquals(List.of(Sensor.Kind.LEVEL, Sensor.Kind.LEVEL, Sensor.Kind.FLOW, Sensor.Kind.ALARM),
                    inputs.subList(0, 4).stream().map(ControlInput::kind).toList());
            assertTrue(inputs.stream().noneMatch(BuiltInInputs::volumeAvailable), "a converter's channels carry no stream volume");
            assertNotNull(ShapeRasterizer.services(shape).data(), "the cabinet carries the data socket");
        }
        assertEquals(EquipmentAlarm.NO_RULE, EquipmentAlarm.of(Converters.Status.NO_RULE));
        assertEquals(EquipmentAlarm.OFF_SPEC, EquipmentAlarm.of(Converters.Status.OFF_SPEC));
        assertEquals(EquipmentAlarm.SOURCE_EMPTY, EquipmentAlarm.of(Converters.Status.SOURCE_EMPTY));
        assertEquals(EquipmentAlarm.DESTINATION_FULL, EquipmentAlarm.of(Converters.Status.DESTINATION_FULL));
        for (var quiet : List.of(Converters.Status.OFF, Converters.Status.IDLE, Converters.Status.BALANCED, Converters.Status.CONVERTING))
            assertNull(EquipmentAlarm.of(quiet), quiet.name());
        assertEquals("DESTINATION FULL", EquipmentAlarm.DESTINATION_FULL.text);
    }

    /**
     * A desalter's built-in pressure, temperature and level (owner, 2026-11-27: "built-in P, T, level"): its three channels
     * read its published view, the unit's ({@code ViewBuilder.unitView}): the state's pressure, its contents' temperature and
     * the interface's height over the body bottom (the free water's volume through its geometry), at the view's tick; none
     * before the unit's first table.
     */
    @Test
    void aDesaltersBuiltInPressureTemperatureAndInterfaceReadItsView() {
        var shape = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 2, 6, EquipmentShape.Heading.NORTH, 0);
        var own = new LinkedHashMap<String, ControlInput>();
        for (var input : BuiltInInputs.channels(binding(shape, 10)))
            if (input.role().startsWith("DESALTER:")) own.put(input.role(), input);
        assertEquals(List.of("DESALTER:PRESSURE", "DESALTER:INTERFACE", "DESALTER:TEMPERATURE"), List.copyOf(own.keySet()));
        assertEquals(List.of("pressure", "interface", "temperature"), own.values().stream().map(ControlInput::channel).toList());
        assertEquals(List.of(Sensor.Kind.PRESSURE, Sensor.Kind.LEVEL, Sensor.Kind.TEMPERATURE), own.values().stream().map(ControlInput::kind).toList());
        assertTrue(own.values().stream().allMatch(i -> i.source() == 10 && i.host() == 77));
        var g = shape.fluidGeometry();
        double water = .3 * g.capacity(), p = 1421e3, t = 393.7;
        double[][] moles = {new double[]{1, 0}, new double[]{0, 1}, new double[]{0, 0}};
        var state = new FluidView.State(p, t, g.capacity(), 1, new double[]{g.capacity() - water, water, 0}, moles,
                com.wormzjl.icheme.science.fluid.state.SolidInventory.EMPTY, g.capacity());
        var view = new FluidView(10, 0, 500, 520, "RUNNING", state, 0, List.of())
                .withTank(new FluidView.Tank(shape.levelHeight(), false, 0, 0, g.capacity(), p, p + 1e4, g));
        var views = new HashMap<Long, FluidView>();
        views.put(10L, view);
        var b = binding(shape, 10);
        var pressure = BuiltInInputs.read(own.get("DESALTER:PRESSURE"), null, b, views);
        var temperature = BuiltInInputs.read(own.get("DESALTER:TEMPERATURE"), null, b, views);
        var level = BuiltInInputs.read(own.get("DESALTER:INTERFACE"), null, b, views);
        for (var r : List.of(pressure, temperature, level)) {
            assertEquals(Instrument.Availability.AVAILABLE, r.availability());
            assertEquals(500, r.tick(), "the view's tick");
        }
        assertEquals(p, pressure.value(), 0, "the unit's pressure");
        assertEquals(t, temperature.value(), 0, "its contents' temperature");
        assertEquals(g.heightAt(water), level.value(), 0, "the interface's height");
        assertEquals(g.height(), level.span(), 0);
        assertEquals(100 * g.heightAt(water) / g.height(), level.secondary(), 1e-12);
        // A desalter role none of the three reads nothing: it never falls through to the pressure.
        var unknown = BuiltInInputs.read(ControlInput.builtIn(77, 10, "unknown", Sensor.Kind.PRESSURE, "DESALTER:UNKNOWN"), null, b, views);
        assertEquals(Instrument.Availability.UNAVAILABLE, unknown.availability());
        assertEquals(0, unknown.value(), 0);
        // Before the unit's first table its view has no state: nothing to read.
        var waiting = new HashMap<Long, FluidView>();
        waiting.put(10L, new FluidView(10, 0, 0, 520, "WAITING: the unit's first table", null, 0, List.of())
                .withTank(new FluidView.Tank(shape.levelHeight(), false, 0, 0, g.capacity(), null, null, g)));
        for (var input : own.values())
            assertEquals(Instrument.Availability.UNAVAILABLE, BuiltInInputs.read(input, null, b, waiting).availability(), input.role());
    }

    private static EquipmentShape unit(EquipmentShape.Kind kind) {
        var design = UnitDesign.of(kind);
        double d = design.minSize();
        return EquipmentShape.unit(kind, d, design.minLength(d), EquipmentShape.Heading.NORTH, design.minSupport(d, design.minLength(d)));
    }

    /** {@code name}'s channel in {@code inputs}, or null. */
    private static ControlInput named(List<ControlInput> inputs, String name) {
        return inputs.stream().filter(i -> i.channel().equals(name)).findFirst().orElse(null);
    }

    /**
     * The power channels (control system, brief 2): a shaft's power and its train's demand beside every shaft speed, with its
     * host and source; an electric power beside every no power alarm with a store behind it, with that alarm's source, on a
     * generator and on an in-line mover. All are equipment channels in W, with no volume, never twice in a member's list.
     */
    @Test
    void powerChannelsStandBesideTheSpeedAndTheNoPowerAlarm() {
        var pump = BuiltInInputs.channels(binding(unit(EquipmentShape.Kind.PUMP), 10));
        for (var name : List.of("shaft_power", "shaft_demand")) {
            var c = named(pump, name);
            assertEquals(Sensor.Kind.POWER, c.kind(), name);
            assertEquals(10, c.source(), name + ": the speed's source");
            assertEquals(77, c.host());
            assertFalse(BuiltInInputs.volumeAvailable(c), name);
        }
        assertEquals(BuiltInInputs.SHAFT_POWER, named(pump, "shaft_power").role());
        assertEquals(BuiltInInputs.SHAFT_DEMAND, named(pump, "shaft_demand").role());
        assertNull(named(pump, "electric_power"), "a casing draws through its driver");
        assertEquals(Sensor.Unit.WATT, Sensor.primaryUnit(Sensor.Kind.POWER));
        assertTrue(Sensor.secondaryUnit(Sensor.Kind.POWER).isEmpty());

        var motor = BuiltInInputs.channels(binding(EquipmentShape.unit(EquipmentShape.Kind.MOTOR, .75, 1, EquipmentShape.Heading.NORTH, 2), 10));
        assertEquals(10, named(motor, "shaft_power").source());
        assertEquals(0, named(motor, "electric_power").source(), "the no power alarm's source");
        assertEquals(named(motor, "alarm_no_power").source(), named(motor, "electric_power").source());
        assertEquals(BuiltInInputs.ELECTRIC_POWER, named(motor, "electric_power").role());

        var generator = BuiltInInputs.channels(binding(EquipmentShape.unit(EquipmentShape.Kind.GENERATOR, .75, 1, EquipmentShape.Heading.WEST, 0), 10));
        assertNotNull(named(generator, "shaft_demand"));
        assertEquals(0, named(generator, "electric_power").source());
        assertNull(named(generator, "alarm_no_power"));

        var air = BuiltInInputs.channels(binding(EquipmentShape.unit(EquipmentShape.Kind.AIR_COOLER, 3, 6, EquipmentShape.Heading.NORTH, 4), 10));
        assertEquals(10, named(air, "electric_power").source());
        assertEquals(named(air, "alarm_no_power").source(), named(air, "electric_power").source());
        assertNull(named(air, "shaft_power"));

        var heater = EquipmentShape.unit(EquipmentShape.Kind.CABIN_HEATER, 6, 12, EquipmentShape.Heading.WEST, 3);
        int sides = HeatSides.of(heater).size();
        var nodes = new long[sides + 1];
        for (int i = 0; i <= sides; i++) nodes[i] = 10 + i;
        var fired = BuiltInInputs.channels(binding(heater, nodes));
        assertEquals(10 + sides, named(fired, "electric_power").source(), "the burners' registration, the last node");
        assertEquals(named(fired, "alarm_no_power").source(), named(fired, "electric_power").source());

        var still = EquipmentShape.unit(EquipmentShape.Kind.BATCH_STILL, 500, 1, EquipmentShape.Heading.NORTH, 0);
        assertNull(named(BuiltInInputs.channels(binding(still, 10)), "electric_power"), "a fired still has no store");
        var electric = BuiltInInputs.channels(binding(still.withStill(BatchStillOptions.DEFAULT.withHeater(BatchStillOptions.Heater.ELECTRIC)), 10));
        assertEquals(10, named(electric, "electric_power").source(), "an electric still's pot");

        var column = BuiltInInputs.channels(binding(EquipmentShape.column(4, ColumnTrays.simple(20, 10), EquipmentShape.Heading.NORTH, 4)));
        assertTrue(column.stream().noneMatch(i -> i.kind() == Sensor.Kind.POWER), "a column has no store of its own");

        var inline = BuiltInInputs.inline(40);
        assertEquals(40, named(inline, "electric_power").source());
        assertEquals(40, named(inline, "electric_power").host());

        var member = BuiltInInputs.member(binding(unit(EquipmentShape.Kind.PUMP), 10));
        assertEquals(1, member.stream().filter(i -> i.channel().equals("shaft_power")).count(), "once in a member's list");
        assertEquals(member.size(), member.stream().map(ControlInput::instance).distinct().count());
    }

    /**
     * A substation (control system brief 18, 4.4): its charge as a level channel, its net electric power and its three
     * alarms, all read from its buffer unit (the host, no source); no stream, no speed, no handles.
     */
    @Test
    void aSubstationPublishesItsChargeItsPowerAndItsAlarms() {
        var substation = BuiltInInputs.channels(binding(EquipmentShape.unit(EquipmentShape.Kind.SUBSTATION, 1000, 1, EquipmentShape.Heading.NORTH, 0)));
        assertEquals(List.of("charge", "alarm_no_power", "alarm_level_low", "alarm_over_capacity", "electric_power"),
                substation.stream().map(ControlInput::channel).toList());
        var charge = named(substation, "charge");
        assertEquals(Sensor.Kind.LEVEL, charge.kind());
        assertEquals(BuiltInInputs.BUFFER_CHARGE, charge.role());
        assertFalse(BuiltInInputs.volumeAvailable(charge), "a charge has no volume");
        for (var input : substation) {
            assertEquals(77, input.host(), input.channel());
            assertEquals(0, input.source(), input.channel() + ": read from the host's store");
        }
        assertEquals(BuiltInInputs.ELECTRIC_POWER, named(substation, "electric_power").role());
        var charging = new ElectricStores.View(ElectricStores.Kind.BUFFER, 5e8, 1.2e9, -2e5, 8000, 0, true, false, "");
        assertEquals(-2e5, BuiltInInputs.power(named(substation, "electric_power"), null, charging, 900).value(), 0, "taking in: negative");
    }

    /**
     * A power channel reads its view's number (W): a shaft's power or its train's demand from the shaft view; a motor's draw
     * and a generator's output from theirs; another unit's from its store. No view, or a number that is not finite: 0 and
     * unavailable.
     */
    @Test
    void aPowerChannelReadsItsViewsNumber() {
        var motor = BuiltInInputs.channels(binding(EquipmentShape.unit(EquipmentShape.Kind.MOTOR, .75, 1, EquipmentShape.Heading.NORTH, 2), 10));
        var shaftPower = named(motor, "shaft_power");
        var demand = named(motor, "shaft_demand");
        var electric = named(motor, "electric_power");
        var running = new ShaftTrains.View(5, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, "RUNNING", 1490, 1490, 1, 41_000, 41_000,
                44_500, 0, null, com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE, null);
        var store = new ElectricStores.View(ElectricStores.Kind.FANS, 1e5, 2e5, 7_500, 3, 3, true, false, "");
        var read = BuiltInInputs.power(shaftPower, running, null, 900);
        assertEquals(41_000, read.value(), 0);
        assertEquals(Instrument.Availability.AVAILABLE, read.availability());
        assertEquals(900, read.tick());
        assertEquals(Sensor.Unit.WATT, read.unit());
        assertEquals(41_000, BuiltInInputs.power(demand, running, null, 900).value(), 0);
        assertEquals(44_500, BuiltInInputs.power(electric, running, store, 900).value(), 0, "a motor's view, not a store");

        var generator = new ShaftTrains.View(6, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GENERATOR, "RUNNING", 3000, 3000, 1, 50_000, 50_000,
                47_000, 0, null, com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE, null);
        assertEquals(47_000, BuiltInInputs.power(electric, generator, null, 900).value(), 0, "a generator's output");
        assertEquals(50_000, BuiltInInputs.power(shaftPower, generator, null, 900).value(), 0, "the shaft power it takes");

        var air = BuiltInInputs.channels(binding(EquipmentShape.unit(EquipmentShape.Kind.AIR_COOLER, 3, 6, EquipmentShape.Heading.NORTH, 4), 10));
        assertEquals(7_500, BuiltInInputs.power(named(air, "electric_power"), null, store, 900).value(), 0, "the fans' store");

        for (var input : List.of(shaftPower, demand, electric)) {
            var none = BuiltInInputs.power(input, null, null, 900);
            assertEquals(Instrument.Availability.UNAVAILABLE, none.availability(), input.channel());
            assertEquals(0, none.value(), 0);
        }
        var broken = new ShaftTrains.View(5, com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, "RUNNING", 0, 0, 0, Double.NaN,
                Double.POSITIVE_INFINITY, Double.NaN, 0, null, com.wormzjl.icheme.science.machine.ShaftTrain.Trip.NONE, null);
        for (var input : List.of(shaftPower, demand, electric)) {
            var r = BuiltInInputs.power(input, broken, null, 900);
            assertEquals(Instrument.Availability.UNAVAILABLE, r.availability(), input.channel());
            assertEquals(0, r.value(), 0);
        }
    }

    /** WP8: group BOILER, one set for every boiler kind; the firing and the burners' or the elements' alarms by heater. */
    @Test
    void aBoilersChannelsFollowItsHeater() {
        var fuel = BuiltInInputs.boiler(77, 78, FluidDeviceSpec.Heater.FUEL);
        assertEquals(List.of("drum_level", "drum_pressure", "tds", "steam_flow", "blowdown_flow", "feed_flow", "firing",
                        "alarm_high_tds", "alarm_blowdown_held", "alarm_drum_pressure_high", "alarm_level_low", "alarm_boil_dry", "alarm_no_fuel", "alarm_not_combustible", "alarm_low_fuel"),
                fuel.stream().map(ControlInput::channel).toList());
        assertTrue(fuel.stream().allMatch(i -> i.host() == 77 && i.source() == 78));
        var electric = BuiltInInputs.boiler(77, 78, FluidDeviceSpec.Heater.ELECTRIC).stream().map(ControlInput::channel).toList();
        assertTrue(electric.contains("firing") && electric.contains("alarm_no_power") && !electric.contains("alarm_no_fuel"));
        var solid = BuiltInInputs.boiler(77, 78, FluidDeviceSpec.Heater.SOLID).stream().map(ControlInput::channel).toList();
        assertTrue(solid.contains("alarm_no_fuel") && !solid.contains("alarm_not_combustible") && !solid.contains("alarm_flame_out"), "a grate: NO_FUEL only: " + solid);
        assertTrue(solid.contains("alarm_ash_full"), "a grate's ash pit: ASH_FULL (D7): " + solid);
        assertFalse(solid.contains("alarm_low_fuel") || electric.contains("alarm_low_fuel"), "LOW_FUEL is a burner's buffer's (D9)");
        var kettle = BuiltInInputs.boiler(77, 78, FluidDeviceSpec.Heater.PROCESS).stream().map(ControlInput::channel).toList();
        assertEquals(11, kettle.size(), "a kettle: no firing, no burner or element alarm (was 12 with the delivery pressure)");
        assertFalse(kettle.contains("firing"));
        assertEquals(fuel.getFirst().instance(), BuiltInInputs.boiler(77, 99, FluidDeviceSpec.Heater.FUEL).getFirst().instance(),
                "an identity derives from the host and the channel");
        assertEquals(Sensor.Kind.COMPOSITION, fuel.get(2).kind(), "the dissolved solids: a composition, which the simple loop form never regulates on");
        assertTrue(fuel.stream().noneMatch(BuiltInInputs::volumeAvailable));
        assertTrue(fuel.stream().filter(i -> i.kind() == Sensor.Kind.ALARM).allMatch(i -> i.role().startsWith("ALARM:")),
                "an alarm's role as every unit's, so the consoles list it");
    }

    /** WP8: the readings are the last publication's; before it, or a value the cycle has not given, 0 and unavailable. */
    @Test
    void aBoilersReadingsAreItsLastPublications() {
        var inputs = BuiltInInputs.boiler(77, 78, FluidDeviceSpec.Heater.FUEL);
        var page = new FluidView.Boiler("FUEL", 10.2e5, 11.22e5, 3000e-6, true, 2.4, 1.56, 10.17e5, 453.4, 1.2, 1.389, 1.442, .053, 3.26e6,
                2980e-6, 12e-6, 553.0, 4.2, .07, 5e-5, List.of("HIGH_TDS"), null);
        Map<String, Sensor.Reading> read = new HashMap<>();
        for (var input : inputs) read.put(input.channel(), BuiltInInputs.boilerReading(input, page, 600));
        assertEquals(1.2, read.get("drum_level").value(), 0);
        assertEquals(2.4, read.get("drum_level").span(), 0);
        assertEquals(50, read.get("drum_level").secondary(), 1e-12);
        assertEquals(10.17e5, read.get("drum_pressure").value(), 0);
        assertEquals(2980e-6, read.get("tds").value(), 0);
        assertEquals(1.389, read.get("steam_flow").value(), 0);
        assertEquals(.053, read.get("blowdown_flow").value(), 0);
        assertEquals(1.442, read.get("feed_flow").value(), 0);
        assertEquals(3.26e6, read.get("firing").value(), 0);
        assertEquals(1, read.get("alarm_high_tds").value(), 0);
        assertEquals(0, read.get("alarm_boil_dry").value(), 0);
        assertTrue(read.values().stream().allMatch(r -> r.availability() == Instrument.Availability.AVAILABLE && r.tick() == 600));
        var waiting = new FluidView.Boiler("FUEL", 10.2e5, 11.22e5, 3000e-6, true, 2.4, 1.56, null, null, null, null, null, null, null,
                null, null, null, 0, 0, 0, List.of(), null);
        assertEquals(Instrument.Availability.UNAVAILABLE, BuiltInInputs.boilerReading(inputs.get(1), waiting, 600).availability());
        assertEquals(Instrument.Availability.UNAVAILABLE, BuiltInInputs.boilerReading(inputs.get(2), waiting, 600).availability(),
                "the dissolved solids before the first cycle (the delivery pressure, a fact read available, left with batch 2026-12-11-boiler-one-pressure)");
        for (var input : inputs) assertEquals(Instrument.Availability.UNAVAILABLE, BuiltInInputs.boilerReading(input, null, 600).availability());
    }

    /** A reactor's facts of three zones of 2 m, with five thermowells (two in the top zone, two in the middle, one in the bottom). */
    /**
     * One numbering with the pages: two wells in zone 1, listed as the shape lists them (by height over the bottom tangent, so
     * the deeper first), and one in zone 2. TI-1 is zone 1's upper well and {@code thermowell_1} reads its value; TI-3 and
     * {@code thermowell_3} the zone-2 well.
     */
    /** A page of the last cycle's readings alone: its zones' states, bed ends and bounds are not read by these channels. */
    private static FluidView.Reactor page(double[] quenchSets, int zones, Double feed, Double hydrogen, double[] wells, double[] rise, double[] mean, Double average, Double drop,
                                          double[] takes, Double sulfur, Double nitrogen, List<String> conditions, List<String> tableNotices) {
        double[] none = new double[0];
        return new FluidView.Reactor(30e5, quenchSets, new double[zones], feed, hydrogen, wells, rise, mean, average, drop, takes, sulfur, nitrogen, conditions, tableNotices,
                List.of(), none, none, none, none, none, none, none, none, null, null, null, null, false, none);
    }

    @Test
    void aThermowellChannelReadsTheWellItsPageTagNames() {
        var facts = new FluidDeviceSpec.Reactor(2, new double[]{2, 2}, 0b1, new double[]{5}, new int[]{0, 0, 1},
                new double[]{1.5, .5, 1}, true, 30e5, new double[]{1}, 0, 0);
        assertArrayEquals(new int[]{2, 1, 3}, com.wormzjl.icheme.science.reactor.WellNumbers.numbers(facts.zoneHeights(), facts.wellZones(), facts.wellDepths()),
                "TI-1 is zone 1's upper well");
        // The solve's readings, zone by zone in the shape's order: zone 1's deeper well, its upper well, zone 2's.
        var page = page(new double[]{1}, 2, 10.0, 1.0, new double[]{630, 620, 650},
                new double[]{5, 5}, new double[]{625, 645}, 641.0, .9e5, new double[]{1}, .95, .6, List.of(), List.of());
        var inputs = BuiltInInputs.reactor(77, 78, facts);
        Map<String, Sensor.Reading> read = new HashMap<>();
        for (var input : inputs) read.put(input.channel(), BuiltInInputs.reactorReading(input, page, facts, 600));
        assertEquals(620, read.get("thermowell_1").value(), 0, "thermowell_1 reads TI-1, the upper well");
        assertEquals(630, read.get("thermowell_2").value(), 0);
        assertEquals(650, read.get("thermowell_3").value(), 0, "thermowell_3 reads the zone-2 well");
    }

    private static FluidDeviceSpec.Reactor fiveWells() {
        return new FluidDeviceSpec.Reactor(2, new double[]{2, 2, 2}, 0b11, new double[]{5, 5}, new int[]{0, 0, 1, 1, 2},
                new double[]{.5, 1.5, .5, 1.5, 1}, true, 30e5, new double[]{1, 1}, 0, 0);
    }

    /**
     * W4.2, W4.3: a reactor with five thermowells offers five {@code thermowell_<n>} channels, counted from its facts, beside the
     * bed's four, one rise per zone and its five alarms; identities from the host and the name; none reads a volume.
     */
    @Test
    void aReactorsChannelsFollowItsFacts() {
        var inputs = BuiltInInputs.reactor(77, 78, fiveWells());
        assertEquals(List.of("inlet_temperature", "outlet_temperature", "average_temperature", "pressure_drop",
                        "thermowell_1", "thermowell_2", "thermowell_3", "thermowell_4", "thermowell_5",
                        "alarm_excursion", "alarm_pressure_drop_high", "alarm_hydrogen_short", "alarm_catalyst_plugged", "alarm_not_sulfided"),
                inputs.stream().map(ControlInput::channel).toList());
        assertTrue(inputs.stream().allMatch(i -> i.host() == 77 && i.source() == 78));
        assertEquals("REACTOR:THERMOWELL:3", inputs.get(6).role());
        assertEquals(ControlInput.builtIn(77, 99, "thermowell_3", Sensor.Kind.TEMPERATURE, "x").instance(), inputs.get(6).instance(),
                "an identity derives from the host and the channel's name");
        assertTrue(inputs.stream().noneMatch(BuiltInInputs::volumeAvailable));
        assertTrue(inputs.stream().filter(i -> i.kind() == Sensor.Kind.ALARM).allMatch(i -> i.role().startsWith("ALARM:")));
        assertEquals(EquipmentAlarm.REACTOR.size(), inputs.stream().filter(i -> i.kind() == Sensor.Kind.ALARM).count());
    }

    /**
     * W4.2, W4.3: the readings are the page's last cycle's: five thermowells read five values; a point past the facts' count, a
     * value the page marks 0 (not finite), an inlet or outlet it gives none of, and every channel before the first
     * cycle or with no page read 0 and unavailable. An alarm reads 1 while the conditions or the table's notices name it.
     */
    @Test
    void aReactorsReadingsAreItsLastPublications() {
        var facts = fiveWells();
        var inputs = BuiltInInputs.reactor(77, 78, facts);
        var page = page(new double[]{1, 1}, 3, 10.0, 1.0, new double[]{620, 631, 640, 652, 0},
                new double[]{18, 12, 0}, new double[]{625, 645, 655}, 641.0, .9e5, new double[]{1, .8}, .95, .6,
                List.of("HYDROGEN_SHORT", "QUENCH_SHORT"), List.of("EXCURSION"));
        Map<String, Sensor.Reading> read = new HashMap<>();
        for (var input : inputs) read.put(input.channel(), BuiltInInputs.reactorReading(input, page, facts, 600));
        assertEquals(620, read.get("thermowell_1").value(), 0);
        assertEquals(640, read.get("thermowell_3").value(), 0);
        assertEquals(652, read.get("thermowell_4").value(), 0);
        for (int n = 1; n <= 4; n++) assertEquals(Instrument.Availability.AVAILABLE, read.get("thermowell_" + n).availability(), "thermowell " + n);
        assertEquals(Instrument.Availability.UNAVAILABLE, read.get("thermowell_5").availability(), "a value the page marks 0 K");
        assertEquals(641, read.get("average_temperature").value(), 0);
        assertEquals(.9e5, read.get("pressure_drop").value(), 0);
        assertEquals(Instrument.Availability.UNAVAILABLE, read.get("inlet_temperature").availability(), "no inlet temperature on the page");
        assertEquals(Instrument.Availability.UNAVAILABLE, read.get("outlet_temperature").availability(), "no outlet temperature on the page");
        assertEquals(1, read.get("alarm_hydrogen_short").value(), 0);
        assertEquals(1, read.get("alarm_excursion").value(), 0);
        assertEquals(0, read.get("alarm_pressure_drop_high").value(), 0);
        assertEquals(Instrument.Availability.AVAILABLE, read.get("alarm_catalyst_plugged").availability());
        assertEquals(600, read.get("thermowell_1").tick());
        // A sixth point the facts do not hold reads nothing, even where the page carries one.
        var sixth = ControlInput.builtIn(77, 78, "thermowell_6", Sensor.Kind.TEMPERATURE, BuiltInInputs.REACTOR + "THERMOWELL:6");
        var longer = page(new double[]{1, 1}, 3, 10.0, 1.0, new double[]{620, 631, 640, 652, 660, 670},
                new double[]{18, 12, 0}, new double[3], 641.0, .9e5, new double[2], null, null, List.of(), List.of());
        assertEquals(Instrument.Availability.UNAVAILABLE, BuiltInInputs.reactorReading(sixth, longer, facts, 600).availability());
        assertEquals(660, BuiltInInputs.reactorReading(inputs.get(8), longer, facts, 600).value(), 0, "the fifth point");
        var waiting = page(new double[]{1, 1}, 3, null, null, new double[0], new double[0], new double[3], null, null,
                new double[0], null, null, List.of(), List.of());
        for (var input : inputs)
            if (input.kind() != Sensor.Kind.ALARM)
                assertEquals(Instrument.Availability.UNAVAILABLE, BuiltInInputs.reactorReading(input, waiting, facts, 600).availability(), input.channel());
        for (var input : inputs) assertEquals(Instrument.Availability.UNAVAILABLE, BuiltInInputs.reactorReading(input, null, facts, 600).availability());
        // The bed's ends, once the page gives them; a value that is null, not finite or 0 K is no reading, never absolute zero.
        for (Double kelvin : new Double[]{632.5, null, Double.NaN, 0.0}) {
            var ends = new FluidView.Reactor(30e5, new double[]{1, 1}, new double[3], 0.0, 0.0, new double[5], new double[3], new double[3], kelvin, null, new double[2], null, null,
                    List.of(), List.of(), List.of("", "", ""), new double[3], new double[3], new double[3], new double[3], new double[3], new double[3], new double[2],
                    new double[3], kelvin, kelvin, null, null, false, new double[]{-1, -1});
            boolean known = kelvin != null && kelvin == 632.5;
            for (var input : inputs) {
                if (!List.of("inlet_temperature", "outlet_temperature", "average_temperature").contains(input.channel())) continue;
                var reading = BuiltInInputs.reactorReading(input, ends, facts, 600);
                assertEquals(known ? Instrument.Availability.AVAILABLE : Instrument.Availability.UNAVAILABLE, reading.availability(), input.channel() + " at " + kelvin);
                assertEquals(known ? 632.5 : 0, reading.value(), 0);
            }
        }
    }

    /**
     * Batch 2026-12-25-pressure-swing-adsorption, W3: an adsorber set offers its product's purity, its hottest bed and its eleven alarms, each
     * a notice of its operation; they read the bed cycle in force, and nothing before the first.
     */
    @Test
    void anAdsorberSetsChannelsReadItsPage() {
        var inputs = BuiltInInputs.adsorber(77, 78);
        assertEquals(List.of("product_purity", "bed_temperature"), inputs.stream().filter(i -> i.kind() != Sensor.Kind.ALARM).map(ControlInput::channel).toList());
        assertEquals(EquipmentAlarm.ADSORBER.size(), inputs.stream().filter(i -> i.kind() == Sensor.Kind.ALARM && i.role().equals("ALARM:" + i.channel().substring(6).toUpperCase(java.util.Locale.ROOT))).count());
        assertTrue(inputs.stream().allMatch(i -> i.host() == 77 && i.source() == 78));
        assertTrue(inputs.stream().noneMatch(BuiltInInputs::volumeAvailable));
        for (var alarm : EquipmentAlarm.ADSORBER) com.wormzjl.icheme.runtime.fluid.PurifierOperation.Notice.valueOf(alarm.name());
        var bed = new FluidView.PurifierBed(.4, 600, .9995, .88, .05, .2, 900.0, 331.0, null, 5e4);
        var page = new FluidView.Purifier(29e5, 1.0, .5, .5, 1.0, 1.0, 300.0, null, null, 4, null, null, null, bed, List.of("NOT_HELD"), null);
        Map<String, Sensor.Reading> read = new HashMap<>();
        for (var input : inputs) read.put(input.channel(), BuiltInInputs.adsorberReading(input, page, 600));
        assertEquals(.9995, read.get("product_purity").value(), 0);
        assertEquals(331, read.get("bed_temperature").value(), 0);
        assertEquals(1, read.get("alarm_not_held").value(), 0);
        assertEquals(0, read.get("alarm_bed_lifting").value(), 0);
        assertTrue(read.values().stream().allMatch(r -> r.availability() == Instrument.Availability.AVAILABLE && r.tick() == 600));
        var waiting = new FluidView.Purifier(29e5, null, null, null, null, null, null, null, null, 4, null, null, null, null, List.of("NO_ADSORBENT"), null);
        for (var input : inputs) {
            var reading = BuiltInInputs.adsorberReading(input, waiting, 600);
            assertEquals(input.kind() == Sensor.Kind.ALARM ? Instrument.Availability.AVAILABLE : Instrument.Availability.UNAVAILABLE, reading.availability(), input.channel());
            assertEquals(input.channel().equals("alarm_no_adsorbent") ? 1 : 0, reading.value(), 0);
            assertEquals(Instrument.Availability.UNAVAILABLE, BuiltInInputs.adsorberReading(input, null, 600).availability());
        }
    }

    /** WP8: a tower's dissolved solids channel reads unavailable until its basin's value is known (WP7). */
    @Test
    void aTowersDissolvedSolidsChannelReadsItsBasin() {
        var input = BuiltInInputs.towerTds(80, 81);
        assertEquals("tds", input.channel());
        assertEquals(Instrument.Availability.UNAVAILABLE, BuiltInInputs.towerReading(input, Double.NaN, 5).availability());
        assertEquals(550e-6, BuiltInInputs.towerReading(input, 550e-6, 5).value(), 0);
    }
}
