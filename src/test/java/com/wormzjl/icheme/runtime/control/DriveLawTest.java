package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.ShaftUnit;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.Signal;
import com.wormzjl.icheme.science.control.Wire;
import com.wormzjl.icheme.science.equipment.MachineDuty;
import com.wormzjl.icheme.science.machine.ShaftNetwork;
import com.wormzjl.icheme.science.machine.ShaftTrain;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A drive's and a generator's laws (control system brief 8, step 3): the handle a sensor's kind means, the flow and pressure
 * laws' numbers with the casing in the valve's place, their refusal words, and a program's native pair on a shaft unit.
 */
class DriveLawTest {
    private static final long MOTOR = 100, TURBINE = 110, TURBINE_STEAM = 111, GENERATOR = 120, CASING_FLUID = 7;
    private static final UUID BOX = new UUID(0, 9);

    private static PhysicalFluidTopology.Position cell(int x) {
        return new PhysicalFluidTopology.Position("minecraft:overworld", x, 64, 0);
    }

    private static ShaftUnit unit(long id, ShaftNetwork.Kind kind, long fluid) {
        return new ShaftUnit(id, kind, cell((int) id), 0, List.of(new ShaftUnit.End(cell((int) id), 1, 0, 0, true)), fluid,
                11e3, 2950, 2, MachineDuty.Drive.VARIABLE, ShaftUnit.Settings.DEFAULT, ShaftTrain.Trip.NONE, null);
    }

    private static ControlSettings loop(long output, ControlInput sensor, Sensor.Unit unit) {
        return new ControlSettings("", true, sensor.instance(), output, unit, 1, ControlSettings.Action.OUTLET);
    }

    @Test
    void aDrivesHandleFollowsItsSensorsKindAndOwnChannelsOnly() {
        var motor = unit(MOTOR, ShaftNetwork.Kind.MOTOR, 0);
        var flow = ControlInput.builtIn(40, 40, "outlet_flow", Sensor.Kind.FLOW, "MOVER:OUTLET");
        var pressure = ControlInput.builtIn(41, 41, "outlet_pressure", Sensor.Kind.PRESSURE, "OUTLET");
        var level = ControlInput.builtIn(42, 42, "level", Sensor.Kind.LEVEL, "LEVEL");
        var temperature = ControlInput.builtIn(43, 43, "outlet_temperature", Sensor.Kind.TEMPERATURE, "OUTLET");
        var ownSpeed = ControlInput.builtIn(MOTOR, 0, "shaft_speed", Sensor.Kind.SPEED, "SPEED");
        var otherSpeed = ControlInput.builtIn(MOTOR + 1, 0, "shaft_speed", Sensor.Kind.SPEED, "SPEED");
        assertEquals(ControlOutput.Kind.DRIVE_FLOW, ControlOutputs.drive(loop(MOTOR, flow, Sensor.Unit.KILOGRAM_PER_SECOND), flow, motor).kind());
        assertEquals(ControlOutput.Kind.DRIVE_PRESSURE, ControlOutputs.drive(loop(MOTOR, pressure, Sensor.Unit.ABSOLUTE_PASCAL), pressure, motor).kind());
        assertEquals(ControlOutput.Kind.DRIVE_FLOW, ControlOutputs.drive(loop(MOTOR, level, Sensor.Unit.METRE), level, motor).kind(), "a level pump holds a flow");
        assertEquals(ControlOutput.Kind.DRIVE_SPEED, ControlOutputs.drive(loop(MOTOR, ownSpeed, Sensor.Unit.REVOLUTIONS_PER_MINUTE), ownSpeed, motor).kind());
        assertNull(ControlOutputs.drive(loop(MOTOR, otherSpeed, Sensor.Unit.REVOLUTIONS_PER_MINUTE), otherSpeed, motor), "another unit's speed");
        assertNull(ControlOutputs.drive(loop(MOTOR, temperature, Sensor.Unit.KELVIN), temperature, motor), "SELECT A MEASUREMENT");
        // A steam turbine: its speed channel stands on its fluid device; it regulates no casing.
        var turbine = unit(TURBINE, ShaftNetwork.Kind.STEAM_TURBINE, TURBINE_STEAM);
        var turbineSpeed = ControlInput.builtIn(TURBINE_STEAM, TURBINE_STEAM, "shaft_speed", Sensor.Kind.SPEED, "SPEED");
        assertEquals(ControlOutput.Kind.DRIVE_SPEED, ControlOutputs.drive(loop(TURBINE, turbineSpeed, Sensor.Unit.REVOLUTIONS_PER_MINUTE), turbineSpeed, turbine).kind());
        assertNull(ControlOutputs.drive(loop(TURBINE, flow, Sensor.Unit.KILOGRAM_PER_SECOND), flow, turbine));
        // A generator: its own electric power only.
        var generator = unit(GENERATOR, ShaftNetwork.Kind.GENERATOR, 0);
        var ownPower = ControlInput.builtIn(GENERATOR, 0, "electric_power", Sensor.Kind.POWER, "ELECTRIC_POWER");
        var shaftPower = ControlInput.builtIn(GENERATOR, 0, "shaft_power", Sensor.Kind.POWER, "SHAFT_POWER");
        var otherPower = ControlInput.builtIn(MOTOR, 0, "electric_power", Sensor.Kind.POWER, "ELECTRIC_POWER");
        assertEquals(ControlOutput.Kind.GENERATOR_POWER, ControlOutputs.drive(loop(GENERATOR, ownPower, Sensor.Unit.WATT), ownPower, generator).kind());
        assertNull(ControlOutputs.drive(loop(GENERATOR, shaftPower, Sensor.Unit.WATT), shaftPower, generator));
        assertNull(ControlOutputs.drive(loop(GENERATOR, otherPower, Sensor.Unit.WATT), otherPower, generator));
        assertNull(ControlOutputs.drive(loop(GENERATOR, ownSpeed, Sensor.Unit.REVOLUTIONS_PER_MINUTE), ownSpeed, generator));
        assertNull(ControlOutputs.drive(loop(MOTOR, ownPower, Sensor.Unit.WATT), ownPower, unit(MOTOR, ShaftNetwork.Kind.CASING, CASING_FLUID)), "a casing hosts none");
    }

    @Test
    void theFlowLawCorrectsTheCasingsFlowForTheSeriesLine() {
        // Goal 10 kg/s, reading 8 kg/s, the casing at 0.0100 m3/s: 0.0125 m3/s.
        var held = HoldLaws.driveFlow(8, 8, 10, Sensor.Unit.KILOGRAM_PER_SECOND, .0100, 998);
        assertFalse(held.refused());
        assertEquals(.0125, held.out().value(), 1e-15);
        assertEquals(Dimension.VOLUME_FLOW, held.out().dimension());
        // Nothing flows: a volume goal as it is, a mass goal over the suction density, else NO SIGNAL.
        assertEquals(.006, HoldLaws.driveFlow(0, 0, .006, Sensor.Unit.CUBIC_METRE_PER_SECOND, 0, Double.NaN).out().value(), 0);
        assertEquals(.01, HoldLaws.driveFlow(0, 0, 10, Sensor.Unit.KILOGRAM_PER_SECOND, 0, 1000).out().value(), 1e-15);
        assertEquals(ProgramRun.NO_SIGNAL, HoldLaws.driveFlow(0, 0, 10, Sensor.Unit.KILOGRAM_PER_SECOND, 0, Double.NaN).status());
        assertEquals("REVERSE FLOW", HoldLaws.driveFlow(-1, -1, 10, Sensor.Unit.KILOGRAM_PER_SECOND, .01, 998).status());
    }

    @Test
    void thePressureLawAddsTheLinesLossOnTheDischargeSide() {
        // Discharge 6.0e5 Pa, reading 5.2e5, goal 5.5e5: 6.3e5 Pa.
        var held = HoldLaws.drivePressure(ControlSettings.Action.INLET, 6.0e5, 5.2e5, 5.5e5);
        assertEquals(6.3e5, held.out().value(), 1e-9);
        assertEquals(6.3e5, HoldLaws.drivePressure(null, 6.0e5, 5.2e5, 5.5e5).out().value(), 1e-9, "a side not known holds");
        assertEquals("CHECK FLOW DIRECTION", HoldLaws.drivePressure(ControlSettings.Action.OUTLET, 6.0e5, 5.2e5, 5.5e5).status(),
                "a sensor on the suction side");
        assertEquals(ProgramRun.NO_SIGNAL, HoldLaws.drivePressure(ControlSettings.Action.INLET, Double.NaN, 5.2e5, 5.5e5).status(), "no booking yet");
        assertEquals(1, HoldLaws.drivePressure(ControlSettings.Action.INLET, 1e5, 9e5, 1e5).out().value(), 0, "at least 1 Pa");
    }

    /** A plant of one shaft unit {@code shaft} (null: none), its native law's answer the sp. */
    private static final class Plant implements ProgramRun.Plant {
        final ShaftUnit shaft;
        int natives;

        Plant(ShaftUnit shaft) {
            this.shaft = shaft;
        }

        public boolean wired(UUID panel, long host) { return true; }
        public PhysicalFluidTopology.Device device(long host) { return null; }
        public ShaftUnit shaft(long host) { return shaft != null && shaft.id() == host ? shaft : null; }
        public long columnLoop(long host) { return 0; }
        public boolean reserved(long host) { return false; }
        public List<ControlOutput> channels(long host) { return shaft == null ? List.of() : ControlOutputs.drive(host, shaft.kind()); }
        public boolean coupled(long source, long host) { return true; }
        public ControlSettings.Action action(long sensorHost, long host) { return null; }

        public Scan.Regulator nativeLaw(UUID key, ControlSettings settings, ControlInput sensor, Sensor.Reading reading,
                                        ControlOutput output, long unit) {
            natives++;
            return (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(sp.value(), output.dimension()));
        }

        public ProgramRun.Put inForce(ControlOutput output) { return null; }
    }

    private static ProgramRun.Result run(Plant plant, ControlInput input, double reading, double sp, ControlOutput output) {
        var blocks = List.<Block>of(
                new Block.Tag("t", input.instance(), Dimension.SPEED),
                new Block.Constant("sp", Dimension.SPEED, sp),
                new Block.Hold("hold", 0, 5000, Block.Hold.Action.AUTO, output.dimension()),
                new Block.Handle("out", output.id(), Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("t", 0, "hold", 0), new Wire("sp", 0, "hold", 1), new Wire("hold", 0, "out", 0));
        var places = new HashMap<String, ProgramFacts.Place>();
        for (int i = 0; i < blocks.size(); i++) places.put(blocks.get(i).id(), new ProgramFacts.Place(60 * i, 0));
        var facts = new ProgramFacts(true, new Program(blocks, wires), places, Map.of("out", output));
        var read = new Sensor.Reading(input.instance(), input.kind(), input.channel(), reading, 0, 10, 100, Instrument.Availability.AVAILABLE);
        return ProgramRun.run(plant, BOX, 7, facts, facts.compile(), Map.of(input.instance(), input), Map.of(input.instance(), read), Scan.Memory.EMPTY, 5);
    }

    @Test
    void aProgramHoldsAMotorsOwnSpeedAsANativePairAndAMissingUnitIsAMissingDevice() {
        var speed = ControlOutput.of(MOTOR, ControlOutput.Kind.DRIVE_SPEED);
        var own = ControlInput.builtIn(MOTOR, 0, "shaft_speed", Sensor.Kind.SPEED, "SPEED");
        var plant = new Plant(unit(MOTOR, ShaftNetwork.Kind.MOTOR, 0));
        var result = run(plant, own, 1400, 1500, speed);
        assertEquals(ProgramRun.CONTROLLING, result.status());
        assertEquals(1, plant.natives, "the engine's law: the target");
        assertEquals(new HandleWrite.Value(1500), result.writes().get(speed), "the order's speed, rpm");
        var gone = run(new Plant(null), own, 1400, 1500, speed);
        assertTrue(gone.status().startsWith(ProgramRun.MISSING_DEVICE), gone.status());
        assertTrue(gone.writes().isEmpty());
    }

    @Test
    void aRunHandleTakesNoHold() {
        var laws = new HoldLaws(null, null, BOX, loop(MOTOR, ControlInput.builtIn(MOTOR, 0, "shaft_speed", Sensor.Kind.SPEED, "SPEED"),
                Sensor.Unit.REVOLUTIONS_PER_MINUTE), null, null, ControlOutput.of(MOTOR, ControlOutput.Kind.DRIVE_RUN), 0);
        var block = new Block.Hold("hold", 0, 1, Block.Hold.Action.AUTO, Dimension.NUMBER);
        assertThrows(IllegalStateException.class, () -> laws.hold(block, Signal.of(1, Dimension.SPEED), Signal.of(1, Dimension.SPEED), new double[0], 5));
    }

    @Test
    void aLevelPumpBelowItsTargetWritesNoFlowAndThatIsAnOrderForNone() {
        // The drive's level law is the valve's balance with the casing as the actuator (HoldLaws.level): a vessel 2 m3 below
        // its target on an emptying pump asks for no flow (clamped at 0), first decision and sampled alike.
        assertEquals(0, InventoryControl.target(3, 5, 0, Double.NaN, 0, 5, true), "first decision: the level error alone");
        assertEquals(0, InventoryControl.target(3, 5, .01, 3.1, 5, 5, true), "sampled: the balance less the error");
        // That write is a REGULATE_FLOW order of 0 (DriveOrderTest: the train slows to its lowest speed).
        var writes = Map.<ControlOutput, HandleWrite>of(ControlOutput.of(MOTOR, ControlOutput.Kind.DRIVE_FLOW), new HandleWrite.Value(0));
        assertEquals(new com.wormzjl.icheme.runtime.fluid.DriveOrder(null, ShaftTrain.Mode.REGULATE_FLOW, 0), ControlPlans.order(writes));
    }
}
