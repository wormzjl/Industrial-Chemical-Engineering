package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The pipes on each side of a shut valve read their own side's pressure (batch 2026-12-25-amine-absorption, {@code CHECK_VALVE_CUT_PLAN.md} section 18): water at 1.5 bar, a valve in
 * the middle of seven pipes, an end at 0.95 bar. A gauge took its value along the whole connection, the shut check valve at its end included: 115 kPa before it and 100 behind.
 */
class ShutValveReadingTest {
    private static final int Y = 64, VALVE = 4;
    private static final PhysicalFluidTopology.Direction EAST = PhysicalFluidTopology.Direction.EAST;
    private final EventPathWorld w = new EventPathWorld();
    private final long[] ids = new long[9];

    /** Source, pipes at 1 to 7, end; the piece at {@link #VALVE} is a pipe, or a flow valve that is set to nothing. */
    private void line(boolean flowValve) {
        w.runTo(100);
        ids[0] = w.place(0, Y, 0, Kind.GENERATOR, EAST, StorageRig.water(0), .1);
        for (int x = 1; x < 8; x++)
            ids[x] = x == VALVE && flowValve ? w.place(x, Y, 0, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 0, new UUID(19, 1), 1), null, .1)
                    : w.place(x, Y, 0, Kind.PIPE, EAST, .1);
        ids[8] = w.place(8, Y, 0, Kind.VOID, EAST, StorageRig.sink(), .1);
    }

    private void sidesReadTheirOwn(String what) {
        w.runTo(w.ledger.onlineTick() + 2000);
        w.assertKeptUp(what);
        for (int x = 1; x < 8; x++) {
            if (x == VALVE) continue;
            var reading = w.registry.pipeReading(ids[x]);
            assertNotNull(reading, what + ", pipe " + x);
            assertEquals(0, reading.massFlow(), 1e-9, what + ", pipe " + x);
            assertEquals(x < VALVE ? 150_000 : 95_000, reading.pressure(), 10, what + ", pipe " + x);
        }
    }

    /** Its run proves it for a plain check valve that points back, without a meter and with one on a pipe of each side, whose sample a sensor and a control loop read. Fails before the cure. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aCheckValveThatPointsBackPartsTheReading(boolean metered) {
        line(false);
        w.runTo(w.ledger.onlineTick() + 1);
        if (metered) for (int x : new int[] {2, 6}) w.registry.flowmeter(ids[x], true);
        assertTrue(w.registry.installPipeValve(ids[VALVE], EAST, PhysicalFluidTopology.Cutoff.CHECK));
        w.registry.togglePipeCutoff(ids[VALVE]);
        sidesReadTheirOwn(metered ? "metered" : "plain");
    }

    /** Its run proves that a flow valve set to nothing parts it too, as before: it takes the whole step itself, at the start of its line. */
    @Test
    void aShutFlowValvePartsTheReading() {
        line(true);
        sidesReadTheirOwn("flow valve");
    }

    /**
     * Its run proves that the pipe between a pump and its check valve reads the pump's own side, and the pipe behind the valve the header's: a pump that stands, its suction's
     * 150 kPa under a header of 400; one that runs, its 650 kPa at no flow under a header of 800. The pump's outlet reads the same, and so does a meter on the pipe. Before, both showed the header's.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void aPumpBeforeItsCheckValveReadsItsOwnSide(boolean runs) {
        double header = runs ? 800_000 : 400_000, own = runs ? 650_000 : 150_000;
        w.runTo(100);
        w.place(0, Y, 0, Kind.GENERATOR, EAST, StorageRig.water(0), .1);
        w.place(1, Y, 0, Kind.PIPE, EAST, .1);
        long pump = w.place(2, Y, 0, Kind.PUMP, EAST, new FlowControl.Pump(runs ? .01 : 0, 500_000), null, .1);
        long before = w.place(3, Y, 0, Kind.PIPE, EAST, .1), metered = w.place(4, Y, 0, Kind.PIPE, EAST, .1), check = w.place(5, Y, 0, Kind.PIPE, EAST, .1), behind = w.place(6, Y, 0, Kind.PIPE, EAST, .1);
        var water = StorageRig.water(0);
        w.place(7, Y, 0, Kind.GENERATOR, EAST, new FluidDeviceSpec(water.volume(), water.temperature(), header, water.composition()), .1);
        w.runTo(w.ledger.onlineTick() + 1);
        w.registry.flowmeter(metered, true);
        assertTrue(w.registry.installPipeValve(check, EAST, PhysicalFluidTopology.Cutoff.CHECK));
        w.runTo(w.ledger.onlineTick() + 2000);
        w.assertKeptUp("runs " + runs);
        assertEquals(0, w.registry.pipeReading(before).massFlow(), 1e-9);
        assertEquals(own, w.registry.pipeReading(before).pressure(), 1_000, "between the pump and its check valve");
        assertEquals(own, w.registry.pipeReading(metered).pressure(), 1_000, "a meter there");
        assertEquals(header, w.registry.pipeReading(behind).pressure(), 1_000, "behind the check valve");
        var result = w.coordinator.lastResult(w.registry.owner(pump)).orElseThrow();
        for (var pipe : result.graph().pipes())
            if (pipe.control() instanceof FlowControl.Mover)
                for (var row : result.observations()) if (row.pipe() == pipe.id()) assertEquals(own, row.firstPressure(), 1_000, "the pump's outlet");
    }

    /** Its run proves that a running line reads as before the cure: falling along the pipes, the check valve open. */
    @Test
    void anOpenCheckValvePartsNothing() {
        line(false);
        assertTrue(w.registry.installPipeValve(ids[VALVE], EAST, PhysicalFluidTopology.Cutoff.CHECK));
        w.runTo(w.ledger.onlineTick() + 2000);
        w.assertKeptUp("open");
        double before = 150_000;
        for (int x = 1; x < 8; x++) {
            var reading = w.registry.pipeReading(ids[x]);
            assertTrue(reading.massFlow() > 1, "pipe " + x);
            assertTrue(reading.pressure() < before && reading.pressure() > 95_000, "pipe " + x + ": " + reading.pressure() + " after " + before);
            before = reading.pressure();
        }
    }
}
