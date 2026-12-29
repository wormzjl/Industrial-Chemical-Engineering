package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.fluid.HeatUnit;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Device;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Scan;
import com.wormzjl.icheme.science.control.SearchLaw;
import com.wormzjl.icheme.science.control.Signal;
import com.wormzjl.icheme.science.control.Wire;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.PipeResistance;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A control box's saved program at a cadence (batch 2026-12-01-control-system, brief 3 step 3), run on a fake plant: the
 * template as a native pair, the filter changeover, the search hold, the refusals and fail actions, a reserved handle, an
 * output conflict, cells over a save and a load, and a level hold behind a select (the override).
 */
class ProgramRunTest {
    private static final String DIM = "minecraft:overworld";
    private static final UUID BOX = new UUID(0, 2);
    private static final long VALVE = 12, VALVE_A = 30, VALVE_B = 31, POT = 70;
    private static final PipeResistance.Geometry PIPE = new PipeResistance.Geometry(1, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final FlowControl.ControlValve LAW = new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 2, new UUID(5, 1), 3);

    private static Device pipe(long host, FlowControl control) {
        return Device.builder(host, new Position(DIM, (int) host, 64, 0), Kind.PIPE, Direction.EAST, PIPE, control).build();
    }

    private static final ControlOutput MASS = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
    private static final ControlOutput SWITCH_A = ControlOutput.of(VALVE_A, ControlOutput.Kind.VALVE_SWITCH);
    private static final ControlOutput SWITCH_B = ControlOutput.of(VALVE_B, ControlOutput.Kind.VALVE_SWITCH);
    private static final ControlInput FLOW = ControlInput.builtIn(40, 40, "outlet_flow", Sensor.Kind.FLOW, "MOVER:OUTLET");
    private static final ControlInput INLET = ControlInput.builtIn(50, 50, "inlet_pressure", Sensor.Kind.PRESSURE, "INLET");
    private static final ControlInput OUTLET = ControlInput.builtIn(50, 50, "outlet_pressure", Sensor.Kind.PRESSURE, "OUTLET");
    private static final ControlInput HEAT = ControlInput.builtIn(60, 60, "outlet_temperature", Sensor.Kind.TEMPERATURE, "OUTLET");

    /** A plant a test sets: devices, cables, reservations, plans in force, and the native law's answer. */
    private static final class Fake implements ProgramRun.Plant {
        final Map<Long, Device> devices = new HashMap<>();
        final Set<Long> unwired = new HashSet<>(), reserved = new HashSet<>();
        final Map<ControlOutput, ProgramRun.Put> inForce = new HashMap<>();
        final List<ControlSettings> natives = new ArrayList<>();
        boolean coupled = true;
        /** The engine's law: the target as a mass flow (no series correction). */
        Scan.Regulator law = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(sp.value(), Dimension.MASS_FLOW));

        Fake() {
            devices.put(VALVE, pipe(VALVE, LAW));
            devices.put(VALVE_A, pipe(VALVE_A, FlowControl.ControlValve.onOff()));
            devices.put(VALVE_B, pipe(VALVE_B, FlowControl.ControlValve.onOff()));
            devices.put(POT, Device.builder(POT, new Position(DIM, (int) POT, 64, 0), Kind.RESERVOIR, Direction.EAST, PIPE, new FlowControl.Passive())
                    .heat(new HeatUnit(HeatSides.Unit.STILL, HeatSides.Side.POT, 2, 0)).build());
        }

        public boolean wired(UUID panel, long host) { return !unwired.contains(host); }
        public Device device(long host) { return devices.get(host); }
        public long columnLoop(long host) { return 0; }
        public boolean reserved(long host) { return reserved.contains(host); }
        public List<ControlOutput> channels(long host) { return ControlOutputs.channels(host, devices.get(host), host == POT, false); }
        public boolean coupled(long source, long host) { return coupled; }
        public ControlSettings.Action action(long sensorHost, long host) { return null; }

        /** The side the gas joined to a pressure's sensor gives, where the lines tell none. */
        ControlSettings.Action gas;

        public ControlSettings.Action gasAction(long sensorSource, long host) { return gas; }

        public Scan.Regulator nativeLaw(UUID key, ControlSettings settings, ControlInput sensor, Sensor.Reading reading,
                                        ControlOutput output, long unit) {
            assertEquals(ProgramRun.key(BOX, "hold"), key);
            natives.add(settings);
            return law;
        }

        public ProgramRun.Put inForce(ControlOutput output) { return inForce.get(output); }

        /** The density in the valve's pipe, kg/m³: NaN, none known, unless a test sets it. */
        double density = Double.NaN;

        public double density(long host) { return density; }

        final Map<ControlOutput, Double> standing = new HashMap<>();

        public double standing(ControlOutput output) { return standing.getOrDefault(output, Double.NaN); }
    }

    private static Sensor.Reading reading(ControlInput input, double value, double secondary) {
        return new Sensor.Reading(input.instance(), input.kind(), input.channel(), value, secondary, 10, 100, Instrument.Availability.AVAILABLE);
    }

    private static ProgramFacts facts(List<Block> blocks, List<Wire> wires, Map<String, ControlOutput> handles) {
        var places = new HashMap<String, ProgramFacts.Place>();
        for (int i = 0; i < blocks.size(); i++) places.put(blocks.get(i).id(), new ProgramFacts.Place(60 * i, 0));
        return new ProgramFacts(true, new Program(blocks, wires), places, handles);
    }

    /** A plant, a program and its last memory: one scan a call, as {@code ControlLaw} keeps it. */
    private static final class Box {
        final Fake plant = new Fake();
        final ProgramFacts facts;
        final Map<UUID, ControlInput> sensors = new HashMap<>();
        final Map<UUID, Sensor.Reading> readings = new HashMap<>();
        Scan.Memory memory = Scan.Memory.EMPTY;

        Box(ProgramFacts facts, ControlInput... inputs) {
            this.facts = facts;
            for (var input : inputs) sensors.put(input.instance(), input);
        }

        void read(ControlInput input, double value, double secondary) {
            readings.put(input.instance(), reading(input, value, secondary));
        }

        ProgramRun.Result scan() {
            var result = ProgramRun.run(plant, BOX, 7, facts, facts.compile(), sensors, readings, memory, 5);
            memory = result.memory();
            return result;
        }
    }

    private static HandleWrite valve(FlowControl.ControlValve law) {
        return new HandleWrite.Valve(law);
    }

    private static final HandleWrite OPEN = valve(FlowControl.ControlValve.onOff().withMassTarget(1)),
            CLOSED = valve(FlowControl.ControlValve.onOff().withMassTarget(0));

    // ---- (a) the template as a saved program -----------------------------------------------------------------------------

    @Test
    void theTemplateOnAFlowmeterAndItsValveIsANativePairAndWritesAsTheSimpleForm() {
        var s = new ControlSettings("FIC-1", true, FLOW.instance(), VALVE, Sensor.Unit.KILOGRAM_PER_SECOND, 1.5, ControlSettings.Action.OUTLET);
        var template = ControlTemplates.of(MASS, s, FLOW);
        var box = new Box(facts(template.blocks(), template.wires(), Map.of(ControlTemplates.OUT, MASS)), FLOW);
        box.read(FLOW, 1.2, .0012);
        var result = box.scan();
        assertEquals(ProgramRun.CONTROLLING, result.status());
        // The engine's law ran on the settings the pair stands for: the simple form's.
        assertEquals(1, box.plant.natives.size());
        var stands = box.plant.natives.getFirst();
        assertEquals(List.of(s.sensor(), s.output(), s.unit(), s.target(), s.action()),
                List.of(stands.sensor(), stands.output(), stands.unit(), stands.target(), stands.action()));
        // The write is decide's for the law's answer: the sensor's identity, the box's revision, the valve's other targets.
        var expected = ControlLaw.write(MASS, 1.5, Dimension.MASS_FLOW, box.plant.device(VALVE), FLOW.instance(), 7, 0).write();
        assertEquals(expected, result.writes().get(MASS));
        assertEquals(valve(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, LAW.targetPressure(), 1.5, LAW.volumeTarget(),
                FLOW.instance(), 7)), result.writes().get(MASS));
        // A pair on two processes is refused as the simple form refuses it, and its handle holds its plan in force.
        box.plant.coupled = false;
        var held = valve(LAW.withMassTarget(.7));
        box.plant.inForce.put(MASS, new ProgramRun.Put(MASS, held));
        result = box.scan();
        assertEquals("NOT SAME PROCESS · LAST SETPOINT", result.status());
        assertEquals(Map.of(MASS, held), result.writes());
    }

    /** S49: a pressure held by a valve that feeds it is the engine's law on any of the valve's handles, its answer the mass flow it is; on any other side a flow is the search's. */
    @Test
    void aPressureOnTheValveThatFeedsItIsANativePair() {
        for (var kind : List.of(ControlOutput.Kind.VALVE_MASS_FLOW, ControlOutput.Kind.VALVE_VOLUME_FLOW, ControlOutput.Kind.VALVE_PRESSURE)) {
            var out = ControlOutput.of(VALVE, kind);
            var blocks = List.<Block>of(new Block.Tag("t", INLET.instance(), Dimension.PRESSURE), new Block.Constant("sp", Dimension.PRESSURE, 138e5),
                    new Block.Hold("hold", 0, 2, Block.Hold.Action.AUTO, out.dimension()), new Block.Handle("out", out.id(), Block.Handle.Fail.HOLD, 0));
            var wires = List.of(new Wire("t", 0, "hold", 0), new Wire("sp", 0, "hold", 1), new Wire("hold", 0, "out", 0));
            var box = new Box(facts(blocks, wires, Map.of("out", out)), INLET);
            box.plant.gas = ControlSettings.Action.INLET;
            box.plant.law = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(.35, Dimension.MASS_FLOW));
            box.read(INLET, 130e5, 0);
            var result = box.scan();
            assertEquals(ProgramRun.CONTROLLING, result.status(), kind.name());
            assertEquals(ControlSettings.Action.INLET, box.plant.natives.getFirst().action());
            assertEquals(ControlLaw.write(out, .35, Dimension.MASS_FLOW, box.plant.device(VALVE), INLET.instance(), 7, 0).write(), result.writes().get(out), kind.name());
            var other = new Box(facts(blocks, wires, Map.of("out", out)), INLET);
            other.read(INLET, 130e5, 0);
            other.scan();
            assertEquals(kind == ControlOutput.Kind.VALVE_PRESSURE ? 1 : 0, other.plant.natives.size(), "no side known: as an outlet valve, " + kind);
        }
    }

    @Test
    void aTagReadsTheUnitItsDimensionAsks() {
        var flow = reading(FLOW, 2, .002);
        assertEquals(Sensor.Unit.KILOGRAM_PER_SECOND, ProgramRun.unit(flow, Dimension.MASS_FLOW));
        assertEquals(Sensor.Unit.CUBIC_METRE_PER_SECOND, ProgramRun.unit(flow, Dimension.VOLUME_FLOW));
        assertEquals(Sensor.Unit.KILOGRAM_PER_SECOND, ProgramRun.unit(flow, Dimension.NUMBER), "a plain number reads the primary unit");
        assertNull(ProgramRun.unit(flow, Dimension.PRESSURE));
        var alarm = ControlInput.builtIn(41, 41, "alarm_gas", Sensor.Kind.ALARM, "ALARM");
        assertEquals(Sensor.Unit.STATE, ProgramRun.unit(reading(alarm, 2, 0), Dimension.STATE));
        // One reading in two dimensions; a gas alarm's 2 reads on.
        var plant = new Fake();
        var sensors = Map.of(FLOW.instance(), FLOW, alarm.instance(), alarm);
        var readings = Map.of(FLOW.instance(), flow, alarm.instance(), reading(alarm, 2, 0));
        assertEquals(Signal.of(2, Dimension.MASS_FLOW), ProgramRun.read(plant, BOX, sensors, readings, FLOW.instance(), Dimension.MASS_FLOW));
        assertEquals(Signal.of(.002, Dimension.VOLUME_FLOW), ProgramRun.read(plant, BOX, sensors, readings, FLOW.instance(), Dimension.VOLUME_FLOW));
        assertEquals(Signal.state(true), ProgramRun.read(plant, BOX, sensors, readings, alarm.instance(), Dimension.STATE));
        assertFalse(ProgramRun.read(plant, BOX, sensors, readings, FLOW.instance(), Dimension.PRESSURE).good(), "no such unit");
        assertFalse(ProgramRun.read(plant, BOX, sensors, readings, new UUID(9, 9), Dimension.MASS_FLOW).good(), "no such input");
        var noFlow = Map.of(FLOW.instance(), new Sensor.Reading(FLOW.instance(), Sensor.Kind.FLOW, FLOW.channel(), 0, 0, 10, 100,
                Instrument.Availability.NO_FLOW));
        assertFalse(ProgramRun.read(plant, BOX, sensors, noFlow, FLOW.instance(), Dimension.MASS_FLOW).good(), "no available reading");
        plant.unwired.add(FLOW.host());
        assertFalse(ProgramRun.read(plant, BOX, sensors, readings, FLOW.instance(), Dimension.MASS_FLOW).good(), "no cable");
    }

    // ---- (b) the filter changeover -----------------------------------------------------------------------------------------

    /** Two pressure tags, their difference, a compare ABOVE 50 kPa with a 5 kPa band, a latch reset by a push, valve B, not, A. */
    static List<Block> changeover() {
        return List.of(
                new Block.Tag("p1", INLET.instance(), Dimension.PRESSURE),
                new Block.Tag("p2", OUTLET.instance(), Dimension.PRESSURE),
                new Block.Subtract("dp"),
                new Block.Constant("lim", Dimension.PRESSURE, 50_000),
                new Block.Compare("cmp", Block.Compare.Mode.ABOVE, 5_000, false),
                new Block.Push("rst"),
                new Block.Latch("lat"),
                new Block.Handle("vb", SWITCH_B.id(), Block.Handle.Fail.HOLD, 0),
                new Block.Not("inv"),
                new Block.Handle("va", SWITCH_A.id(), Block.Handle.Fail.HOLD, 0));
    }

    static List<Wire> changeoverWires(String set) {
        return List.of(new Wire("p1", 0, "dp", 0), new Wire("p2", 0, "dp", 1), new Wire("dp", 0, "cmp", 0), new Wire("lim", 0, "cmp", 1),
                new Wire(set, 0, "lat", 0), new Wire("rst", 0, "lat", 1), new Wire("lat", 0, "vb", 0), new Wire("lat", 0, "inv", 0),
                new Wire("inv", 0, "va", 0));
    }

    private static void drop(Box box, double dp) {
        box.read(INLET, 100_000 + dp, 0);
        box.read(OUTLET, 100_000, 0);
    }

    @Test
    void theFilterChangeoverSwapsAboveFiftyFiveKilopascalsAndStaysSwapped() {
        var box = new Box(facts(changeover(), changeoverWires("cmp"), Map.of("va", SWITCH_A, "vb", SWITCH_B)), INLET, OUTLET);
        drop(box, 40_000);
        var result = box.scan();
        assertEquals(Map.of(SWITCH_A, OPEN, SWITCH_B, CLOSED), result.writes(), "below 45 kPa: A open, B closed");
        assertEquals(ProgramRun.CONTROLLING, result.status());
        drop(box, 52_000);
        assertEquals(Map.of(SWITCH_A, OPEN, SWITCH_B, CLOSED), box.scan().writes(), "inside the band: as it was");
        drop(box, 60_000);
        assertEquals(Map.of(SWITCH_A, CLOSED, SWITCH_B, OPEN), box.scan().writes(), "above 55 kPa: swapped");
        drop(box, 10_000);
        assertEquals(Map.of(SWITCH_A, CLOSED, SWITCH_B, OPEN), box.scan().writes(), "the drop falls: it stays swapped");
        assertArrayEquals(new double[] {1}, ProgramRun.cells(box.facts, box.memory).get("lat"));
        assertArrayEquals(new double[] {0}, ProgramRun.cells(box.facts, box.memory).get("cmp"));
        assertFalse(ProgramRun.cells(box.facts, box.memory).containsKey("rst"), "a push's pending press is not kept");
    }

    // ---- (c) and (d) the search hold -----------------------------------------------------------------------------------------

    private static Box search(double target, double low, double high) {
        var blocks = List.<Block>of(
                new Block.Tag("t", HEAT.instance(), Dimension.TEMPERATURE),
                new Block.Constant("sp", Dimension.TEMPERATURE, target),
                new Block.Hold("hold", low, high, Block.Hold.Action.AUTO, Dimension.MASS_FLOW),
                new Block.Handle("out", MASS.id(), Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("t", 0, "hold", 0), new Wire("sp", 0, "hold", 1), new Wire("hold", 0, "out", 0));
        return new Box(facts(blocks, wires, Map.of("out", MASS)), HEAT);
    }

    /** Scans the fake plant T = 300 + 20 m (K, kg/s) from m = 0: the mass flows written, and the last status. */
    private static List<Object> searchRun(Box box, int scans) {
        var out = new ArrayList<Object>();
        double m = 0;
        String status = null;
        for (int i = 0; i < scans; i++) {
            box.read(HEAT, 300 + 20 * m, 0);
            var result = box.scan();
            var law = ((HandleWrite.Valve) result.writes().get(MASS)).law();
            assertEquals(FlowControl.ValveSource.MASS_FLOW, law.source());
            assertEquals(MASS.id(), law.sensor(), "a write by anything but a native pair names its handle");
            assertEquals(LAW.targetPressure(), law.targetPressure());
            m = law.massTarget();
            out.add(m);
            status = result.status();
        }
        out.add(status);
        return out;
    }

    @Test
    void aSearchHoldFindsTheValveFlowThatHoldsTheTemperature() {
        var box = search(330, 0, 2);
        var at330 = searchRun(box, 4);
        double[] expected = {1, 1.1, 1.1 + 8 * .1 / 2, 1.5};
        for (int i = 0; i < 4; i++) assertEquals(expected[i], (double) at330.get(i), 1e-9, "scan " + (i + 1));
        assertEquals(ProgramRun.CONTROLLING, at330.get(4));
        assertTrue(box.plant.natives.isEmpty(), "a temperature on a valve's flow is no native pair");
        var at400 = searchRun(search(400, 0, 2), 4);
        expected = new double[] {1, 1.1, 1.6, 2};
        for (int i = 0; i < 4; i++) assertEquals(expected[i], (double) at400.get(i), 1e-9, "scan " + (i + 1));
        assertEquals(SearchLaw.LIMITED_HIGH, at400.get(4));
    }

    /** Switched on, a hold writes what its valve passes, straight, behind a select, or as another hold's target. */
    @Test
    void aSearchHoldTakesOverWhereItsHandleStands() {
        var box = search(330, 0, 2);
        box.plant.standing.put(MASS, 1.7);
        box.read(HEAT, 326, 0);
        var first = box.scan();
        assertEquals(1.7, target(first), "the valve's own flow");
        assertEquals(SearchLaw.SETTLING, first.status(), "it moved nothing yet: it is scanned again on a plant at rest");
        assertEquals(1.8, target(box.scan()), 1e-12, "then a step");
        var select = override(new Block.Max("max"));
        select.plant.density = HOT_WATER;
        select.plant.standing.put(MASS, 1.2);
        assertEquals(1.2, target(select.scan()));
        var blocks = List.<Block>of(
                new Block.Tag("t", HEAT.instance(), Dimension.TEMPERATURE), new Block.Constant("sp", Dimension.TEMPERATURE, 330),
                new Block.Hold("outer", 0, 2, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW),
                new Block.Tag("f", FLOW.instance(), Dimension.MASS_FLOW),
                new Block.Hold("hold", 0, 2, Block.Hold.Action.DIRECT, Dimension.MASS_FLOW),
                new Block.Handle("out", MASS.id(), Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("t", 0, "outer", 0), new Wire("sp", 0, "outer", 1), new Wire("outer", 0, "hold", 1),
                new Wire("f", 0, "hold", 0), new Wire("hold", 0, "out", 0));
        var cascade = new Box(facts(blocks, wires, Map.of("out", MASS)), HEAT, FLOW);
        cascade.read(HEAT, 326, 0);
        cascade.read(FLOW, 1.4, .0014);
        assertEquals(1.4, target(cascade.scan()), "the flow the inner hold reads");
        assertEquals(1, cascade.plant.natives.size(), "the inner hold is the engine's");
        // Its valve is another's for a while: it takes over anew after it.
        box.plant.reserved.add(VALVE);
        assertEquals(ProgramRun.OUTPUT_RESERVED, box.scan().status());
        box.plant.reserved.clear();
        box.plant.standing.put(MASS, .4);
        assertEquals(.4, target(box.scan()));
    }

    private static double target(ProgramRun.Result result) {
        return ((HandleWrite.Valve) result.writes().get(MASS)).law().massTarget();
    }

    @Test
    void aSearchHoldWithoutFiniteLimitsWritesNothing() {
        var box = search(330, 0, Double.POSITIVE_INFINITY);
        box.read(HEAT, 310, 0);
        var result = box.scan();
        assertEquals(SearchLaw.SET_LIMITS, result.status());
        assertTrue(result.writes().isEmpty());
    }

    // ---- (e) a tag with no cable, the fail actions ---------------------------------------------------------------------------

    private static Box direct(Block.Handle.Fail fail, double value) {
        var blocks = List.<Block>of(new Block.Tag("f", FLOW.instance(), Dimension.MASS_FLOW), new Block.Handle("out", MASS.id(), fail, value));
        var box = new Box(facts(blocks, List.of(new Wire("f", 0, "out", 0)), Map.of("out", MASS)), FLOW);
        box.read(FLOW, 1, .001);
        box.plant.inForce.put(MASS, new ProgramRun.Put(MASS, valve(LAW.withMassTarget(.7))));
        return box;
    }

    @Test
    void aTagWithNoCableIsBadAndItsHandleTakesItsFailAction() {
        var hold = direct(Block.Handle.Fail.HOLD, 0);
        assertEquals(Map.of(MASS, valve(new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, LAW.targetPressure(), 1,
                LAW.volumeTarget(), MASS.id(), 7))), hold.scan().writes(), "wired: the reading is written");
        hold.plant.unwired.add(FLOW.host());
        var result = hold.scan();
        assertEquals(Map.of(MASS, valve(LAW.withMassTarget(.7))), result.writes(), "HOLD: the plan in force");
        // Brief 4: a bad signal reads NO SIGNAL, as a simple loop's dead sensor does (brief 3 read CONTROLLING here).
        assertEquals("NO SIGNAL · LAST SETPOINT", result.status());
        var value = direct(Block.Handle.Fail.VALUE, .25);
        value.plant.unwired.add(FLOW.host());
        assertEquals(.25, ((HandleWrite.Valve) value.scan().writes().get(MASS)).law().massTarget(), "VALUE: its value");
        var release = direct(Block.Handle.Fail.RELEASE, 0);
        release.plant.unwired.add(FLOW.host());
        result = release.scan();
        assertTrue(result.writes().isEmpty(), "RELEASE: nothing");
        assertEquals(ProgramRun.NO_SIGNAL, result.status());
        // A bad signal whose fail value is refused: NO SIGNAL ranks before INVALID SETTINGS.
        var negative = direct(Block.Handle.Fail.VALUE, -1);
        negative.plant.unwired.add(FLOW.host());
        result = negative.scan();
        assertTrue(result.writes().isEmpty());
        assertEquals(ProgramRun.NO_SIGNAL, result.status());
        // A good signal whose target is refused (a negative reading), and its fail value too: INVALID SETTINGS.
        var refused = direct(Block.Handle.Fail.VALUE, -1);
        refused.read(FLOW, -1, -.001);
        result = refused.scan();
        assertTrue(result.writes().isEmpty());
        assertEquals(ProgramRun.INVALID_SETTINGS, result.status());
    }

    // ---- (f) a closed handle -------------------------------------------------------------------------------------------------

    @Test
    void aReservedHandleIsClosedAndNothingIsPutAgain() {
        var box = direct(Block.Handle.Fail.HOLD, 0);
        box.plant.reserved.add(VALVE);
        var result = box.scan();
        assertEquals(ProgramRun.OUTPUT_RESERVED, result.status());
        assertTrue(result.writes().isEmpty());
    }

    @Test
    void aHandleTheHostNoLongerOffersOrReachesIsClosedAndHoldsItsPlan() {
        var held = Map.<ControlOutput, HandleWrite>of(MASS, valve(LAW.withMassTarget(.7)));
        var unwired = direct(Block.Handle.Fail.RELEASE, 0);
        unwired.plant.unwired.add(VALVE);
        assertEquals("NO DATA LINK · LAST SETPOINT", unwired.scan().status());
        var replaced = direct(Block.Handle.Fail.RELEASE, 0);
        replaced.plant.devices.put(VALVE, pipe(VALVE, FlowControl.ControlValve.onOff()));
        var result = replaced.scan();
        assertEquals("NO SUCH HANDLE · LAST SETPOINT", result.status());
        assertEquals(held, result.writes());
        var gone = direct(Block.Handle.Fail.HOLD, 0);
        gone.plant.devices.remove(VALVE);
        assertEquals("MISSING DEVICE · LAST SETPOINT", gone.scan().status());
    }

    // ---- (g) an output conflict ----------------------------------------------------------------------------------------------

    @Test
    void aProgramAndASimpleLoopOnOneValveBothConflict() {
        var program = direct(Block.Handle.Fail.RELEASE, 0).facts;
        var settings = new ControlSettings("FIC-2", true, FLOW.instance(), VALVE, Sensor.Unit.KILOGRAM_PER_SECOND, 1, ControlSettings.Action.OUTLET);
        var withProgram = new ControlFacts.Panel(BOX, DIM, BlockPos.ZERO, false, 3, ControlSettings.EMPTY, program);
        var simple = new ControlFacts.Panel(new UUID(0, 9), DIM, new BlockPos(1, 0, 0), false, 0, settings);
        var counts = ControlService.claimCounts(List.of(withProgram, simple), Set.of(), host -> false);
        assertEquals(Map.of(new ControlService.Claim(VALVE, null), 2), counts);
        for (var panel : List.of(withProgram, simple))
            for (var claim : ControlService.claims(panel, host -> false)) assertTrue(counts.get(claim) > 1);
        // The program answers OUTPUT CONFLICT whole and puts its handle's plan in force again, whatever its fail action.
        var fake = new Fake();
        fake.inForce.put(MASS, new ProgramRun.Put(MASS, valve(LAW.withMassTarget(.7))));
        var held = ProgramRun.hold(fake, program, ProgramRun.OUTPUT_CONFLICT, Scan.Memory.EMPTY);
        assertEquals("OUTPUT CONFLICT · LAST SETPOINT", held.status());
        assertEquals(Map.of(MASS, valve(LAW.withMassTarget(.7))), held.writes());
        // A program that is off, a held box, claim nothing; on a still's pot, firing and reflux are two claims.
        assertTrue(ControlService.claims(new ControlFacts.Panel(BOX, DIM, BlockPos.ZERO, false, 3, ControlSettings.EMPTY, program.enabled(false)),
                host -> false).isEmpty());
        assertEquals(Map.of(new ControlService.Claim(VALVE, null), 1),
                ControlService.claimCounts(List.of(withProgram, simple), Set.of(simple.id()), host -> false));
        var firing = ControlOutput.of(POT, ControlOutput.Kind.STILL_FIRING);
        var still = facts(List.of(new Block.Constant("c", Dimension.FRACTION, 1), new Block.Handle("h", firing.id(), Block.Handle.Fail.HOLD, 0)),
                List.of(new Wire("c", 0, "h", 0)), Map.of("h", firing));
        var stillBox = new ControlFacts.Panel(BOX, DIM, BlockPos.ZERO, false, 3, ControlSettings.EMPTY, still);
        for (var action : ControlSettings.Action.values()) {
            var loop = new ControlFacts.Panel(new UUID(0, 9), DIM, new BlockPos(1, 0, 0), false, 0,
                    new ControlSettings("FC-3", true, FLOW.instance(), POT, Sensor.Unit.KILOGRAM_PER_SECOND, 1, action));
            var claims = ControlService.claimCounts(List.of(stillBox, loop), Set.of(), host -> host == POT);
            assertEquals(action == ControlSettings.Action.INLET ? 1 : 2, claims.size(), action.name());
        }
    }

    // ---- (h) cells over a save and a load -------------------------------------------------------------------------------------

    @Test
    void theLatchIsOnAfterASaveAndALoadAndItsDelayedReaderReadsOn() throws Exception {
        // The changeover with a seal-in: the latch is set by the compare or by itself, through a delayed wire.
        var blocks = new ArrayList<>(changeover());
        blocks.add(6, new Block.Or("seal"));
        var wires = new ArrayList<>(changeoverWires("seal"));
        wires.add(new Wire("cmp", 0, "seal", 0));
        wires.add(new Wire("lat", 0, "seal", 1));
        var program = facts(blocks, wires, Map.of("va", SWITCH_A, "vb", SWITCH_B));
        assertEquals(List.of(new Wire("lat", 0, "seal", 1)), program.compile().delayed());
        var box = new Box(program, INLET, OUTLET);
        drop(box, 60_000);
        assertEquals(Map.of(SWITCH_A, CLOSED, SWITCH_B, OPEN), box.scan().writes());
        // Save the box with its program and cells, and load it.
        var facts = ControlFacts.load(TagParser.parseTag(Files.readString(Path.of("src/test/resources/compat/control/control-7-program.snbt"))));
        var panel = facts.panel(BOX);
        facts.panel(panel.edit(panel.settings(), program));
        facts.cells(BOX, ProgramRun.cells(program, box.memory));
        var loaded = ControlFacts.load(facts.save(new CompoundTag(), null));
        var cells = loaded.cells(BOX);
        assertArrayEquals(new double[] {1}, cells.get("lat"));
        assertEquals(program, loaded.panel(BOX).program());
        // The first scan after the load: no outputs, the cells only; the drop has fallen to 10 kPa.
        var after = new Box(loaded.panel(BOX).program(), INLET, OUTLET);
        after.memory = ProgramRun.memory(cells, Scan.Memory.EMPTY);
        drop(after, 10_000);
        assertEquals(Map.of(SWITCH_A, CLOSED, SWITCH_B, OPEN), after.scan().writes(), "the seal reads the latch on: still swapped");
        // Without the cells the latch starts off.
        var fresh = new Box(program, INLET, OUTLET);
        drop(fresh, 10_000);
        assertEquals(Map.of(SWITCH_A, OPEN, SWITCH_B, CLOSED), fresh.scan().writes());
    }

    @Test
    void aSearchHoldKeepsItsSamplesInItsCells() {
        var box = search(330, 0, 2);
        box.read(HEAT, 300, 0);
        box.scan();
        var cells = ProgramRun.cells(box.facts, box.memory).get("hold");
        assertEquals(1, cells[0], "its output");
        assertEquals(300, cells[2], "the reading it stood on");
    }

    /** A hold saved with the three cells it kept before 2026-12-24 loads, and its output stands. */
    @Test
    void aHoldSavedWithThreeCellsKeepsItsOutput() {
        var box = search(330, 0, 2);
        var saved = box.facts.saveCells(Map.of("hold", new double[] {1.3, 1.2, 326}));
        var cells = ProgramFacts.loadCells(box.facts, saved);
        assertEquals(new Block.Hold("h", 0, 1, Block.Hold.Action.AUTO, Dimension.NUMBER).initialCells().length, cells.get("hold").length);
        box.memory = ProgramRun.memory(cells, Scan.Memory.EMPTY);
        box.read(HEAT, 330, 0);
        box.scan();
        assertEquals(1.3, ProgramRun.cells(box.facts, box.memory).get("hold")[0], "on its target it stays");
        box.read(HEAT, 326, 0);
        box.scan();
        assertEquals(1.4, ProgramRun.cells(box.facts, box.memory).get("hold")[0], 1e-12, "off it, a step from where it stood");
        assertThrows(IllegalArgumentException.class, () -> ProgramFacts.loadCells(box.facts, box.facts.saveCells(Map.of("hold", new double[] {1, 2}))));
    }

    // ---- (i) a tag the simple form does not regulate is held by the search law (brief 6) --------------------------------------

    private static final ControlInput TOLUENE = ControlInput.channel(
            new Sensor.Installed(new Instrument.Key(80, Sensor.SAMPLE_TAP), new UUID(0x5e, 8), 1, Sensor.Kind.COMPOSITION,
                    List.of(new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.MOLE, "Toluene"))),
            new Sensor.Channel(Sensor.Subject.COMPOUND, Sensor.Phase.OIL, Sensor.Basis.MOLE, "Toluene"));
    private static final ControlOutput REFLUX = ControlOutput.of(POT, ControlOutput.Kind.STILL_REFLUX);

    /** A tag held at {@code sp} through a hold limited to [low, high] in {@code out}'s dimension on handle {@code output}. */
    private static Box held(ControlInput input, Dimension dimension, double sp, ControlOutput output, double low, double high) {
        var blocks = List.<Block>of(
                new Block.Tag("t", input.instance(), dimension),
                new Block.Constant("sp", dimension, sp),
                new Block.Hold("hold", low, high, Block.Hold.Action.AUTO, output.dimension()),
                new Block.Handle("out", output.id(), Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("t", 0, "hold", 0), new Wire("sp", 0, "hold", 1), new Wire("hold", 0, "out", 0));
        return new Box(facts(blocks, wires, Map.of("out", output)), input);
    }

    @Test
    void aCompositionHoldsAStillsRefluxThroughTheSearchLaw() {
        // The still's reflux resolves for any sensor on its pot, but the simple form regulates on no composition: no native pair.
        var box = held(TOLUENE, Dimension.FRACTION, .9, REFLUX, 0, 10);
        box.read(TOLUENE, .8, 0);
        var result = box.scan();
        assertEquals(SearchLaw.SETTLING, result.status(), "no refusal");
        assertTrue(box.plant.natives.isEmpty(), "the search law, not the engine's");
        var write = (HandleWrite.Value) result.writes().get(REFLUX);
        assertEquals(5, write.value(), 1e-12, "the search's first step: the middle of its limits");
        assertEquals(ControlLaw.write(REFLUX, 5, Dimension.NUMBER, box.plant.device(POT), REFLUX.id(), 7, 0).write(), write);
        // The same pair on a flowmeter stays native: the engine's law runs on the settings it stands for.
        var flow = held(FLOW, Dimension.MASS_FLOW, 1.5, REFLUX, 0, 10);
        flow.read(FLOW, 1.2, .0012);
        assertEquals(ProgramRun.CONTROLLING, flow.scan().status());
        assertEquals(1, flow.plant.natives.size());
        assertEquals(POT, flow.plant.natives.getFirst().output());
        assertEquals(ControlSettings.Action.OUTLET, flow.plant.natives.getFirst().action(), "action OUTLET: the reflux");
    }

    @Test
    void aCompositionHoldsAValvesMassFlowThroughTheSearchLaw() {
        var box = held(TOLUENE, Dimension.FRACTION, .9, MASS, 0, 2);
        box.read(TOLUENE, .8, 0);
        var result = box.scan();
        assertEquals(SearchLaw.SETTLING, result.status());
        assertTrue(box.plant.natives.isEmpty());
        var law = ((HandleWrite.Valve) result.writes().get(MASS)).law();
        assertEquals(1, law.massTarget(), 1e-12);
        assertEquals(MASS.id(), law.sensor(), "a write by anything but a native pair names its handle");
    }

    // ---- (j) a level hold behind a select: the override (test-world control example 6) --------------------------------------

    private static final ControlInput LEVEL = ControlInput.builtIn(80, 80, "level", Sensor.Kind.LEVEL, "LEVEL");
    /** The level law's answer: a volume flow, m³/s. */
    private static final double DRAIN = 6e-4;
    /** Hot water's density at 80 °C, kg/m³. */
    private static final double HOT_WATER = 972;

    /**
     * The Override template's shape: hold "hold" keeps a level at 20 % (REVERSE), hold "main" a temperature at 52.5 °C
     * (DIRECT), each 0 to 1.5 kg/s, and {@code select} takes the two to the valve's mass flow.
     */
    private static Box override(Block select) {
        var blocks = List.<Block>of(
                new Block.Tag("level", LEVEL.instance(), Dimension.LEVEL_SHARE),
                new Block.Constant("low", Dimension.LEVEL_SHARE, 20),
                new Block.Hold("hold", 0, 1.5, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW),
                new Block.Tag("temp", HEAT.instance(), Dimension.TEMPERATURE),
                new Block.Constant("set", Dimension.TEMPERATURE, 325.65),
                new Block.Hold("main", 0, 1.5, Block.Hold.Action.DIRECT, Dimension.MASS_FLOW),
                select,
                new Block.Handle("out", MASS.id(), Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("level", 0, "hold", 0), new Wire("low", 0, "hold", 1), new Wire("temp", 0, "main", 0),
                new Wire("set", 0, "main", 1), new Wire("hold", 0, select.id(), 0), new Wire("main", 0, select.id(), 1),
                new Wire(select.id(), 0, "out", 0));
        var box = new Box(facts(blocks, wires, Map.of("out", MASS)), LEVEL, HEAT);
        box.plant.law = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(DRAIN, Dimension.VOLUME_FLOW));
        box.read(LEVEL, .5, 21);
        box.read(HEAT, 320, 0);
        return box;
    }

    @Test
    void aLevelHoldBehindAMinRunsTheEnginesLevelLawInTheHoldsUnit() {
        var box = override(new Block.Min("min"));
        box.plant.density = HOT_WATER;
        var result = box.scan();
        assertEquals(SearchLaw.SETTLING, result.status());
        // The level hold is the native pair (on the settings the simple form's level loop would hold); the temperature is not.
        assertEquals(1, box.plant.natives.size());
        var stands = box.plant.natives.getFirst();
        assertEquals(List.of(LEVEL.instance(), VALVE, Sensor.Unit.HEIGHT_PERCENT, 20.0, ControlSettings.Action.OUTLET),
                List.of(stands.sensor(), stands.output(), stands.unit(), stands.target(), stands.action()));
        // The law's volume flow in the hold's kg/s, 6e-4 m³/s x 972 kg/m³ = 0.583 kg/s, under the main hold's first 0.75 kg/s
        // (the middle of its limits): the Min writes it as a mass flow, naming its handle.
        var law = ((HandleWrite.Valve) result.writes().get(MASS)).law();
        assertEquals(FlowControl.ValveSource.MASS_FLOW, law.source());
        assertEquals(DRAIN * HOT_WATER, law.massTarget(), 1e-12);
        assertEquals(MASS.id(), law.sensor());
        // With no density in the valve's pipe the hold is refused, and the handle holds its plan in force.
        box.plant.density = Double.NaN;
        var held = valve(LAW.withMassTarget(.7));
        box.plant.inForce.put(MASS, new ProgramRun.Put(MASS, held));
        result = box.scan();
        assertEquals(ProgramRun.NO_DENSITY + ProgramRun.LAST_SETPOINT, result.status());
        assertEquals(Map.of(MASS, held), result.writes());
    }

    /**
     * An empty tank's level holds the valve shut behind the Min; the temperature's hold asks for a first step at every scan and waits
     * for no answer, since none reaches the valve. Once the level lets go, the step passes, and a quick mix is on its target at the third scan.
     */
    @Test
    void aHoldThatASelectPassesOverWaitsForNoAnswer() {
        var box = override(new Block.Min("min"));
        box.plant.density = HOT_WATER;
        box.plant.standing.put(MASS, 0.0);
        double[] level = {0};
        box.plant.law = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(level[0], Dimension.VOLUME_FLOW));
        box.read(HEAT, 298.15, 0);
        for (int scan = 0; scan < 40; scan++) assertEquals(0, target(box.scan()), "the tank is empty");
        level[0] = 1.4 / HOT_WATER;
        java.util.function.DoubleUnaryOperator mix = hot -> 298.15 + 55 * hot / (1 + hot);
        double hot = target(box.scan());
        assertEquals(.075, hot, 1e-12, "the first step passes");
        for (int scan = 0; scan < 12; scan++) {
            box.read(HEAT, mix.applyAsDouble(hot), 0);
            hot = target(box.scan());
        }
        assertEquals(1, hot, .02, "the hot flow that makes the mix");
        // The level needs less than the mix: it holds the valve, and gives it back as soon as the mix asks for less.
        level[0] = .6 / HOT_WATER;
        for (int scan = 0; scan < 5; scan++) {
            box.read(HEAT, mix.applyAsDouble(hot), 0);
            hot = target(box.scan());
            assertEquals(.6, hot, 1e-9);
        }
        box.read(HEAT, 330, 0);
        assertTrue(target(box.scan()) < .6, "too warm: the temperature takes the valve at once");
    }

    @Test
    void aLevelHoldStraightOnItsValvesMassFlowIsANativePair() {
        var blocks = List.<Block>of(
                new Block.Tag("level", LEVEL.instance(), Dimension.LEVEL_SHARE),
                new Block.Constant("low", Dimension.LEVEL_SHARE, 20),
                new Block.Hold("hold", 0, 1.5, Block.Hold.Action.REVERSE, Dimension.MASS_FLOW),
                new Block.Handle("out", MASS.id(), Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("level", 0, "hold", 0), new Wire("low", 0, "hold", 1), new Wire("hold", 0, "out", 0));
        var box = new Box(facts(blocks, wires, Map.of("out", MASS)), LEVEL);
        box.plant.law = (block, pv, sp, cells, seconds) -> Scan.Regulated.of(Signal.of(DRAIN, Dimension.VOLUME_FLOW));
        box.plant.density = HOT_WATER;
        box.read(LEVEL, .5, 21);
        var result = box.scan();
        assertEquals(ProgramRun.CONTROLLING, result.status());
        assertEquals(1, box.plant.natives.size());
        // Straight, the law's volume flow in kg/s is the valve's mass target, written as a native pair's: its sensor's identity.
        assertEquals(ControlLaw.write(MASS, DRAIN * HOT_WATER, Dimension.MASS_FLOW, box.plant.device(VALVE), LEVEL.instance(), 7, 0).write(),
                result.writes().get(MASS));
    }

    @Test
    void aHoldBehindAnyOtherBlockOrOnAnotherHandleKeepsTheSearchLaw() {
        // Through a sum, not a select: the search law.
        var box = override(new Block.Add("min"));
        assertEquals(SearchLaw.SETTLING, box.scan().status());
        assertTrue(box.plant.natives.isEmpty());
        // A flow held on a still's reflux behind a Max: native straight (aCompositionHoldsAStillsRefluxThroughTheSearchLaw), but
        // a select compares only a control valve's set points.
        var blocks = List.<Block>of(
                new Block.Tag("t", FLOW.instance(), Dimension.MASS_FLOW),
                new Block.Constant("sp", Dimension.MASS_FLOW, 1.5),
                new Block.Hold("hold", 0, 10, Block.Hold.Action.AUTO, Dimension.NUMBER),
                new Block.Constant("floor", Dimension.NUMBER, 0),
                new Block.Max("max"),
                new Block.Handle("out", REFLUX.id(), Block.Handle.Fail.HOLD, 0));
        var wires = List.of(new Wire("t", 0, "hold", 0), new Wire("sp", 0, "hold", 1), new Wire("hold", 0, "max", 0),
                new Wire("floor", 0, "max", 1), new Wire("max", 0, "out", 0));
        var reflux = new Box(facts(blocks, wires, Map.of("out", REFLUX)), FLOW);
        reflux.read(FLOW, 1.2, .0012);
        assertEquals(SearchLaw.SETTLING, reflux.scan().status());
        assertTrue(reflux.plant.natives.isEmpty());
    }

    // ---- a control acts once on a reading ----------------------------------------------------------------------------------

    private static Sensor.Reading at(ControlInput input, double value, long tick, Instrument.Availability availability) {
        return new Sensor.Reading(input.instance(), input.kind(), input.channel(), value, 0, 10, tick, availability);
    }

    /** A program of two tags: a flow and a pressure. */
    private static ProgramFacts twoTags() {
        var blocks = List.<Block>of(new Block.Tag("pv", FLOW.instance(), Dimension.MASS_FLOW), new Block.Tag("p", INLET.instance(), Dimension.PRESSURE));
        return facts(blocks, List.of(), Map.of());
    }

    @Test
    void aProgramsClockIsItsOldestGoodReadings() {
        var plant = new Fake();
        var program = twoTags();
        var sensors = Map.of(FLOW.instance(), FLOW, INLET.instance(), INLET);
        var on = Instrument.Availability.AVAILABLE;
        // A held network's meter stands at its committed tick: the clock stands with it, whatever the other reads.
        assertEquals(700, ProgramRun.clock(plant, BOX, program, sensors, Map.of(FLOW.instance(), at(FLOW, 1, 700, on), INLET.instance(), at(INLET, 2e5, 900, on)), 1000));
        assertEquals(700, ProgramRun.clock(plant, BOX, program, sensors, Map.of(FLOW.instance(), at(FLOW, 1, 700, on), INLET.instance(), at(INLET, 2e5, 1900, on)), 2000));
        // A tag without a good reading holds no clock up: one that never read, one in a line that stands still, one with no data link.
        assertEquals(900, ProgramRun.clock(plant, BOX, program, sensors, Map.of(FLOW.instance(), at(FLOW, 0, 0, Instrument.Availability.UNAVAILABLE), INLET.instance(), at(INLET, 2e5, 900, on)), 1000));
        assertEquals(900, ProgramRun.clock(plant, BOX, program, sensors, Map.of(FLOW.instance(), at(FLOW, 1, 10, Instrument.Availability.NO_FLOW), INLET.instance(), at(INLET, 2e5, 900, on)), 1000));
        plant.unwired.add(40L);
        assertEquals(900, ProgramRun.clock(plant, BOX, program, sensors, Map.of(FLOW.instance(), at(FLOW, 1, 700, on), INLET.instance(), at(INLET, 2e5, 900, on)), 1000));
        assertEquals(1000, ProgramRun.clock(plant, BOX, program, sensors, Map.of(), 1000), "a program that reads nothing counts the engine's time");
    }

    /**
     * An interlock stays live: a pressure on a running network trips what the program holds on, though the flow its timer waits for stands on a held one and the
     * program's clock with it.
     */
    @Test
    void aLiveReadingTripsWhileAnotherOfItsProgramStands() {
        // Valve A stands for the pump: on while the flow has run 5 s and the pressure (a drum's level, by its head) is over 1.1 bar.
        var blocks = List.<Block>of(new Block.Tag("pv", FLOW.instance(), Dimension.MASS_FLOW), new Block.Constant("low", Dimension.MASS_FLOW, 1),
                new Block.Compare("runs", Block.Compare.Mode.ABOVE, 0, false), new Block.Timer("t", Block.Timer.Mode.ON_DELAY, 5),
                new Block.Tag("p", INLET.instance(), Dimension.PRESSURE), new Block.Constant("dry", Dimension.PRESSURE, 1.1e5),
                new Block.Compare("holds", Block.Compare.Mode.ABOVE, 0, false), new Block.And("may"), new Block.Handle("a", SWITCH_A.id(), Block.Handle.Fail.VALUE, 0));
        var wires = List.of(new Wire("pv", 0, "runs", 0), new Wire("low", 0, "runs", 1), new Wire("runs", 0, "t", 0), new Wire("p", 0, "holds", 0), new Wire("dry", 0, "holds", 1),
                new Wire("t", 0, "may", 0), new Wire("holds", 0, "may", 1), new Wire("may", 0, "a", 0));
        var program = facts(blocks, wires, Map.of("a", SWITCH_A));
        var box = new Box(program, FLOW, INLET);
        var on = Instrument.Availability.AVAILABLE;
        box.readings.put(FLOW.instance(), at(FLOW, 2, 700, on));
        box.readings.put(INLET.instance(), at(INLET, 1.2e5, 700, on));
        box.scan();
        assertEquals(OPEN, box.scan().writes().get(SWITCH_A), "both good: on");
        // The flow's network is held at 700; the drum's runs on and empties.
        box.readings.put(INLET.instance(), at(INLET, 1.05e5, 900, on));
        assertEquals(700, ProgramRun.clock(box.plant, BOX, program, box.sensors, box.readings, 900), "the program's time stands");
        var result = ProgramRun.run(box.plant, BOX, 7, program, program.compile(), box.sensors, box.readings, box.memory, 0);
        assertEquals(CLOSED, result.writes().get(SWITCH_A), "the empty drum trips at once");
    }

    /**
     * A loop makes up no missed time: its reading stands for five cadences and comes back, and the output moves once, as after one, never by a move for each cadence missed. The
     * programs' own law sums nothing up: the time that passed only ages the wait for its last move's answer.
     */
    @Test
    void aLoopWhoseReadingStoodMovesOnceWhenItComesBack() {
        var stood = search(330, 0, 2);
        var ran = search(330, 0, 2);
        double before = Double.NaN;
        for (var box : List.of(stood, ran)) before = (double) searchRun(box, 2).get(1);
        for (int k = 0; k < 5; k++) assertEquals(before, flow(scan(stood, 0)), 1e-12, "cadence " + k + " on the standing reading");
        for (var box : List.of(stood, ran)) box.read(HEAT, 300 + 20 * before, 0);
        double after = flow(scan(stood, 30)), one = flow(scan(ran, 5));
        assertNotEquals(before, after, "it moves on the new reading");
        assertEquals(one, after, 1e-12, "by one move");
    }

    /** One scan over {@code seconds}. */
    private static ProgramRun.Result scan(Box box, double seconds) {
        var result = ProgramRun.run(box.plant, BOX, 7, box.facts, box.facts.compile(), box.sensors, box.readings, box.memory, seconds);
        box.memory = result.memory();
        return result;
    }

    private static double flow(ProgramRun.Result result) {
        return ((HandleWrite.Valve) result.writes().get(MASS)).law().massTarget();
    }

    @Test
    void whileItsReadingStandsAProgramsTimerAndOutputStand() {
        // The flow's good word runs a 5 s timer on valve A: a scan on a reading that stands covers no time.
        var blocks = List.<Block>of(new Block.Tag("pv", FLOW.instance(), Dimension.MASS_FLOW), new Block.Constant("low", Dimension.MASS_FLOW, 1),
                new Block.Compare("runs", Block.Compare.Mode.ABOVE, 0, false),
                new Block.Timer("t", Block.Timer.Mode.ON_DELAY, 5), new Block.Handle("a", SWITCH_A.id(), Block.Handle.Fail.VALUE, 0));
        var wires = List.of(new Wire("pv", 0, "runs", 0), new Wire("low", 0, "runs", 1), new Wire("runs", 0, "t", 0), new Wire("t", 0, "a", 0));
        var program = facts(blocks, wires, Map.of("a", SWITCH_A));
        var box = new Box(program, FLOW);
        box.read(FLOW, 2, .002);
        assertEquals(CLOSED, box.scan().writes().get(SWITCH_A), "the timer starts");
        for (int k = 0; k < 20; k++) {
            var result = ProgramRun.run(box.plant, BOX, 7, program, program.compile(), box.sensors, box.readings, box.memory, 0);
            box.memory = result.memory();
            assertEquals(CLOSED, result.writes().get(SWITCH_A), "the timer stands while the reading does");
        }
        assertEquals(OPEN, box.scan().writes().get(SWITCH_A), "5 s of the reading's time: on");
        for (int k = 0; k < 20; k++) {
            var result = ProgramRun.run(box.plant, BOX, 7, program, program.compile(), box.sensors, box.readings, box.memory, 0);
            box.memory = result.memory();
            assertEquals(OPEN, result.writes().get(SWITCH_A), "the last reading keeps the permissive");
        }
        box.readings.clear();
        assertNotEquals(OPEN, box.scan().writes().get(SWITCH_A), "a meter that reads nothing does not");
    }
}
