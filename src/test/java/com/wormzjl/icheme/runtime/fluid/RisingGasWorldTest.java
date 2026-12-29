package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A pump on a leg of 0.2 m bore beside a line that ran on nitrogen and then runs on water (batch 2026-12-25-amine-absorption): the gas of the leg rises into the line and the
 * pump lifts against 30 bar, as with water from the start.
 */
class RisingGasWorldTest {
    private static final int Y = 70;

    /** Its run proves that a leg under the line, and one level with it, gives its gas up for the line's water, and that the pump then moves what it moves with water from the start, 32.7 kg/s. */
    @Test
    void aPumpOnALegThatHeldGasLiftsOnceTheLineRunsOnWater() {
        assertEquals(32.7, pumped(-1, 0), .1);
        assertEquals(32.5, pumped(0, 0), .1);
    }

    /** Its run proves that a leg over the line keeps its gas. */
    @Test
    void aPumpOverTheLineStaysOnItsGas() {
        assertEquals(0, pumped(1, 0));
    }

    /**
     * Its run proves that water with 37 % of nitrogen by volume leaves the pump shut, though the leg under the line fills with water: a pump's head falls with the gas in what
     * supplies it, and that is the line.
     */
    @Test
    void aPumpUnderALineWithAThirdOfGasStaysShutThoughItsLegHoldsWater() {
        assertEquals(0, pumped(-1, .37));
    }

    /** What the pump moves, kg/s, on a leg of two blocks {@code dy} from the line, whose water carries {@code gas} of nitrogen by volume. */
    private static double pumped(int dy, double gas) {
        var w = new EventPathWorld();
        w.runTo(100);
        var axis = w.model.components();
        double[] n = new double[axis.size()];
        n[axis.indexOf("Water")] = 989.5 / .018015;
        n[axis.indexOf("Nitrogen")] = gas / (1 - gas) * 2.5e5 / (8.314 * 320);
        var nitrogen = new FluidDeviceSpec(1, 320, 2.6e5, FluidDeviceSpec.nitrogen(w.catalog).composition());
        var water = new FluidDeviceSpec(1, 320, 2.6e5, n);
        long source = w.place(0, Y, 0, Kind.GENERATOR, EAST, nitrogen, .2);
        for (int x = 1; x <= 5; x++) w.place(x, Y, 0, Kind.PIPE, EAST, x > 3 ? .05 : .2);
        w.place(6, Y, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 1.05e5, nitrogen.composition()), .05);
        int y = Y + 2 * dy, z = dy == 0 ? 2 : 0;
        w.place(3, Y + dy, dy == 0 ? 1 : 0, Kind.PIPE, EAST, .2);
        w.place(3, y, z, Kind.PIPE, EAST, .2);
        w.place(4, y, z, Kind.PUMP, EAST, new FlowControl.Machine(new CentrifugalPump(.02, 400, .7, 2950), 1, true), null, .2);
        w.place(5, y, z, Kind.PIPE, EAST, .15);
        w.place(6, y, z, Kind.PIPE, EAST, .15);
        w.place(7, y, z, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 30e5, nitrogen.composition()), .15);
        w.runTo(700);
        var was = w.registry.at(new PhysicalFluidTopology.Position(EventPathWorld.DIM, 0, Y, 0)).orElseThrow();
        w.registry.submit(List.of(new WorldTopologyLedger.Edit(source, new WorldTopologyLedger.Registration(was.device(), water, was.revision() + 1))), w.ledger.nextIdentity(), null);
        w.runTo(2100);
        assertTrue(w.held.isEmpty(), w.held.toString());
        var island = w.coordinator.snapshots().stream().filter(s -> s.graph().pipes().stream().anyMatch(p -> p.control() instanceof FlowControl.Machine)).findFirst().orElseThrow();
        for (int e = 0; e < island.graph().pipes().size(); e++) {
            var pipe = island.graph().pipes().get(e);
            if (!(pipe.control() instanceof FlowControl.Machine)) continue;
            var leg = island.graph().reservoirs().get(pipe.first()).state();
            assertEquals(dy <= 0, leg.mass() / leg.volume() > 900, "the leg's density");
            return island.lastResult().orElseThrow().endpointFlows()[e];
        }
        throw new AssertionError("no pump");
    }
}
