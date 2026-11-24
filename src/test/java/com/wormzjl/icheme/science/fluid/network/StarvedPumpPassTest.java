package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.solver.SparseNewton;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * A pass that failed gave no verdict on its active set (hold fix 4, 2026-11-24, {@code PassiveStepSolver.PassRecord}).
 * Bundled seed 116: a set-flow pump (0.01 m3/s, at most +5 bar) draws water through a junction from a 326 kPa generator and
 * delivers to a tank 1 m up. Its law pass started from 7.817 kg/s (the line at 0.979 kg/s, the junction at 89.70 kPa), pulled
 * the suction to 1.3 Pa and failed; the suction-limit pass converged at 1.134 kg/s; the law pass from that point had the
 * first pass's key and was refused as a cycle before it was solved, at every step size. Its steady state is the law on its
 * relief branch: the rise limit's head at about 0.98 kg/s, the suction near 89 kPa.
 */
class StarvedPumpPassTest {
    private static final Runnable NOOP = () -> {};
    private static final double T = 304.2121, SUPPLY = 326062.6490828153, JUNCTION = 89701.22487797188, FLOOR = 10202;
    private final FluidThermodynamics model = FluidTestSupport.networkModel().on(List.of("Nitrogen"));
    private final int water = model.components().indexOf("Water");

    private FluidThermodynamics.State water(double t, double p) { var n = new double[model.componentCount()]; n[water] = 1; return model.flashTP(t, p, n, NOOP); }
    /** A 0.01 m line whose loss at 1.134 kg/s of the generator's water is {@code drop} Pa. */
    private PipeResistance.Geometry line(double drop) {
        var w = water(T, SUPPLY); double rho = w.mass() / w.volume(), mu = 7.9e-4;
        var metre = new PipeResistance.Geometry(1, .01, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        return new PipeResistance.Geometry(drop / PipeResistance.pressureDrop(metre, 1.134151, rho, mu), .01, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    }
    /** The junction (z 4), the tank (z 5, empty), the generator (z 4); the pump from the junction to the tank, the suction line
     * from the junction to the generator: 316 kPa of loss at 1.134 kg/s on the suction, 632 kPa on the discharge. */
    private PassiveNetwork rig() {
        var nodes = List.of(new PassiveNetwork.Reservoir(5, 4, water(T, JUNCTION), PassiveNetwork.NodeKind.JUNCTION), PassiveNetwork.emptyVessel(7, 5, 1, model),
                new PassiveNetwork.Reservoir(9, 4, water(304.1606687169588, SUPPLY), PassiveNetwork.NodeKind.GENERATOR));
        return PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(nodes, List.of(new PassiveNetwork.Pipe(10, 0, 1, List.of(line(632e3)), new FlowControl.Pump(.01, 5e5)),
                new PassiveNetwork.Pipe(11, 0, 2, List.of(line(316e3)), new FlowControl.Passive()))), model);
    }
    private PassiveStepSolver.Result step(PassiveNetwork graph, double pump, double suction) {
        var solver = new PassiveStepSolver(model); double[] flows = {pump, suction};
        solver.carry = new PassiveStepSolver.CarriedPoint(graph.pipes().stream().map(PassiveNetwork.Pipe::identity).toList(), PassiveStepSolver.nodeIds(graph),
                graph.reservoirs().stream().map(PassiveNetwork.Reservoir::state).toList(), List.of(), false, flows.clone(), flows.clone(), new double[2],
                List.of(FlowControl.Mode.MOVER_LAW, FlowControl.Mode.PASSIVE));
        try { return solver.solve(graph, .2, NOOP); }
        catch (SparseNewton.Nonconvergence failure) { fail("the step is held: " + failure.getMessage()); return null; }
    }

    @Test void aPumpStarvedFromAFailedStartEndsOnItsLawAtItsRiseLimit() {
        var graph = rig();
        // The rig's own relief-branch point: the law from a start at it.
        var relief = step(graph, .98, -.98);
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; PassiveStepSolver.Result result;
        long passes;
        try { result = step(graph, 7.817293, -.9794554); passes = SolverDiagnostics.activeSetPasses.sum(); }
        finally { SolverDiagnostics.ENABLED = false; }
        var suction = result.states().get(0); double rho = suction.mass() / suction.volume();
        var pump = (FlowControl.Pump) graph.pipes().get(0).control();
        double limit = pump.riseLimit(rho, suction.pressure(), model.pumpReferenceDensity(), 1), head = result.devicePressureChanges()[0];
        System.out.printf(Locale.ROOT, "STARVED_PUMP relief start: %.6f kg/s, mode %s; failed start: %.6f kg/s, mode %s, head %.6e Pa (rise limit %.6e), suction %.3f Pa, %d passes%n",
                relief.massFlows()[0], relief.modes().get(0), result.massFlows()[0], result.modes().get(0), head, limit, suction.pressure(), passes);
        assertEquals(FlowControl.Mode.MOVER_LAW, result.modes().get(0), "the pump ends on its law");
        assertEquals(relief.massFlows()[0], result.massFlows()[0], .01 * relief.massFlows()[0], "at the rig's relief-branch flow");
        assertEquals(.98, result.massFlows()[0], .03, "about 0.98 kg/s");
        // On the relief branch: a tenth of the set flow, 1 % under the rise limit.
        assertEquals(limit, head, .015 * limit, "the head at the rise limit");
        assertTrue(head < limit, "under it");
        assertTrue(suction.pressure() > FLOOR, "the suction above the floor: " + suction.pressure());
        // Law (fails), suction limit (converges), law (converges): three passes, the third ending on the law.
        assertEquals(3, passes, "law fails, suction limit converges, law converges");
    }

    @Test void aKeyIsSolvedAgainOnlyFromANewStartAfterAFailure() {
        var carry = PassiveStepSolver.CarriedPoint.none(); List<FluidThermodynamics.State> seeds = new ArrayList<>();
        var first = new PassiveStepSolver.PassOrigin(carry, seeds, null, null);
        var converged = new PassiveStepSolver.PassRecord(first); converged.converged = true;
        assertFalse(converged.solvedAgainFrom(new PassiveStepSolver.PassOrigin(PassiveStepSolver.CarriedPoint.none(), new ArrayList<>(), null, null)),
                "two converged passes alternating: a repeat of a converged key is a cycle, from any start");
        var failed = new PassiveStepSolver.PassRecord(first);
        assertFalse(failed.solvedAgainFrom(new PassiveStepSolver.PassOrigin(carry, seeds, null, null)), "a failed key from the same start is a cycle");
        var other = new PassiveStepSolver.PassOrigin(PassiveStepSolver.CarriedPoint.none(), seeds, null, null);
        assertTrue(failed.solvedAgainFrom(other), "a failed key from another pass's point is solved again");
        assertFalse(failed.solvedAgainFrom(new PassiveStepSolver.PassOrigin(PassiveStepSolver.CarriedPoint.none(), seeds, null, null)), "once: its second failure is the cycle");
    }
}
