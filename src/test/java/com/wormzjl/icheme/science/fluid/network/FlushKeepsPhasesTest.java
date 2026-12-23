package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.state.ParticleSize;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The trace flush keeps the phases a node has (fault 19 of batch 2026-12-23-test-world-hydroprocessing). A compound under
 * {@link PassiveIntervalSolver#TRACE_FLUSH_FRACTION} is below the last bit of the node, so taking it out changes no split. A flash at
 * the node's temperature and pressure did: pure water boils at one temperature, and wet steam at -27,152 J/mol came back as dry
 * steam at +3,073 on a stock that was still wet.
 */
class FlushKeepsPhasesTest {
    private static final Runnable NOOP = () -> {};
    private static final double PRESSURE = 250_000, WET = -27_151.717391297;
    private final FluidThermodynamics model = FluidTestSupport.networkModel();
    private final int n = model.componentCount(), water = model.components().indexOf("Water"), methane = model.components().indexOf("Methane"),
            cut = model.components().indexOf("crude_pc10");

    private static double sum(double[] x) {
        return Arrays.stream(x).sum();
    }

    private FluidThermodynamics.State wetSteam(double moles) {
        double[] z = new double[n];
        z[water] = moles;
        return model.equilibriumPH(400.568109, PRESSURE, moles * WET, z, NOOP);
    }

    private static double perMole(FluidThermodynamics.State s) {
        return s.enthalpy() / sum(PhaseLayout.totalAmounts(s));
    }

    /** The off-gas line of the sump rig: a generator of wet steam, its fitting with the last of the methane, a valve to a void. */
    @Test
    void aFittingOfWetSteamStaysWetWhenItsLastTraceLeaves() {
        var steam = wetSteam(1);
        assertTrue(sum(steam.vaporAmountsView()) > .2 && sum(steam.aqueousAmountsView()) > .7, "wet steam");
        double[] nitrogen = new double[n];
        nitrogen[model.components().indexOf("Nitrogen")] = 1;
        var built = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, steam, PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, steam, PassiveNetwork.NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, model.flashTP(330, 150_000, nitrogen, NOOP), PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, new PipeResistance.Geometry(1, .1, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0)),
                        new PassiveNetwork.Pipe(11, 1, 2, List.of(new PipeResistance.Geometry(1, .1, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0)),
                                new FlowControl.ControlValve(FlowControl.ValveSource.MASS_FLOW, .00274, new UUID(0x19, 1), 1)))), model);
        var node = built.reservoirs().get(1);
        double[] held = node.inventory().moles(), vapour = node.state().vaporAmounts();
        double trace = 1e-26 * sum(held);
        held[methane] = trace;
        vapour[methane] = trace;
        var with = model.state(node.state().temperature(), node.state().pressure(), vapour, node.state().liquidAmounts(), node.state().aqueousAmounts());
        var graph = new PassiveNetwork(List.of(built.reservoirs().get(0), new PassiveNetwork.Reservoir(2, 0, with, PassiveNetwork.NodeKind.JUNCTION,
                node.inventory().with(held, node.inventory().internalEnergy(), node.inventory().solids())), built.reservoirs().get(2)), built.pipes());
        var result = new PassiveIntervalSolver(model).solve(graph, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        var after = result.graph().reservoirs().get(1);
        assertEquals(1, result.boundaries().stream().filter(b -> b.nodeId() == 2 && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.FLUSH).count(), "the trace is flushed once");
        assertEquals(0, after.inventory().moles()[methane], "and gone");
        double stock = after.inventory().internalEnergy() / sum(after.inventory().moles()), state = perMole(after.state());
        System.out.printf("FLUSH_WET stock %.3f J/mol, state %.3f J/mol%n", stock, state);
        assertEquals(WET, stock, 1, "the stock is wet steam");
        assertEquals(stock, state, 1, "and so is its state");
    }

    /** A film that held only what leaves goes with it; the other phases and the solids stay as they are. */
    @Test
    void aFilmOfNothingButTheTraceGoesWithIt() {
        var steam = wetSteam(10);
        double[] film = new double[n], kept = PhaseLayout.totalAmounts(steam);
        film[cut] = 1e-26;
        var solids = new SolidInventory(List.of(new SolidInventory.Population(model.solids.require("icheme:coke"), new ParticleSize("0.0001"), 1e-3)));
        var with = model.state(steam.temperature(), steam.pressure(), steam.vaporAmounts(), film, steam.aqueousAmounts()).withSolids(solids);
        assertTrue(sum(with.liquidAmountsView()) > 0, "a film");
        var after = PassiveIntervalSolver.without(model, with, kept);
        assertEquals(0, sum(after.liquidAmountsView()), "the film is gone");
        assertArrayEquals(steam.vaporAmounts(), after.vaporAmounts(), "the vapour stays");
        assertArrayEquals(steam.aqueousAmounts(), after.aqueousAmounts(), "the water stays");
        assertEquals(perMole(steam), perMole(after), 1e-9 * Math.abs(WET), "at its energy");
        assertEquals(1e-3, after.withSolids(solids).solids().massKg(), "the solids are given back by the caller");
    }
}
