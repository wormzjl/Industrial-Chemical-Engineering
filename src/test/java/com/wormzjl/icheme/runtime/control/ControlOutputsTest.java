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
        assertEquals(List.of(ControlOutput.Kind.HEAT_OUTLET), kinds(ControlOutputs.channels(HOST, EXCHANGER, false, false)),
                "a controllable heat side: its outlet temperature");
        assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, HEATER, false, false)), "a fired heater's coil: none");
        assertEquals(List.of(ControlOutput.Kind.STILL_FIRING), kinds(ControlOutputs.channels(HOST, POT, false, false)));
        assertEquals(List.of(ControlOutput.Kind.STILL_FIRING, ControlOutput.Kind.STILL_REFLUX),
                kinds(ControlOutputs.channels(HOST, POT, true, false)), "a still with a reflux valve");
        assertEquals(List.of(ControlOutput.Kind.COLUMN_FEED), kinds(ControlOutputs.channels(HOST, null, false, true)),
                "a column's host, no registration of its own");
        assertEquals(List.of(), kinds(ControlOutputs.channels(HOST, null, false, false)));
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
        assertEquals(ControlOutput.Kind.HEAT_OUTLET, resolve(s, input(Sensor.Kind.TEMPERATURE, HOST, "HEAT:TUBE_OUTLET"), EXCHANGER, 0));
        assertNull(resolve(s, input(Sensor.Kind.TEMPERATURE, HOST, "HEAT:TUBE_INLET"), EXCHANGER, 0), "its inlet");
        assertNull(resolve(s, input(Sensor.Kind.TEMPERATURE, HOST + 1, "HEAT:TUBE_OUTLET"), EXCHANGER, 0), "another side's outlet");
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
}
