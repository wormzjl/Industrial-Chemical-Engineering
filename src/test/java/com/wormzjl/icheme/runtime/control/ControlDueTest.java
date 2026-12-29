package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Block;
import com.wormzjl.icheme.science.control.Dimension;
import com.wormzjl.icheme.science.control.Program;
import com.wormzjl.icheme.science.control.Wire;
import net.minecraft.core.BlockPos;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * When a control box scans (batch 2026-12-01-control-system, brief 4 step 2): each rule alone, on a plant of three islands.
 * The flowmeter's pipe 20 and the controlled valve 30 stand on islands 1 and 2, the diverter 40 on island 3; the pump 50,
 * whose outlet flow is an equipment channel, on island 1.
 */
class ControlDueTest {
    private static final String DIM = "minecraft:overworld";
    private static final long METER = 20, VALVE = 30, DIVERTER = 40, PUMP = 50;
    private static final ControlInput FLOW = ControlInput.installed(new Sensor.Installed(new Instrument.Key(METER, "pipe_north"), new UUID(7, 1), 1,
            Sensor.Kind.FLOW));
    private static final ControlInput PUMP_FLOW = ControlInput.builtIn(PUMP, PUMP, "outlet_flow", Sensor.Kind.FLOW, "MOVER:OUTLET");
    private static final Map<UUID, ControlInput> INPUTS = Map.of(FLOW.instance(), FLOW, PUMP_FLOW.instance(), PUMP_FLOW);
    private static final Map<Long, Long> OWNERS = Map.of(METER, 1L, VALVE, 2L, DIVERTER, 3L, PUMP, 1L);

    private static final ControlDue.Plant PLANT = new ControlDue.Plant() {
        public Long owner(long device) { return OWNERS.get(device); }
        public boolean diverter(long host) { return host == DIVERTER; }
    };

    private static ControlFacts.Panel loop(long id, ControlInput sensor, long output, boolean enabled) {
        var settings = new ControlSettings("FIC-" + id, enabled, sensor.instance(), output, Sensor.Unit.KILOGRAM_PER_SECOND, 1,
                ControlSettings.Action.OUTLET);
        return new ControlFacts.Panel(new UUID(0, id), DIM, new BlockPos((int) id, 64, 0), false, 1, settings);
    }

    private static ControlFacts.Panel program(long id, List<Block> extra, ControlInput sensor, ControlOutput output) {
        return program(id, extra, List.of(), sensor, output);
    }

    /** A program reading {@code sensor} into {@code output}, with {@code extra} blocks on {@code extraWires} beside. */
    private static ControlFacts.Panel program(long id, List<Block> extra, List<Wire> extraWires, ControlInput sensor, ControlOutput output) {
        var blocks = new java.util.ArrayList<Block>(List.of(new Block.Tag("pv", sensor.instance(), output.dimension()),
                new Block.Handle("out", output.id(), Block.Handle.Fail.HOLD, 0)));
        blocks.addAll(extra);
        var wires = new java.util.ArrayList<Wire>(List.of(new Wire("pv", 0, "out", 0)));
        wires.addAll(extraWires);
        var places = new HashMap<String, ProgramFacts.Place>();
        for (int i = 0; i < blocks.size(); i++) places.put(blocks.get(i).id(), new ProgramFacts.Place(60 * i, 0));
        var facts = new ProgramFacts(true, new Program(blocks, wires), places, Map.of("out", output));
        return new ControlFacts.Panel(new UUID(0, id), DIM, new BlockPos((int) id, 64, 0), false, 1, ControlSettings.EMPTY, facts);
    }

    private static List<UUID> ids(List<ControlFacts.Panel> panels) {
        return panels.stream().map(ControlFacts.Panel::id).toList();
    }

    @Test
    void aBoxsDevicesAreItsSensorsHostAndSourceAndItsOutputsHost() {
        assertEquals(Set.of(METER, VALVE), ControlDue.devices(loop(1, FLOW, VALVE, true), INPUTS));
        var mass = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
        assertEquals(Set.of(PUMP, VALVE), ControlDue.devices(program(2, List.of(), PUMP_FLOW, mass), INPUTS));
        // An input the cadence's inputs do not hold adds nothing; the output still counts.
        assertEquals(Set.of(VALVE), ControlDue.devices(loop(3, FLOW, VALVE, true), Map.of()));
    }

    // ---- rule 1: commit -----------------------------------------------------------------------------------------------------

    @Test
    void anIslandThatOwnsOnlyTheHandlesHostMakesItsBoxDue() {
        var box = loop(1, FLOW, VALVE, true);
        assertTrue(ControlDue.committed(box, INPUTS, Set.of(2L), PLANT), "the valve's island");
        assertTrue(ControlDue.committed(box, INPUTS, Set.of(1L), PLANT), "the flowmeter's island");
        assertFalse(ControlDue.committed(box, INPUTS, Set.of(3L), PLANT), "an island it neither reads nor acts on");
        assertFalse(ControlDue.committed(box, INPUTS, Set.of(), PLANT));
        var mass = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
        assertTrue(ControlDue.committed(program(2, List.of(), FLOW, mass), INPUTS, Set.of(2L), PLANT), "a program's handle host");
    }

    @Test
    void aBoxThatWritesADiverterIsNeverDueAtACommitButIsOnTheHeartbeat() {
        var simple = loop(1, FLOW, DIVERTER, true);
        var program = program(2, List.of(), FLOW, ControlOutput.of(DIVERTER, ControlOutput.Kind.DIVERTER_OUTLET));
        for (var box : List.of(simple, program)) {
            assertFalse(ControlDue.committed(box, INPUTS, Set.of(1L, 3L), PLANT));
            assertTrue(ControlDue.heartbeat(box, INPUTS, "CONTROLLING", PLANT));
        }
    }

    @Test
    void aBoxThatDoesNotRunIsNeverDue() {
        var off = loop(1, FLOW, VALVE, false);
        var held = loop(2, FLOW, VALVE, true);
        var dcs = new ControlFacts.Panel(new UUID(0, 3), DIM, BlockPos.ZERO, true, 0, ControlSettings.EMPTY);
        var all = List.of(off, held, dcs);
        assertEquals(List.of(), ControlDue.atCommit(all, Set.of(held.id()), INPUTS, Set.of(1L, 2L), PLANT));
        assertEquals(List.of(), ControlDue.atCadence(all, Set.of(held.id()), INPUTS, Map.of(), true, PLANT));
    }

    // ---- rules 2 and 4: facts, start ----------------------------------------------------------------------------------------

    @Test
    void aCadenceWhereTheFactsChangedOrTheFirstMakesEveryRunningBoxDue() {
        var settled = loop(1, FLOW, VALVE, true);
        var last = Map.of(settled.id(), "CONTROLLING");
        assertEquals(List.of(), ControlDue.atCadence(List.of(settled), Set.of(), INPUTS, last, false, PLANT));
        assertEquals(List.of(settled.id()), ids(ControlDue.atCadence(List.of(settled), Set.of(), INPUTS, last, true, PLANT)));
    }

    // ---- rule 3: heartbeat --------------------------------------------------------------------------------------------------

    @Test
    void aBoxOnInstalledSensorsIsNotDueAtACadenceWithNoCommitAndNoChange() {
        var box = loop(1, FLOW, VALVE, true);
        assertFalse(ControlDue.heartbeat(box, INPUTS, "CONTROLLING", PLANT));
        assertFalse(ControlDue.heartbeat(box, INPUTS, "OPEN", PLANT));
        assertFalse(ControlDue.heartbeat(box, INPUTS, "CLOSED", PLANT));
        var mass = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
        assertFalse(ControlDue.heartbeat(program(2, List.of(), FLOW, mass), INPUTS, "CONTROLLING", PLANT));
    }

    /** A meter whose line has fallen out of every network (its supply shut) gives no commit: its box is due all the same, so what it protects goes to its fail action. */
    @Test
    void aBoxWhoseSensorStandsOnNoNetworkIsOnTheHeartbeat() {
        var none = new ControlDue.Plant() {
            public Long owner(long device) { return device == METER ? null : OWNERS.get(device); }
            public boolean diverter(long host) { return false; }
        };
        var mass = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
        assertTrue(ControlDue.heartbeat(program(2, List.of(), FLOW, mass), INPUTS, "CONTROLLING", none));
        assertTrue(ControlDue.heartbeat(loop(1, FLOW, VALVE, true), INPUTS, "CONTROLLING", none));
    }

    @Test
    void aProgramWithATimerARampOrATotalizerIsOnTheHeartbeat() {
        var mass = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
        var push = new Block.Push("p");
        var timer = program(1, List.of(push, new Block.Timer("t", Block.Timer.Mode.ON_DELAY, 5)), List.of(new Wire("p", 0, "t", 0)), FLOW, mass);
        var ramp = program(2, List.of(new Block.Ramp("r", 1)), List.of(new Wire("pv", 0, "r", 0)), FLOW, mass);
        var totalizer = program(3, List.of(push, new Block.Totalizer("q")), List.of(new Wire("pv", 0, "q", 0), new Wire("p", 0, "q", 1)),
                FLOW, mass);
        for (var box : List.of(timer, ramp, totalizer))
            assertTrue(ControlDue.heartbeat(box, INPUTS, "CONTROLLING", PLANT), box.program().program().blocks().toString());
    }

    @Test
    void aBoxWhoseLastStatusWasNotAPlainDecisionIsOnTheHeartbeat() {
        var box = loop(1, FLOW, VALVE, true);
        for (var status : List.of("NO DATA LINK", "NO SIGNAL", "CONTROLLING · LAST SETPOINT", "OUTPUT CONFLICT", com.wormzjl.icheme.science.control.SearchLaw.SETTLING))
            assertTrue(ControlDue.heartbeat(box, INPUTS, status, PLANT), status);
        assertTrue(ControlDue.heartbeat(box, INPUTS, null, PLANT), "no status yet");
    }

    @Test
    void aBoxThatReadsAnEquipmentChannelIsOnTheHeartbeat() {
        assertTrue(ControlDue.heartbeat(loop(1, PUMP_FLOW, VALVE, true), INPUTS, "CONTROLLING", PLANT));
        var mass = ControlOutput.of(VALVE, ControlOutput.Kind.VALVE_MASS_FLOW);
        assertTrue(ControlDue.heartbeat(program(2, List.of(), PUMP_FLOW, mass), INPUTS, "CONTROLLING", PLANT));
    }

    // ---- order --------------------------------------------------------------------------------------------------------------

    /**
     * The lists come in id order. A box due at a decision point and again at the cadence of the same tick is listed by both
     * (it scans twice: the coordinator's decision points run before the cadence); its second scan reads a reading that has not
     * advanced, on which a level law holds the decision in force.
     */
    @Test
    void theDueBoxesComeInIdOrderAndABoxMayBeDueAtACommitAndAtTheCadence() {
        var b = loop(11, FLOW, VALVE, true);
        var a = loop(10, FLOW, VALVE, true);
        var c = loop(12, PUMP_FLOW, VALVE, true);
        var boxes = List.of(c, b, a);
        assertEquals(List.of(a.id(), b.id(), c.id()), ids(ControlDue.atCommit(boxes, Set.of(), INPUTS, Set.of(2L), PLANT)));
        var last = Map.of(a.id(), "CONTROLLING", b.id(), "NO SIGNAL", c.id(), "CONTROLLING");
        assertEquals(List.of(b.id(), c.id()), ids(ControlDue.atCadence(boxes, Set.of(), INPUTS, last, false, PLANT)));
    }
}
