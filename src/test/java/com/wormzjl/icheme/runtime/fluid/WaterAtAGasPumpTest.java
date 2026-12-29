package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.machine.CentrifugalPump;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Liquid that comes to a pump that ran on gas (batch 2026-12-25-amine-absorption): the first step in which the suction holds both passes 1.8 m3/s of them through a
 * pump of 0.02 m3/s, and its breakdown NPSH is that of the liquid in it alone. The header stands at 2 bar, under the source's 2.6, so the gas blows through the pump.
 */
class WaterAtAGasPumpTest {
    /** Water pushes the gas out and the pump ends on 52.8 kg/s of it, as with water from the start. */
    @Test void waterTakesThePumpOver() {
        double steady = pumped("Water", 0, false);
        assertEquals(52.8, steady, .1);
        assertEquals(steady, pumped("Water", 0, true), .1);
    }

    @Test void soDoWaterWithGasInItAndAnOil() {
        assertTrue(pumped("Water", .02, true) > 0);
        assertTrue(pumped("Water", .05, true) > 0);
        assertTrue(pumped("Water", .37, true) > 0);
        assertTrue(pumped("crude", 0, true) > 0);
    }

    /** What the pump moves at the end, kg/s, of {@code liquid} with {@code gas} of nitrogen by volume, after nitrogen alone where {@code gasFirst}; no network is held on the way. */
    private static double pumped(String liquid, double gas, boolean gasFirst) {
        var w = new EventPathWorld();
        w.runTo(100);
        var axis = w.model.components();
        double[] n = new double[axis.size()];
        for (int i = 0; i < n.length; i++)
            if (axis.get(i).equals(liquid) || liquid.equals("crude") && axis.get(i).startsWith("crude_pc")) n[i] = liquid.equals("crude") ? 1 : 989.5 / .018015;
        n[axis.indexOf("Nitrogen")] = gas / (1 - gas) * 2.5e5 / (8.314 * 320);
        var nitrogen = new FluidDeviceSpec(1, 320, 2.6e5, FluidDeviceSpec.nitrogen(w.catalog).composition());
        var wet = new FluidDeviceSpec(1, 320, 2.6e5, n);
        long source = w.place(0, 70, 0, Kind.GENERATOR, EAST, gasFirst ? nitrogen : wet, .2);
        for (int x = 1; x <= 5; x++) w.place(x, 70, 0, Kind.PIPE, EAST, x > 3 ? .05 : .2);
        w.place(6, 70, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 1.05e5, nitrogen.composition()), .05);
        w.place(3, 69, 0, Kind.PIPE, EAST, .2);
        w.place(3, 68, 0, Kind.PIPE, EAST, .2);
        w.place(4, 68, 0, Kind.PUMP, EAST, new FlowControl.Machine(new CentrifugalPump(.02, 400, .7, 2950), 1, true), null, .2);
        w.place(5, 68, 0, Kind.PIPE, EAST, .15);
        w.place(6, 68, 0, Kind.PIPE, EAST, .15);
        w.place(7, 68, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 2e5, nitrogen.composition()), .15);
        w.runTo(700);
        if (gasFirst) {
            var was = w.registry.at(new PhysicalFluidTopology.Position(EventPathWorld.DIM, 0, 70, 0)).orElseThrow();
            w.registry.submit(List.of(new WorldTopologyLedger.Edit(source, new WorldTopologyLedger.Registration(was.device(), wet, was.revision() + 1))), w.ledger.nextIdentity(), null);
        }
        w.runTo(2100);
        assertTrue(w.held.isEmpty(), () -> liquid + " with " + gas + ": " + w.held);
        for (var island : w.coordinator.snapshots())
            for (int e = 0; e < island.graph().pipes().size(); e++)
                if (island.graph().pipes().get(e).control() instanceof FlowControl.Machine) return island.lastResult().orElseThrow().endpointFlows()[e];
        throw new AssertionError("no pump");
    }
}
