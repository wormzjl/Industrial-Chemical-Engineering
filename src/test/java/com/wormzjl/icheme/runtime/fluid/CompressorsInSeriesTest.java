package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Three compressors in a row before a flow valve, from a header at 21.8 bar into a loop at 112.2 bar (batch 2026-12-25-amine-absorption, the hydrogen make-up of the
 * hydrocracking unit by a direct call, on nitrogen): each lifts at most three times its suction and no more than its motor turns, 900, 1000 and 1000 kW. No cooler
 * stands between them, so the third draws gas at 531 K and 88.6 bar, 54.1 kg/m³, and its 0.1231 m³/s are the most the row passes, 6.65 kg/s.
 */
class CompressorsInSeriesTest {
    private static final int Y = 64;

    /** Its run proves that the row comes up from rest under a set of 9 kg/s, with no held network, and passes what its third machine moves through a valve wide open. */
    @Test
    void aSetOverWhatAWarmRowMovesLeavesTheValveOpenAtWhatTheThirdMachineTakes() {
        var row = new Row(9);
        row.w.runTo(2100);
        row.passes(6.652, 1e-3);
    }

    /** Its run proves that the row comes up from rest and holds a set of 4 kg/s, and holds 6 kg/s once the set is raised while it runs. */
    @Test
    void theRowHoldsASetItCanMoveAndTheNextOne() {
        var row = new Row(4);
        row.w.runTo(1000);
        row.passes(4, 1e-6);
        row.set(6);
        row.w.runTo(2100);
        row.passes(6, 1e-6);
    }

    /** Its run proves that a valve that stood wide open takes its line back when its set is turned down while the row runs, and shuts and opens again. */
    @Test
    void aValveTurnedDownWhileTheRowRunsHoldsItsSet() {
        var row = new Row(12);
        row.w.runTo(1000);
        row.passes(6.652, 1e-3);
        row.set(4);
        row.w.runTo(1500);
        row.passes(4, 1e-6);
        row.set(0);
        row.w.runTo(1900);
        row.passes(0, 1e-9);
        row.set(6);
        row.w.runTo(2600);
        row.passes(6, 1e-6);
    }

    private static final class Row {
        final EventPathWorld w = new EventPathWorld();
        private final int valve;
        private final long behind;

        Row(double kilogramsPerSecond) {
            w.runTo(100);
            var gas = new FluidDeviceSpec(1, 320, 21.8e5, FluidDeviceSpec.nitrogen(w.catalog).composition());
            w.place(0, Y, 0, Kind.GENERATOR, EAST, gas, .2);
            double[] displacement = {.4094, .2263, .1231}, power = {900e3, 1e6, 1e6};
            int x = 1;
            w.place(x++, Y, 0, Kind.PIPE, EAST, .2);
            for (int k = 0; k < 3; k++) {
                w.place(x++, Y, 0, Kind.COMPRESSOR, EAST, new FlowControl.Compressor(displacement[k], 3, true, 0, 0, power[k]), null, .2);
                w.place(x++, Y, 0, Kind.PIPE, EAST, .15);
                w.place(x++, Y, 0, Kind.PIPE, EAST, .15);
            }
            valve = x;
            w.place(x++, Y, 0, Kind.VALVE, EAST, control(kilogramsPerSecond), null, .1);
            behind = w.place(x++, Y, 0, Kind.PIPE, EAST, .1);
            w.place(x, Y, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 112.2e5, gas.composition()), .1);
        }

        private static FlowControl.ControlValve control(double kilogramsPerSecond) {
            return new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, kilogramsPerSecond, new UUID(18, 1), 1);
        }

        void set(double kilogramsPerSecond) {
            var was = w.registry.at(new PhysicalFluidTopology.Position(EventPathWorld.DIM, valve, Y, 0)).orElseThrow();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(was.device().id(), new WorldTopologyLedger.Registration(
                    was.device().withControl(control(kilogramsPerSecond)), was.spec(), was.revision() + 1))), w.ledger.nextIdentity(), null);
        }

        void passes(double kilogramsPerSecond, double within) {
            assertTrue(w.held.isEmpty(), () -> "no held island: " + w.held.getFirst());
            assertEquals(kilogramsPerSecond, w.registry.pipeReading(behind).massFlow(), within, "what the valve passes");
        }
    }
}
