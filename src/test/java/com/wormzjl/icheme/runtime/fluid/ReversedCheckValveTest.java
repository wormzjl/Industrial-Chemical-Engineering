package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A plain check valve fitted the wrong way round behind a running pump, with a flow valve after it (batch 2026-12-25-amine-absorption, {@code CHECK_VALVE_CUT_PLAN.md} section 18):
 * water from 1.5 bar, a pump of 0.01 m³/s that lifts 500 kPa at no flow, the check valve, a flow valve, 0.95 bar. The pump stands at its shutoff head before the check valve,
 * 650 kPa; nothing passes; the line behind is open to its end at 95 kPa, and its flow valve stands open and finds nothing to hold.
 */
class ReversedCheckValveTest {
    private static final int Y = 64;
    private static final PhysicalFluidTopology.Direction EAST = PhysicalFluidTopology.Direction.EAST;
    private final EventPathWorld w = new EventPathWorld();
    private long before, check, behind;

    /** Along x: source, pipe, pump, pipe, check valve, pipe, flow valve set to {@code kilograms} kg/s, pipe, end. The check valve lets the water through until it is turned. */
    private void line(double kilograms) {
        w.runTo(100);
        w.place(0, Y, 0, Kind.GENERATOR, EAST, StorageRig.water(0), .1);
        pipe(1, 0);
        w.place(2, Y, 0, Kind.PUMP, EAST, new FlowControl.Pump(.01, 500_000), null, .1);
        before = pipe(3, 0);
        check = pipe(4, 0);
        behind = pipe(5, 0);
        outlet(0, kilograms);
        assertTrue(w.registry.installPipeValve(check, EAST, PhysicalFluidTopology.Cutoff.CHECK));
    }

    private long pipe(int x, int z) {
        return w.place(x, Y, z, Kind.PIPE, EAST, .1);
    }

    private void outlet(int z, double kilograms) {
        w.place(6, Y, z, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, kilograms, new UUID(18, z), 1), null, .1);
        pipe(7, z);
        w.place(8, Y, z, Kind.VOID, EAST, StorageRig.sink(), .1);
    }

    private void cycles(int n) {
        w.runTo(w.ledger.onlineTick() + 100L * n);
    }

    private void standsStill(String what) {
        w.assertKeptUp(what);
        for (long pipe : new long[] {before, behind}) assertEquals(0, w.registry.pipeReading(pipe).massFlow(), 1e-9, what + ": nothing passes");
        assertEquals(650_000, w.registry.pipeReading(before).pressure(), 1_000, what + ": the pump at its shutoff head");
        assertEquals(95_000, w.registry.pipeReading(behind).pressure(), 1_000, what + ": the line behind at its end's pressure");
    }

    /**
     * Its run proves that the network stands still, not held, however the valve came to point back: built so (2 kg/s), and that a set over the pump's 10 kg/s makes no
     * difference (12 kg/s). Held today at 2 kg/s: the flow valve's change to regulation closes the pump, and the search returns to its first pass. At 12 kg/s the valve never
     * leaves its open mode, so today's search should end; a hold there refutes that cause.
     */
    @ParameterizedTest
    @ValueSource(doubles = {2, 12})
    void aPumpStandsBeforeACheckValveBuiltAgainstIt(double kilograms) {
        line(kilograms);
        w.registry.togglePipeCutoff(check);
        cycles(20);
        standsStill("built against the pump, " + kilograms + " kg/s");
    }

    /** Its run proves the same for a valve turned round in a running line, and that the line runs as before once it is turned back. Held today when it is turned. */
    @Test
    void aRunningLineStopsAtACheckValveTurnedRoundAndRunsAgain() {
        line(2);
        cycles(20);
        assertEquals(2, w.registry.pipeReading(behind).massFlow(), 1e-6, "running");
        w.registry.togglePipeCutoff(check);
        cycles(20);
        standsStill("turned round");
        w.registry.togglePipeCutoff(check);
        cycles(20);
        w.assertKeptUp("turned back");
        assertEquals(2, w.registry.pipeReading(behind).massFlow(), 1e-6, "running again");
    }

    /** Its run proves that the cure asks for no flow valve in one row with the pump: two of them, of 2 and 3 kg/s, on a tee behind the turned check valve. Not run before: today's answer is not known. */
    @Test
    void twoFlowValvesOnATeeStandStillToo() {
        line(2);
        pipe(5, 1);
        pipe(5, 2);
        outlet(2, 3);
        w.registry.togglePipeCutoff(check);
        cycles(20);
        standsStill("two outlets");
    }
}
