package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.solver.PhaseLayout;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * A junction with one open connection passes no flow and stands at its neighbour's pressure (hold fix 3, 2026-11-24,
 * {@code StepEquations.soleConnection}). Coking seed 118's tee: a thin line (3.14e-4 m2) from a node at 93 kPa, its other two
 * lines shut, the tee at 38 kPa with the line's law flow far above its velocity cap into it. Its continuity on the
 * transported flow had no slope there (pivot 4.3e-13 in the tee's pressure) and every trial left the domain. The other two
 * lines are shut by a blocked mask, which writes the same closed set of the pass the one-way closures write.
 */
class JunctionSoleConnectionTest {
    private static final Runnable NOOP = () -> {};
    private final FluidThermodynamics model = FluidTestSupport.networkModel().on(List.of("Methane"));
    private final int methane = model.components().indexOf("Methane");
    private final double[] mw = model.molecularWeights();

    private FluidThermodynamics.State gas(double pressure) { var n = new double[mw.length]; n[methane] = 1; return model.flashTP(364, pressure, n, NOOP); }
    private static double sum(double[] v) { double s = 0; for (double x : v) s += x; return s; }

    /** Feed (93 kPa) -- thin line -- tee -- generator (70 kPa) and void (101.3 kPa), the last two shut when {@code shut}. */
    private PassiveNetwork graph(int blocked) {
        var nodes = List.of(new PassiveNetwork.Reservoir(1, 0, gas(93000), PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, gas(38000), PassiveNetwork.NodeKind.JUNCTION),
                new PassiveNetwork.Reservoir(3, 0, gas(70000), PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(4, 0, gas(101325), PassiveNetwork.NodeKind.VOID));
        var thin = new PipeResistance.Geometry(10, .02, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        var main = new PipeResistance.Geometry(10, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        var pipes = List.of(new PassiveNetwork.Pipe(10, 0, 1, List.of(thin), new FlowControl.Passive()),
                new PassiveNetwork.Pipe(11, 1, 2, List.of(main), new FlowControl.Passive(), blocked),
                new PassiveNetwork.Pipe(12, 1, 3, List.of(main), new FlowControl.Passive(), 3));
        return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes, pipes), model);
    }
    private PassiveStepSolver.Result step(PassiveNetwork graph, double[] flows) {
        var solver = new PassiveStepSolver(model); var modes = new ArrayList<FlowControl.Mode>();
        for (int i = 0; i < flows.length; i++) modes.add(FlowControl.Mode.PASSIVE);
        solver.carry = new PassiveStepSolver.CarriedPoint(graph.pipes().stream().map(PassiveNetwork.Pipe::identity).toList(), PassiveStepSolver.nodeIds(graph),
                graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(), List.of(), false, flows.clone(), flows.clone(), new double[flows.length], List.copyOf(modes));
        try { return solver.solve(graph, .05, NOOP); }
        catch (SparseNewton.Nonconvergence failure) { fail("the step is held: " + failure.getMessage()); return null; }
    }
    private void ledger(PassiveNetwork graph, PassiveStepSolver.Result result) {
        var held = graph.reservoirs().get(1).inventory().moles(); var after = result.inventories().get(1).moles();
        double[] external = new double[mw.length];
        // Every boundary of the island is the feed or a sink of the tee's lines: their sum is what crossed into the tee.
        for (var transfer : result.boundaries()) { var n = transfer.moles(); for (int c = 0; c < n.length; c++) external[c] += n[c]; }
        for (int c = 0; c < after.length; c++) assertEquals(0, (after[c] - held[c] - external[c]) / Math.max(1, held[c]), 1e-12, "component " + c + " of the tee");
    }

    @Test void aTeeWithOneOpenLineCarriesNoFlowAndStandsAtItsNeighboursPressure() {
        var graph = graph(3);
        var feed = gas(93000); double density = feed.mass() / feed.volume(), cap = density * Math.PI * .01 * .01 * model.maximumVelocityMetresPerSecond();
        var result = step(graph, new double[]{20 * cap, 0, 0});
        double flow = result.massFlows()[0], tee = result.states().get(1).pressure();
        System.out.printf(Locale.ROOT, "JUNCTION_SOLE cap %.6e kg/s, start law flow %.6e; end flow %.3e kg/s, tee %.6f Pa; %d Newton iterations%n",
                cap, 20 * cap, flow, tee, result.numerical().iterations());
        assertEquals(0, flow, 1e-9 * cap, "no flow passes the tee");
        assertEquals(93000, tee, 1e-6 * 93000, "the tee at its neighbour's pressure (no static head: one level)");
        ledger(graph, result);
    }

    @Test void aTeeWithTwoOpenLinesPassesItsFlow() {
        // The second line open, to a void at 70 kPa: feed -> tee -> void, the rule does not reach the tee.
        var nodes = new ArrayList<>(graph(3).reservoirs());
        nodes.set(2, new PassiveNetwork.Reservoir(3, 0, gas(70000), PassiveNetwork.NodeKind.VOID));
        var shut = graph(3);
        var graph = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes, List.of(shut.pipes().get(0), shut.pipes().get(1).withBlockedDirections(0), shut.pipes().get(2))), model);
        var result = step(graph, new double[]{.01, .01, 0});
        double in = result.massFlows()[0], out = result.massFlows()[1];
        System.out.printf(Locale.ROOT, "JUNCTION_SOLE two lines: in %.9e out %.9e kg/s, tee %.3f Pa%n", in, out, result.states().get(1).pressure());
        assertTrue(in > 0 && out > 0, "the tee passes its flow");
        assertEquals(in, out, 1e-9 * in, "what arrives leaves");
        ledger(graph, result);
    }
}
