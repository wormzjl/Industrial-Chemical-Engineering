package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Three compressors in a row before a flow valve, from a header at 21.8 bar into a loop at 112.2 bar (batch 2026-12-25-amine-absorption, the hydrogen make-up of the
 * hydrocracking unit by a direct call, on nitrogen): each lifts at most three times its suction and no more than its motor turns, 900, 1000 and 1000 kW. At 0.4094 m³/s
 * the first takes 9.4 kg/s of nitrogen, and the valve is set to 9.
 */
class CompressorsInSeriesTest {
    private static final int Y = 64;

    /** Its run proves that the row comes up from rest and holds the valve's 9 kg/s, with no held network. */
    @Test
    void aRowOnMotorsReachesItsLoopAndTheValveHoldsItsSet() {
        var w = new EventPathWorld();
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
        w.place(x++, Y, 0, Kind.VALVE, EAST, new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, 9, new UUID(18, 1), 1), null, .1);
        long behind = w.place(x++, Y, 0, Kind.PIPE, EAST, .1);
        w.place(x, Y, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 112.2e5, gas.composition()), .1);
        w.runTo(2100);
        assertTrue(w.held.isEmpty(), () -> "no held island: " + w.held.getFirst());
        assertEquals(9, w.registry.pipeReading(behind).massFlow(), 1e-3, "the valve's set");
    }
}
