package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The step bound on a slot ratio (batch 2026-11-24-junction-trace-slope, SLOT_RATIO_STEP_PLAN.md): no held amount loses more
 * than 99 % of itself in one Newton step, through its total or through its split ({@link StepEquations#maximumStep}).
 *
 * <p>The rig: a feed of light crude (the first six cuts of bundled seed 941's feed, at 335.7483 K) through 10 m of 0.01 m line
 * into a closed 0.0235 m3 tank of nitrogen over an oil film, whose bottom liquid port drains through 2 m of 0.05 m line to a
 * void 2 m below. In 0.1 s the tank receives about 73 g of crude against a 2.30 g film; before the bound, the first Newton step
 * moved the oil cuts' vapour ratios by -32 (ten times their true move), the nitrogen cushion went into the liquid slot and the
 * step held. A junction's ratio takes the same bound.
 */
class SlotRatioStepTest {
    private static final Runnable NOOP = () -> {};
    private static final double T = 335.7483;
    private final FluidThermodynamics model = FluidTestSupport.networkModel();
    private final double[] mw = model.molecularWeights();

    /** {@code kilograms} of the feed's light end. */
    private double[] oil(double kilograms) {
        double[] stock = {19.545506600743117, 4.655347006601175, 41.40488104832892, 25.452083318467157, 87.0136728188674, 65.0152517295101};
        var n = new double[mw.length]; double kg = 0;
        for (int k = 0; k < 6; k++) { int i = model.components().indexOf(String.format(Locale.ROOT, "crude_pc%02d", k + 1)); assertTrue(i >= 0, "crude cut " + (k + 1)); n[i] = stock[k]; kg += stock[k] * mw[i]; }
        for (int c = 0; c < n.length; c++) n[c] *= kilograms / kg;
        return n;
    }
    private double mass(double[] n) { double m = 0; for (int c = 0; c < n.length; c++) m += n[c] * mw[c]; return m; }
    /** The rig, the feed at {@code feedPressure}, the tank holding {@code held} kg of oil under nitrogen at 101325 Pa. */
    private PassiveNetwork rig(double feedPressure, double held) {
        var feed = model.flashTP(T, feedPressure, oil(1), NOOP);
        double volume = .0235; var n = oil(held); int nitrogen = model.components().indexOf("Nitrogen");
        n[nitrogen] = 101325 * volume / (FluidThermodynamics.R * T);
        n[nitrogen] *= volume / model.flashTP(T, 101325, n, NOOP).volume();
        var tank = model.flashTP(T, 101325, n, NOOP);
        var air = new double[mw.length]; air[nitrogen] = 1;
        var nodes = List.of(new PassiveNetwork.Reservoir(1, 1, feed, PassiveNetwork.NodeKind.GENERATOR), new PassiveNetwork.Reservoir(2, 0, tank),
                new PassiveNetwork.Reservoir(3, -2, model.flashTP(298.15, 101325, air, NOOP), PassiveNetwork.NodeKind.VOID));
        var thin = new PipeResistance.Geometry(10, .01, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        var drain = new PipeResistance.Geometry(2, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        return new PassiveNetwork(nodes, List.of(new PassiveNetwork.Pipe(10, 0, 1, List.of(thin), new FlowControl.Passive()),
                new PassiveNetwork.Pipe(11, 1, 2, List.of(drain), new FlowControl.Passive(), 0, null, PassiveNetwork.PhasePort.LIQUID, PassiveNetwork.PhasePort.BULK)));
    }
    private static PassiveNetwork advance(PassiveNetwork graph, PassiveStepSolver.Result result) {
        var nodes = new ArrayList<PassiveNetwork.Reservoir>();
        for (int i = 0; i < graph.reservoirs().size(); i++) { var node = graph.reservoirs().get(i);
            nodes.add(node.fixed() ? node : new PassiveNetwork.Reservoir(node.id(), node.elevation(), result.states().get(i), node.kind(), result.inventories().get(i))); }
        return new PassiveNetwork(nodes, graph.pipes(), graph.scheduledTransfers());
    }
    private double gas(FluidThermodynamics.State tank) { return FluidThermodynamics.holdsPhase(tank, FluidThermodynamics.GAS) ? model.phaseMass(tank, FluidThermodynamics.GAS) : 0; }
    /** What arrives less what leaves less what the tank gained over {@code dt}, relative to what arrives. */
    private double ledger(PassiveNetwork graph, PassiveStepSolver.Result result, double dt) {
        double in = result.massFlows()[0] * dt, out = result.massFlows()[1] * dt;
        return (in - out - (mass(result.inventories().get(1).moles()) - mass(graph.reservoirs().get(1).inventory().moles()))) / in;
    }

    @Test void aSlotRatioMovesAtMostLnHundredWhereItTakesFromAHeldAmount() {
        var solver = new PassiveStepSolver(model);
        solver.solve(rig(1.7917e6, .00284), .05, NOOP);
        var equations = solver.acceptedEquations(); double[] x = solver.acceptedPoint();
        var layout = equations.layout[1]; int offset = equations.offsets[1], cut = model.components().indexOf("crude_pc04");
        int ratio = -1; for (int local = 0; local < layout.size(); local++) if (layout.ratioComponent(local) == cut && layout.ratioSlot(local) == FluidThermodynamics.State.VAPOR) ratio = offset + local;
        assertTrue(ratio >= 0, "the tank lays out the cut's vapour ratio");
        int total = offset + layout.amountVariable(cut); double floor = equations.clampFloors[total];
        double vapour = x[total] * layout.slotShare(x, offset, cut, FluidThermodynamics.State.VAPOR), liquid = x[total] * layout.slotShare(x, offset, cut, FluidThermodynamics.State.LIQUID);
        assertTrue(vapour > floor && liquid > floor, "both slots of the cut are held: " + vapour + ", " + liquid + " against " + floor);
        double expected = Math.log(100) / 32;
        // Its vapour held, the ratio falling: the vapour keeps 1 % of its share.
        double[] d = new double[x.length]; d[ratio] = -32;
        assertEquals(expected, equations.maximumStep(x, d), 1e-12 * expected, "a held slot losing through its ratio");
        assertEquals(StepEquations.LOG_RETENTION, -Math.log(.01), 1e-15, "ln(1 / TRACE_RETENTION)");
        // The same ratio rising takes from the reference slot (the liquid), held too.
        d[ratio] = 32;
        assertEquals(expected, equations.maximumStep(x, d), 1e-12 * expected, "the reference slot losing as the ratio rises");
        // A vapour slot at a trace bounds nothing, as a trace total does not.
        double[] trace = x.clone(); trace[ratio] = -80; d[ratio] = -32;
        assertTrue(x[total] * layout.slotShare(trace, offset, cut, FluidThermodynamics.State.VAPOR) <= floor, "the vapour slot is a trace");
        assertEquals(1, equations.maximumStep(trace, d), "a trace slot gives the whole step");
        // The total's own bound, smaller, still wins.
        d[total] = -99 * x[total];
        assertEquals(.01, equations.maximumStep(x, d), 1e-12, "the .99 rule on the total");
    }

    /**
     * A junction's split, the flash of what passes, bounds no step: the trial that moves it far takes its phases' equilibrium (batch
     * 2026-12-23-test-world-hydroprocessing, fault 60; from fault 21 until then it took the vessels' bound, ln 100).
     * A feed of the light crude under nitrogen at 2 bar through a junction into the void; at the solved point, a ratio of the
     * junction whose own slot is held far above its floor, moved by -50, comes back to where it stood, and the amounts' own bound still holds.
     */
    @Test void aJunctionsRatioFollowsItsPhases() {
        int nitrogen = model.components().indexOf("Nitrogen");
        var n = oil(.05); n[nitrogen] = 2e5 * .01 / (FluidThermodynamics.R * T);
        var feed = model.flashTP(T, 2e5, n, NOOP);
        var air = new double[mw.length]; air[nitrogen] = 1;
        var line = new PipeResistance.Geometry(2, .02, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
        var graph = PassiveNetwork.sizeJunctionHoldups(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(1, 0, feed, PassiveNetwork.NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(2, 0, feed, PassiveNetwork.NodeKind.JUNCTION), new PassiveNetwork.Reservoir(3, 0, model.flashTP(298.15, 101325, air, NOOP), PassiveNetwork.NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, List.of(line), new FlowControl.Passive()), new PassiveNetwork.Pipe(11, 1, 2, List.of(line), new FlowControl.Passive()))), model);
        var solver = new PassiveStepSolver(model);
        solver.solve(graph, .05, NOOP);
        var equations = solver.acceptedEquations(); double[] x = solver.acceptedPoint();
        assertTrue(graph.reservoirs().get(1).junction(), "node 1 is the junction");
        var layout = equations.layout[1]; int offset = equations.offsets[1], ratio = -1, total = -1; double decades = 0;
        for (int local = 0; local < layout.size(); local++) {
            int component = layout.ratioComponent(local); if (component < 0) continue;
            int at = offset + layout.amountVariable(component);
            double held = x[at] * layout.slotShare(x, offset, component, layout.ratioSlot(local)) / equations.clampFloors[at];
            if (held > 1e3 && Math.log10(held) > decades) { ratio = offset + local; total = at; decades = Math.log10(held); }
        }
        assertTrue(ratio >= 0, "the junction lays out a ratio whose slot is held far above its floor");
        double[] d = new double[x.length]; d[ratio] = -50;
        assertEquals(1, equations.maximumStep(x, d), "a junction's ratio bounds no step (its slot " + decades + " decades above its floor)");
        double[] trial = x.clone(); trial[ratio] -= 50;
        equations.project(x, trial);
        assertEquals(x[ratio], trial[ratio], 1e-2, "the trial takes its phases' split");
        d[total] = -99 * x[total];
        assertEquals(.01, equations.maximumStep(x, d), 1e-12, "the .99 rule on the junction's total still holds");
    }

    @Test void theTankKeepsItsCushionWhenAFeedOfCrudeArrivesInOneTenthOfASecond() {
        var graph = rig(1.7917e6, .00284); var start = graph.reservoirs().get(1).state();
        int nitrogen = model.components().indexOf("Nitrogen");
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; PassiveStepSolver.Result step;
        try { step = new PassiveStepSolver(model).solve(graph, .1, NOOP); }
        finally { SolverDiagnostics.ENABLED = false; }
        long passes = SolverDiagnostics.activeSetPasses.sum();
        var end = step.states().get(1);
        var drawn = step.pipeTransfers().get(1).forward(); double drawnGas = mass(drawn.phaseMoles()[2]);
        double nitrogenStart = graph.reservoirs().get(1).inventory().moles()[nitrogen], nitrogenEnd = step.inventories().get(1).moles()[nitrogen];
        double nitrogenOut = drawn.componentMoles()[nitrogen] - step.pipeTransfers().get(1).reverse().componentMoles()[nitrogen];
        System.out.printf(Locale.ROOT, "SLOT_RATIO_STEP 0.1 s: %d pass(es), gas %.6e -> %.6e kg, oil %.6e -> %.6e kg, gas drawn %.6e kg, %.3f K, %.3f Pa%n",
                passes, gas(start), gas(end), model.phaseMass(start, FluidThermodynamics.OIL), model.phaseMass(end, FluidThermodynamics.OIL), drawnGas, end.temperature(), end.pressure());
        assertEquals(1, passes, "accepted on its first pass");
        assertTrue(FluidThermodynamics.holdsPhase(end, FluidThermodynamics.GAS) && FluidThermodynamics.holdsPhase(end, FluidThermodynamics.OIL), "the tank keeps its gas and its oil");
        assertTrue(gas(end) >= .8 * gas(start), "the cushion stays: " + gas(end) + " of " + gas(start) + " kg");
        assertTrue(drawnGas > 0, "the port draws gas beside the pinned oil");
        assertEquals(nitrogenStart, nitrogenEnd + nitrogenOut, 1e-12 * nitrogenStart, "the cushion's nitrogen: what stays and what the port drew");
        assertEquals(0, ledger(graph, step, .1), 1e-12, "what arrives less what leaves is what the tank gained");
    }

    @Test void aSettledTankTakesItsTenthOfASecondWithItsGasAndOil() {
        var graph = rig(1791711.9, .7273 * .00390625);
        for (int k = 0; k < 256; k++) graph = advance(graph, new PassiveStepSolver(model).solve(graph, .00390625, NOOP));
        var step = new PassiveStepSolver(model).solve(graph, .1, NOOP);
        var end = step.states().get(1);
        System.out.printf(Locale.ROOT, "SLOT_RATIO_STEP settled 0.1 s: oil %.6e kg, gas %.6e kg, %.3f Pa%n", model.phaseMass(end, FluidThermodynamics.OIL), gas(end), end.pressure());
        assertTrue(FluidThermodynamics.holdsPhase(end, FluidThermodynamics.GAS) && FluidThermodynamics.holdsPhase(end, FluidThermodynamics.OIL), "the tank keeps its gas and its oil");
        assertEquals(0, ledger(graph, step, .1), 1e-12, "what arrives less what leaves is what the tank gained");
    }
}
