package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The handle catalog (batch 2026-12-01-control-system, brief 1 step 2): what each host offers ({@link ControlOutputs#channels})
 * and the handle a controller's settings mean today ({@link ControlOutputs#resolve}), branch by branch in the law's order.
 */
class ControlOutputsTest {
    static final long HOST = 12;
    private static final String DIM = "minecraft:overworld";
    private static final PipeResistance.Geometry PIPE = new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);

    private static Device device(Kind kind, FlowControl control, HeatUnit heat) {
        var at = new Position(DIM, 0, 64, 0);
        var builder = Device.builder(HOST, at, kind, Direction.EAST, PIPE, control);
        if (heat != null) builder.heat(heat);
        if (kind == Kind.HEAT_SIDE)
            builder.ports(List.of(
                    new PhysicalFluidTopology.Port(at, Direction.WEST, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                    new PhysicalFluidTopology.Port(new Position(DIM, 2, 64, 0), Direction.EAST, PassiveNetwork.PhasePort.BULK,
                            PhysicalFluidTopology.ConnectionRole.OUTLET)));
        if (kind == Kind.DIVERTER_VALVE) builder.joints(PhysicalFluidTopology.diverterJoints(Direction.EAST, 2));
        return builder.build();
    }

    private static Device valve(FlowControl.ControlValve law) {
        return device(Kind.PIPE, law, null);
    }

    static final Device CONTROL_VALVE = valve(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2, new UUID(5, 1), 3));
    static final Device SHUTOFF = valve(FlowControl.ControlValve.onOff());
    static final Device DIVERTER = device(Kind.DIVERTER_VALVE, new FlowControl.Passive(), null);
    static final Device EXCHANGER = device(Kind.HEAT_SIDE, new FlowControl.Passive(), new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, 40, 13));
    static final Device HEATER = device(Kind.HEAT_SIDE, new FlowControl.Passive(), new HeatUnit(HeatSides.Unit.FIRED_HEATER, HeatSides.Side.RADIANT, 40, 13));
    static final Device POT = device(Kind.RESERVOIR, new FlowControl.Passive(), new HeatUnit(HeatSides.Unit.STILL, HeatSides.Side.POT, 2, 0));
    /** An exchanger whose tube side has its bypass fitted (brief 9: the Thermal trim's two valves). */
    static final Device FITTED = device(Kind.HEAT_SIDE, new FlowControl.Passive(), new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, 40, 13)
            .withExchangerBypass(com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass.TUBE_PAIRED));
    /** The shell side of the same exchanger: the bypass is on the tubes. */
    static final Device FITTED_SHELL = device(Kind.HEAT_SIDE, new FlowControl.Passive(), new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.SHELL, 40, 13)
            .withExchangerBypass(com.wormzjl.icheme.science.equipment.EquipmentShape.ExchangerBypass.TUBE_PAIRED));
    static final Device AIR_COOLER = device(Kind.HEAT_SIDE, new FlowControl.Passive(), new HeatUnit(HeatSides.Unit.AIR_COOLER, HeatSides.Side.TUBE, 40, 0));
    static final Device KETTLE_TUBES = device(Kind.HEAT_SIDE, new FlowControl.Passive(), new HeatUnit(HeatSides.Unit.KETTLE, HeatSides.Side.TUBE, 40, 13));
    /** An in-line pump and compressor: a pipe carrying the mover's control. */
    static final Device PUMP = device(Kind.PIPE, new FlowControl.Pump(.006, 3e5), null);
    static final Device COMPRESSOR = device(Kind.PIPE, new FlowControl.Compressor(.5, 3), null);
    static final List<ControlOutput.Kind> HEAT = List.of(ControlOutput.Kind.HEAT_OUTLET, ControlOutput.Kind.HEAT_EFFORT);
    static final List<ControlOutput.Kind> MOVER = List.of(ControlOutput.Kind.MOVER_RUN, ControlOutput.Kind.MOVER_FLOW);

    private static List<ControlOutput.Kind> kinds(List<ControlOutput> outputs) {
        assertTrue(outputs.stream().allMatch(o -> o.host() == HOST));
        return outputs.stream().map(ControlOutput::kind).toList();
    }

    @Test
    void aHandlesIdentityDerivesFromItsHostAndKind() {
        var output = ControlOutput.of(HOST, ControlOutput.Kind.VALVE_MASS_FLOW);
        assertEquals(UUID.nameUUIDFromBytes("icheme:equipment-output:12:valve_mass_flow".getBytes(StandardCharsets.UTF_8)), output.id());
        assertEquals(output, ControlOutput.of(HOST, ControlOutput.Kind.VALVE_MASS_FLOW));
        assertNotEquals(output.id(), ControlOutput.of(HOST, ControlOutput.Kind.VALVE_PRESSURE).id());
        assertNotEquals(output.id(), ControlOutput.of(HOST + 1, ControlOutput.Kind.VALVE_MASS_FLOW).id());
        assertEquals(Dimension.MASS_FLOW, output.dimension());
        assertEquals(Dimension.STATE, ControlOutput.of(HOST, ControlOutput.Kind.VALVE_SWITCH).dimension());
        assertEquals(Dimension.FRACTION, ControlOutput.of(HOST, ControlOutput.Kind.STILL_FIRING).dimension());
        assertThrows(IllegalArgumentException.class, () -> ControlOutput.of(0, ControlOutput.Kind.COLUMN_FEED));
    }

    @Test
    void eachHostOffersItsHandles() {
        assertEquals(List.of(ControlOutput.Kind.VALVE_MASS_FLOW, ControlOutput.Kind.VALVE_VOLUME_FLOW, ControlOutput.Kind.VALVE_PRESSURE),
                kinds(ControlOutputs.channels(HOST, CONTROL_VALVE, false, false)), "a control valve: flow and pressure");
        assertEquals(List.of(ControlOutput.Kind.VALVE_SWITCH), kinds(ControlOutputs.channels(HOST, SHUTOFF, false, false)),
                "an automated shutoff valve: its switch");
        assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, valve(FlowControl.ControlValve.blanket()), false, false)),
                "a valve its fitting works (a gas blanketing valve): none");
        assertEquals(List.of(ControlOutput.Kind.DIVERTER_OUTLET), kinds(ControlOutputs.channels(HOST, DIVERTER, false, false)));
        // Brief 9 (owner decision of 2026-12-02): an exchanger side with no bypass has no actuator, so no handle (before: its
        // outlet temperature, which worked an internal bypass the exchanger has not had since 84eee721d, 2026-11-21).
        assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, EXCHANGER, false, false)), "an exchanger side with no bypass: none");
        assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, HEATER, false, false)), "a fired heater's coil: none");
        assertEquals(List.of(ControlOutput.Kind.STILL_FIRING), kinds(ControlOutputs.channels(HOST, POT, false, false)));
        assertEquals(List.of(ControlOutput.Kind.STILL_FIRING, ControlOutput.Kind.STILL_REFLUX),
                kinds(ControlOutputs.channels(HOST, POT, true, false)), "a still with a reflux valve");
        assertEquals(List.of(ControlOutput.Kind.COLUMN_FEED), kinds(ControlOutputs.channels(HOST, null, false, true)),
                "a column's host, no registration of its own");
        assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, null, false, false)));
    }

    /** Brief 17, 4.1: an indexed handle's name carries its index after its kind; an unindexed one's is as before. */
    @Test
    void anIndexedHandleCarriesItsIndexInItsName() {
        var steam = ControlOutput.of(HOST, ControlOutput.Kind.COLUMN_STEAM, 2);
        assertEquals(UUID.nameUUIDFromBytes("icheme:equipment-output:12:column_steam:2".getBytes(StandardCharsets.UTF_8)), steam.id());
        assertEquals(2, steam.index());
        assertNotEquals(steam.id(), ControlOutput.of(HOST, ControlOutput.Kind.COLUMN_STEAM, 1).id());
        assertEquals(ControlOutput.of(HOST, ControlOutput.Kind.COLUMN_REFLUX), ControlOutput.of(HOST, ControlOutput.Kind.COLUMN_REFLUX, 0));
        assertEquals(UUID.nameUUIDFromBytes("icheme:equipment-output:12:column_reflux".getBytes(StandardCharsets.UTF_8)),
                ControlOutput.of(HOST, ControlOutput.Kind.COLUMN_REFLUX).id());
        assertThrows(IllegalArgumentException.class, () -> ControlOutput.of(HOST, ControlOutput.Kind.COLUMN_STEAM), "a steam inlet is numbered");
        assertThrows(IllegalArgumentException.class, () -> ControlOutput.of(HOST, ControlOutput.Kind.COLUMN_REFLUX, 1), "a reflux is not");
        assertThrows(IllegalArgumentException.class, () -> ControlOutput.of(HOST, ControlOutput.Kind.VALVE_MASS_FLOW, 1));
    }

    /** Brief 17, 4.1: each new kind's dimension and its class (a column's set point, numbered, a plan over a saved fact). */
    @Test
    void theSetPointKindsHaveTheirDimensions() {
        var column = List.of(ControlOutput.Kind.COLUMN_CONDENSER, ControlOutput.Kind.COLUMN_REFLUX, ControlOutput.Kind.COLUMN_REBOILER,
                ControlOutput.Kind.COLUMN_STEAM, ControlOutput.Kind.COLUMN_DRAW, ControlOutput.Kind.COLUMN_PUMPAROUND);
        var others = List.of(ControlOutput.Kind.CONVERTER_RUN, ControlOutput.Kind.CONVERTER_RATE, ControlOutput.Kind.DESALTER_PRESSURE,
                ControlOutput.Kind.DESALTER_INTERFACE, ControlOutput.Kind.DESALTER_FEED, ControlOutput.Kind.DESALTER_RATIO,
                ControlOutput.Kind.BOILER_PRESSURE, ControlOutput.Kind.BOILER_TDS, ControlOutput.Kind.TOWER_TDS, ControlOutput.Kind.REACTOR_QUENCH,
                ControlOutput.Kind.ADSORBER_STEP_TIME, ControlOutput.Kind.ADSORBER_STEP_FEED, ControlOutput.Kind.ADSORBER_PURGE, ControlOutput.Kind.ADSORBER_RUN);
        for (var kind : ControlOutput.Kind.values()) {
            assertEquals(column.contains(kind), kind.column(), kind.name());
            assertEquals(column.contains(kind) || others.contains(kind), kind.setpoint(), kind.name());
            assertEquals(kind == ControlOutput.Kind.COLUMN_STEAM || kind == ControlOutput.Kind.COLUMN_DRAW
                    || kind == ControlOutput.Kind.COLUMN_PUMPAROUND || kind == ControlOutput.Kind.REACTOR_QUENCH, kind.indexed(), kind.name());
            if (kind.setpoint()) assertFalse(kind.heat() || kind.mover() || kind.shaft(), kind.name());
        }
        assertEquals(List.of(Dimension.TEMPERATURE, Dimension.NUMBER, Dimension.NUMBER, Dimension.NUMBER, Dimension.NUMBER, Dimension.NUMBER),
                column.stream().map(ControlOutput.Kind::dimension).toList());
        assertEquals(List.of(Dimension.STATE, Dimension.VOLUME_FLOW, Dimension.PRESSURE, Dimension.LEVEL, Dimension.MASS_FLOW, Dimension.FRACTION,
                        Dimension.PRESSURE, Dimension.FRACTION, Dimension.FRACTION, Dimension.MASS_FLOW,
                        Dimension.NUMBER, Dimension.NUMBER, Dimension.NUMBER, Dimension.STATE),
                others.stream().map(ControlOutput.Kind::dimension).toList());
    }

    /**
     * Brief 17, 4.1: a running column's host offers its feed, condenser, reflux, its reboiler where it has one, and each steam
     * inlet, draw and pumparound its set points hold, numbered from 1; a converter's vessel its run and rate; a desalter's
     * vessel with its built-in valves its four; none where the host is no column's loop output.
     */
    @Test
    void eachSetPointHostOffersItsHandles() {
        var stripped = new com.wormzjl.icheme.science.plant.column.Setpoints(10, 10, 320, 2.5, 0, new double[]{.1, .2}, new double[]{.3},
                new double[]{-4e4, -2e4});
        var outputs = ControlOutputs.channels(HOST, null, false, true, false, false, new ControlOutputs.Sets(stripped, false, false));
        assertEquals(List.of(ControlOutput.Kind.COLUMN_FEED, ControlOutput.Kind.COLUMN_CONDENSER, ControlOutput.Kind.COLUMN_REFLUX,
                ControlOutput.Kind.COLUMN_STEAM, ControlOutput.Kind.COLUMN_STEAM, ControlOutput.Kind.COLUMN_DRAW,
                ControlOutput.Kind.COLUMN_PUMPAROUND, ControlOutput.Kind.COLUMN_PUMPAROUND), kinds(outputs), "no reboiler: its handle is not offered");
        assertEquals(List.of(0, 0, 0, 1, 2, 1, 1, 2), outputs.stream().map(ControlOutput::index).toList());
        var reboiled = new com.wormzjl.icheme.science.plant.column.Setpoints(10, 10, 320, 2.5, 5e4, new double[0], new double[0], new double[0]);
        assertEquals(List.of(ControlOutput.Kind.COLUMN_FEED, ControlOutput.Kind.COLUMN_CONDENSER, ControlOutput.Kind.COLUMN_REFLUX,
                        ControlOutput.Kind.COLUMN_REBOILER),
                kinds(ControlOutputs.channels(HOST, null, false, true, false, false, new ControlOutputs.Sets(reboiled, false, false))));
        // A regenerator returns all of its condensate (batch 2026-12-25-amine-absorption): no ratio to set.
        assertEquals(List.of(ControlOutput.Kind.COLUMN_FEED, ControlOutput.Kind.COLUMN_CONDENSER, ControlOutput.Kind.COLUMN_REBOILER),
                kinds(ControlOutputs.inService(ControlOutputs.channels(HOST, null, false, true, false, false, new ControlOutputs.Sets(reboiled, false, false)), com.wormzjl.icheme.science.equipment.Overhead.RETURNS_ALL)));
        // An absorber offers none: its gas has no set, and its solvent's loop works a valve in that line.
        assertEquals(List.of(), kinds(ControlOutputs.inService(ControlOutputs.channels(HOST, null, false, true, false, false,
                new ControlOutputs.Sets(com.wormzjl.icheme.science.plant.column.Setpoints.absorber(10, 3), false, false)), com.wormzjl.icheme.science.equipment.Overhead.NONE)));
        assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(reboiled, false, false))),
                "no column loop output: none");
        assertEquals(List.of(ControlOutput.Kind.COLUMN_FEED), kinds(ControlOutputs.channels(HOST, null, false, true, false, false, ControlOutputs.Sets.NONE)),
                "a column that does not run: its feed only");
        assertEquals(List.of(ControlOutput.Kind.CONVERTER_RUN, ControlOutput.Kind.CONVERTER_RATE),
                kinds(ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, true, false))));
        assertEquals(List.of(ControlOutput.Kind.DESALTER_PRESSURE, ControlOutput.Kind.DESALTER_INTERFACE, ControlOutput.Kind.DESALTER_FEED,
                        ControlOutput.Kind.DESALTER_RATIO),
                kinds(ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, false, true))));
    }

    /** Brief 17, 4.5: every handle kind has its English name on the console and in the program; a numbered one takes its number. */
    @Test
    void everyHandleKindHasItsNames() throws java.io.IOException {
        com.google.gson.JsonObject lang;
        try (var in = ControlOutputsTest.class.getResourceAsStream("/assets/icheme/lang/en_us.json")) {
            lang = com.google.gson.JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
        for (var kind : ControlOutput.Kind.values()) {
            if (!kind.setpoint()) continue;
            String name = kind.name().toLowerCase(java.util.Locale.ROOT);
            for (var key : List.of("gui.icheme.control.flowsheet.output." + name, "gui.icheme.control.program.output_kind." + name)) {
                assertTrue(lang.has(key), key);
                assertEquals(kind.indexed(), lang.get(key).getAsString().contains("%s"), key);
            }
        }
    }

    @Test
    void aHeatSideWithAnActuatorAndAnInLineMoverOfferTheirHandles() {
        assertEquals(HEAT, kinds(ControlOutputs.channels(HOST, FITTED, false, false)), "the exchanger side whose bypass is fitted");
        assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, FITTED_SHELL, false, false)), "its other side: the bypass is not on it");
        assertEquals(HEAT, kinds(ControlOutputs.channels(HOST, AIR_COOLER, false, false)), "an air cooler: its fans");
        assertEquals(HEAT, kinds(ControlOutputs.channels(HOST, KETTLE_TUBES, false, false)), "a kettle's tubes: their bypass");
        assertFalse(BuiltInHosts.heat(new HeatUnit(HeatSides.Unit.KETTLE, HeatSides.Side.SHELL, 40, 13)), "a kettle's shell (a vessel): none");
        assertFalse(BuiltInHosts.heat(null));
        assertEquals(MOVER, kinds(ControlOutputs.channels(HOST, PUMP, false, false)), "an in-line pump: its run and set flow");
        assertEquals(MOVER, kinds(ControlOutputs.channels(HOST, COMPRESSOR, false, false)), "an in-line compressor");
        assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, PUMP, false, false, false, true)), "a shaft unit's casing: its drive's");
        assertFalse(BuiltInHosts.mover(new FlowControl.Compressor(.5, 3), true, false), "a constructed frame, with ports of its own: none");
        assertFalse(BuiltInHosts.mover(new FlowControl.Passive(), false, false), "no mover: none");
        for (var kind : HEAT) assertTrue(kind.heat() && !kind.mover() && !kind.shaft(), kind.name());
        for (var kind : MOVER) assertTrue(kind.mover() && !kind.heat() && !kind.shaft(), kind.name());
        assertEquals(Dimension.FRACTION, ControlOutput.of(HOST, ControlOutput.Kind.HEAT_EFFORT).dimension());
        assertEquals(Dimension.STATE, ControlOutput.of(HOST, ControlOutput.Kind.MOVER_RUN).dimension());
        assertEquals(Dimension.VOLUME_FLOW, ControlOutput.of(HOST, ControlOutput.Kind.MOVER_FLOW).dimension());
    }

    @Test
    void aReservedSideOrMoverOffersNone() {
        for (var device : List.of(FITTED, AIR_COOLER, KETTLE_TUBES, PUMP))
            assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, device, false, false, true, false)), "a column or a ratio works it");
        assertEquals(List.of(ControlOutput.Kind.VALVE_MASS_FLOW, ControlOutput.Kind.VALVE_VOLUME_FLOW, ControlOutput.Kind.VALVE_PRESSURE),
                kinds(ControlOutputs.channels(HOST, CONTROL_VALVE, false, false, true, false)), "a valve keeps its own rule");
    }

    @Test
    void eachShaftUnitKindOffersItsHandles() {
        var drive = List.of(ControlOutput.Kind.DRIVE_RUN, ControlOutput.Kind.DRIVE_SPEED);
        var pump = List.of(ControlOutput.Kind.DRIVE_RUN, ControlOutput.Kind.DRIVE_SPEED, ControlOutput.Kind.DRIVE_FLOW, ControlOutput.Kind.DRIVE_PRESSURE);
        var expected = new java.util.EnumMap<com.wormzjl.icheme.science.machine.ShaftNetwork.Kind, List<ControlOutput.Kind>>(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.class);
        for (var kind : com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.values()) expected.put(kind, List.of());
        expected.put(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.MOTOR, pump);
        expected.put(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.CREATIVE_MOTOR, pump);
        expected.put(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.STEAM_TURBINE, drive);
        expected.put(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.COMBUSTION_ENGINE, drive);
        expected.put(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GAS_TURBINE, drive);
        expected.put(com.wormzjl.icheme.science.machine.ShaftNetwork.Kind.GENERATOR, List.of(ControlOutput.Kind.GENERATOR_RUN, ControlOutput.Kind.GENERATOR_POWER));
        for (var e : expected.entrySet()) {
            var offered = ControlOutputs.drive(HOST, e.getKey());
            assertEquals(e.getValue(), kinds(offered), e.getKey() + ": a casing, a gearbox, a shaft and a Create coupling offer none");
            for (var o : offered) {
                assertEquals(HOST, o.host());
                assertTrue(o.kind().shaft());
            }
        }
        assertEquals(com.wormzjl.icheme.science.control.Dimension.SPEED, ControlOutput.of(HOST, ControlOutput.Kind.DRIVE_SPEED).dimension());
        assertEquals(com.wormzjl.icheme.science.control.Dimension.POWER, ControlOutput.of(HOST, ControlOutput.Kind.GENERATOR_POWER).dimension());
        for (var kind : ControlOutput.Kind.values())
            assertEquals(kind.name().startsWith("DRIVE_") || kind.name().startsWith("GENERATOR_"), kind.shaft(), kind.name());
    }

    static ControlSettings settings(Sensor.Unit unit, ControlSettings.Action action) {
        return new ControlSettings("LC-1", true, new UUID(9, 9), HOST, unit, 1, action);
    }

    static ControlInput input(Sensor.Kind kind, long source, String role) {
        return ControlInput.builtIn(40, source, "channel", kind, role);
    }

    private static ControlOutput.Kind resolve(ControlSettings s, ControlInput sensor, Device device, long unit) {
        var output = ControlOutputs.resolve(s, sensor, device, unit);
        if (output == null) return null;
        assertEquals(HOST, output.host());
        return output.kind();
    }

    @Test
    void aColumnLoopResolvesToTheFeedBeforeAnyDevice() {
        var flow = input(Sensor.Kind.FLOW, 40, "MOVER:OUTLET");
        var s = settings(Sensor.Unit.KILOGRAM_PER_SECOND, ControlSettings.Action.OUTLET);
        assertEquals(ControlOutput.Kind.COLUMN_FEED, resolve(s, flow, CONTROL_VALVE, 7), "a running column's feed valve");
        assertEquals(ControlOutput.Kind.COLUMN_FEED, resolve(s, null, null, 7));
        assertNull(resolve(s, flow, null, 0), "no device");
        assertNull(resolve(s, null, CONTROL_VALVE, 0), "no sensor");
    }

    @Test
    void anOnOffValveAStillAndADiverterResolveWhateverTheirSensor() {
        var level = input(Sensor.Kind.LEVEL, 40, "LEVEL");
        var outlet = settings(Sensor.Unit.HEIGHT_PERCENT, ControlSettings.Action.OUTLET);
        var inlet = settings(Sensor.Unit.HEIGHT_PERCENT, ControlSettings.Action.INLET);
        assertEquals(ControlOutput.Kind.VALVE_SWITCH, resolve(outlet, level, SHUTOFF, 0));
        assertEquals(ControlOutput.Kind.STILL_FIRING, resolve(inlet, level, POT, 0), "action INLET: the firing");
        assertEquals(ControlOutput.Kind.STILL_REFLUX, resolve(outlet, level, POT, 0), "action OUTLET: the reflux");
        assertEquals(ControlOutput.Kind.DIVERTER_OUTLET, resolve(outlet, input(Sensor.Kind.TEMPERATURE, 40, "STILL:HEAD_TEMPERATURE"), DIVERTER, 0));
    }

    @Test
    void aTemperatureSensorResolvesToItsOwnHeatOutletOnly() {
        var s = settings(Sensor.Unit.KELVIN, ControlSettings.Action.OUTLET);
        assertEquals(ControlOutput.Kind.HEAT_OUTLET, resolve(s, input(Sensor.Kind.TEMPERATURE, HOST, "HEAT:TUBE_OUTLET"), FITTED, 0));
        assertNull(resolve(s, input(Sensor.Kind.TEMPERATURE, HOST, "HEAT:TUBE_INLET"), FITTED, 0), "its inlet");
        assertNull(resolve(s, input(Sensor.Kind.TEMPERATURE, HOST + 1, "HEAT:TUBE_OUTLET"), FITTED, 0), "another side's outlet");
        // Brief 9 (owner decision of 2026-12-02): an exchanger side with no bypass fitted has no actuator, so no handle.
        assertNull(resolve(s, input(Sensor.Kind.TEMPERATURE, HOST, "HEAT:TUBE_OUTLET"), EXCHANGER, 0), "no bypass fitted");
        assertNull(resolve(s, input(Sensor.Kind.TEMPERATURE, HOST, "HEAT:RADIANT_OUTLET"), HEATER, 0), "a side it cannot control");
        assertNull(resolve(s, input(Sensor.Kind.TEMPERATURE, HOST, "HEAT:TUBE_OUTLET"), CONTROL_VALVE, 0), "no heat side");
    }

    @Test
    void aControlValveResolvesBySensorAndUnit() {
        var flow = input(Sensor.Kind.FLOW, 40, "MOVER:OUTLET");
        assertEquals(ControlOutput.Kind.VALVE_MASS_FLOW, resolve(settings(Sensor.Unit.KILOGRAM_PER_SECOND, ControlSettings.Action.OUTLET), flow, CONTROL_VALVE, 0));
        assertEquals(ControlOutput.Kind.VALVE_VOLUME_FLOW, resolve(settings(Sensor.Unit.CUBIC_METRE_PER_SECOND, ControlSettings.Action.OUTLET), flow, CONTROL_VALVE, 0));
        assertEquals(ControlOutput.Kind.VALVE_PRESSURE, resolve(settings(Sensor.Unit.ABSOLUTE_PASCAL, ControlSettings.Action.OUTLET),
                input(Sensor.Kind.PRESSURE, 40, "MOVER:INLET"), CONTROL_VALVE, 0));
        assertEquals(ControlOutput.Kind.VALVE_MASS_FLOW, resolve(settings(Sensor.Unit.ABSOLUTE_PASCAL, ControlSettings.Action.INLET),
                input(Sensor.Kind.PRESSURE, 40, "MOVER:INLET"), CONTROL_VALVE, 0), "a valve that lets gas in passes a flow");
        assertEquals(ControlOutput.Kind.VALVE_VOLUME_FLOW, resolve(settings(Sensor.Unit.METRE, ControlSettings.Action.INLET),
                input(Sensor.Kind.LEVEL, 40, "LEVEL"), CONTROL_VALVE, 0), "a level loop plans a volume flow");
        assertNull(resolve(settings(Sensor.Unit.REVOLUTIONS_PER_MINUTE, ControlSettings.Action.OUTLET),
                input(Sensor.Kind.SPEED, 40, "SPEED"), CONTROL_VALVE, 0), "a sensor a valve does not regulate on");
        assertNull(resolve(settings(Sensor.Unit.KILOGRAM_PER_SECOND, ControlSettings.Action.OUTLET), flow, HEATER, 0), "no control valve");
    }

    @Test
    void aPlannedValvesKindFollowsItsSource() {
        assertEquals(ControlOutput.Kind.VALVE_PRESSURE, ControlOutputs.valveKind(new FlowControl.ControlValve(FlowControl.ValveSource.PRESSURE, 2e5, new UUID(5, 1), 1)));
        assertEquals(ControlOutput.Kind.VALVE_VOLUME_FLOW, ControlOutputs.valveKind(new FlowControl.ControlValve(FlowControl.ValveSource.VOLUME_FLOW, .01, new UUID(5, 1), 1)));
        assertEquals(ControlOutput.Kind.VALVE_MASS_FLOW, ControlOutputs.valveKind(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2, new UUID(5, 1), 1)));
        assertEquals(ControlOutput.Kind.VALVE_SWITCH, ControlOutputs.valveKind(FlowControl.ControlValve.onOff()));
    }

    /**
     * WP8: a boiler offers its drum set and its target (the firing limit is gone: boiler revision, the owner's "remove that
     * limit %"); a tower its target.
     */
    @Test
    void aBoilerOffersItsSetPoints() {
        assertEquals(List.of(ControlOutput.Kind.BOILER_PRESSURE, ControlOutput.Kind.BOILER_TDS),
                kinds(ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, false, false, true, false))));
        assertEquals(List.of(ControlOutput.Kind.TOWER_TDS),
                kinds(ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, false, false, false, true))));
        for (var kind : List.of(ControlOutput.Kind.BOILER_PRESSURE, ControlOutput.Kind.BOILER_TDS, ControlOutput.Kind.TOWER_TDS))
            assertTrue(kind.setpoint() && !kind.column(), kind + ": a plan over its saved fact, no band");
    }

    /** Batch 2026-12-25-pressure-swing-adsorption, W3: an adsorber set offers its step's two figures, its purge and its sequencer's run; its pressures have no handle. */
    @Test
    void anAdsorberSetOffersItsSequencersSettings() {
        assertEquals(List.of(ControlOutput.Kind.ADSORBER_STEP_TIME, ControlOutput.Kind.ADSORBER_STEP_FEED, ControlOutput.Kind.ADSORBER_PURGE, ControlOutput.Kind.ADSORBER_RUN),
                kinds(ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, false, false, false, false, null, true))));
        assertEquals(List.of("control.position.stop", "control.position.run"), com.wormzjl.icheme.client.gui.common.ControlColumns.positions("ADSORBER_RUN", key -> key), "its console key has two positions");
    }

    /**
     * W4.1: a trickle-bed reactor offers one quench flow set for each distributor that injects, numbered by the distributor's
     * place from the top (the pages' valve numbers); a reactor of one zone, or with no injecting distributor, offers none.
     */
    @Test
    void aReactorOffersOneQuenchSetForEachInjectingDistributor() {
        // Four zones, three distributors; the second does not inject (mask 0b101).
        var reactor = reactor(4, 0b101);
        var outputs = ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, false, false, false, false, reactor));
        assertEquals(List.of(ControlOutput.of(HOST, ControlOutput.Kind.REACTOR_QUENCH, 1), ControlOutput.of(HOST, ControlOutput.Kind.REACTOR_QUENCH, 3)), outputs);
        assertEquals(UUID.nameUUIDFromBytes("icheme:equipment-output:12:reactor_quench:3".getBytes(StandardCharsets.UTF_8)), outputs.get(1).id(),
                "its identity names its distributor");
        assertEquals(List.of(), ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, false, false, false, false, reactor(1, 0))),
                "one zone: no distributor");
        assertEquals(List.of(), ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, false, false, false, false, reactor(3, 0))),
                "no distributor injects");
        assertEquals(List.of(), ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, false, false, false, false)),
                "no reactor");
        var kind = ControlOutput.Kind.REACTOR_QUENCH;
        assertTrue(kind.setpoint() && kind.indexed() && !kind.column(), "a plan over its saved fact, keyed by its index, no band");
        assertFalse(kind.heat() || kind.mover() || kind.shaft());
        assertThrows(IllegalArgumentException.class, () -> ControlOutput.of(HOST, kind), "a quench handle is numbered");
    }

    /**
     * One number for a quench valve everywhere: its distributor's place from the top. Three zones, the first distributor not
     * injecting and the second injecting: the page's valve number, its tag and its handle's index are all 2.
     */
    @Test
    void aQuenchValveIsNumberedByItsDistributorsPlaceEverywhere() {
        var injects = new boolean[]{false, true};
        var in = com.wormzjl.icheme.client.gui.common.ReactorColumnTest.input(injects, null, null);
        assertArrayEquals(new int[]{0, 2}, in.valves(), "the page's valve number");
        assertEquals("FV-2", com.wormzjl.icheme.client.gui.common.ReactorColumn.tag(in.valves()[1]), "its tag");
        var outputs = ControlOutputs.channels(HOST, null, false, false, false, false, new ControlOutputs.Sets(null, false, false, false, false, reactor(3, 0b10)));
        assertEquals(List.of(ControlOutput.of(HOST, ControlOutput.Kind.REACTOR_QUENCH, 2)), outputs, "its handle's index");
    }

    /** A reactor's facts of {@code zones} zones of 2 m whose distributors inject where {@code mask} has a bit, valves of 5 kg/s. */
    static com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Reactor reactor(int zones, int mask) {
        var heights = new double[zones];
        java.util.Arrays.fill(heights, 2);
        var valves = new double[zones - 1];
        java.util.Arrays.fill(valves, 5);
        return new com.wormzjl.icheme.runtime.fluid.FluidDeviceSpec.Reactor(2, heights, mask, valves, new int[0], new double[0],
                true, 30e5, new double[zones - 1], 0, 0);
    }
}
