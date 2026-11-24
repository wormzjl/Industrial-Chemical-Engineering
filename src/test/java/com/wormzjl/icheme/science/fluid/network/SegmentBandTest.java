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
 * A port's segment is decided within the cap's saturation gap about the standing one (hold fix 5, 2026-11-24,
 * {@link StepEquations#segmentBand}, {@link PhaseDraw.Segment#beyond}). Bundled seed 941's pass-through tank held 2.84 g of
 * oil fed 0.7273 kg/s and drained by its bottom liquid port: at 3.9 ms steps the oil's capacity (0.72727 kg/s) lay between
 * the pinned segment's transported flow (0.72442) and the marginal one's (0.72809), so each decision moved the other: an
 * active-set cycle at every step at or above held/flow, and 1024 attempts reached 3.8 of 20 s.
 */
class SegmentBandTest {
    private static final Runnable NOOP = () -> {};
    private static final double T = 335.7483, FEED = 0.7273;
    private final FluidThermodynamics model = FluidTestSupport.networkModel();
    private final double[] mw = model.molecularWeights();

    /** Seed 941's feed's light end, {@code kilograms} of it: its generator's first six cuts on the network's, in order (a free-flowing oil at 336 K). */
    private double[] oil(double kilograms) {
        double[] stock = {19.545506600743117, 4.655347006601175, 41.40488104832892, 25.452083318467157, 87.0136728188674, 65.0152517295101, 95.9892141155866,
                650.0586395732178, 481.3998661782596, 460.2930672138752, 409.24785179670414, 340.1566761112646, 286.7894719859129, 240.57329200828815,
                236.7743616812158, 258.29252287834305, 116.00771336877891, 58.64176738955664, 31.790133325101948};
        var n = new double[mw.length]; double kg = 0;
        int cuts = 0;
        for (int k = 0; k < 6; k++) { int i = model.components().indexOf(String.format(Locale.ROOT, "crude_pc%02d", k + 1)); if (i < 0) break; cuts++; n[i] = stock[k]; kg += stock[k] * mw[i]; }
        assertTrue(cuts >= 6, "the network's crude cuts: " + cuts);
        for (int c = 0; c < n.length; c++) n[c] *= kilograms / kg;
        return n;
    }
    private double mass(double[] n) { double m = 0; for (int c = 0; c < n.length; c++) m += n[c] * mw[c]; return m; }

    /** Feed generator (z 1) -- 10 m of 0.01 m line -- tank (z 0, 0.0235 m3 of air holding {@code held} kg of oil), its bottom
     * liquid port -- 2 m of 0.05 m line -- a void 2 m below. */
    private PassiveNetwork rig(double feedPressure, double held) {
        var feed = model.flashTP(T, feedPressure, oil(1), NOOP);
        double volume = .0235; var n = oil(held); int nitrogen = model.components().indexOf("Nitrogen");
        n[nitrogen] = 101325 * volume / (FluidThermodynamics.R * T);
        var unit = model.flashTP(T, 101325, n, NOOP); double scale = volume / unit.volume();
        n[nitrogen] *= scale;
        var tank = model.flashTP(T, 101325, n, NOOP);
        var air = new double[mw.length]; air[nitrogen] = 1; var sink = model.flashTP(298.15, 101325, air, NOOP);
        var nodes = List.of(new PassiveNetwork.Reservoir(1, 1, feed, PassiveNetwork.NodeKind.GENERATOR), new PassiveNetwork.Reservoir(2, 0, tank),
                new PassiveNetwork.Reservoir(3, -2, sink, PassiveNetwork.NodeKind.VOID));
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
    private record Run(PassiveNetwork graph, double in, double out) {}
    /** Chained steps of {@code dt} over {@code seconds} on {@code solver}; asserts no step is held and the tank's ledger over them. */
    private Run steps(PassiveStepSolver solver, PassiveNetwork graph, double dt, double seconds) {
        int count = (int) Math.round(seconds / dt);
        double before = mass(graph.reservoirs().get(1).inventory().moles()), in = 0, out = 0;
        for (int step = 0; step < count; step++) {
            PassiveStepSolver.Result result;
            try { result = solver.solve(graph, dt, NOOP); }
            catch (SparseNewton.Nonconvergence failure) { fail("step " + step + " of " + dt + " s is held: " + failure.getMessage()); return null; }
            in += result.massFlows()[0] * dt; out += result.massFlows()[1] * dt;
            graph = advance(graph, result);
        }
        double after = mass(graph.reservoirs().get(1).inventory().moles());
        System.out.printf(Locale.ROOT, "SEGMENT_BAND dt %.6f s over %.3f s: in %.9e kg, out %.9e kg, held %.6e -> %.6e kg%n", dt, seconds, in, out, before, after);
        assertEquals(0, in - out - (after - before), 1e-9 * Math.max(in, 1e-6), "what leaves is what arrives less what the tank gained");
        return new Run(graph, in / seconds, out / seconds);
    }
    /** The feed pressure that passes {@link #FEED} kg/s into the tank, by bisection on one 0.1 s step. */
    private double feedPressure() {
        double a = 1.1e5, b = 5e6;
        for (int k = 0; k < 40; k++) { double m = (a + b) / 2; if (flow(m) < FEED) a = m; else b = m; }
        return (a + b) / 2;
    }
    private double flow(double pressure) { return new PassiveStepSolver(model).solve(rig(pressure, FEED * .1), .1, NOOP).massFlows()[0]; }

    /**
     * Seed 941's tank at 3.9 ms steps: fed 0.7273 kg/s, it settles holding its 2.84 g of oil with every step converged and
     * no active-set cycle, and over 1 s what leaves is what arrives less what it gained. Longer steps are not asserted: a step
     * longer than the oil's holdup over its flow pins the oil at its start holdup (the capacity counts no arrival within the
     * step), so the port draws the start holdup alone and the tank fills (hold fix 5's report).
     */
    @Test void aPassThroughTankAtItsOilsCapacityIsSolvedAtEveryStep() {
        double p = feedPressure(); double held = FEED * .00390625;
        System.out.printf(Locale.ROOT, "SEGMENT_BAND feed %.3f Pa, held %.6e kg%n", p, held);
        var fine = steps(new PassiveStepSolver(model), rig(p, held), .00390625, 1);
        assertEquals(FEED, fine.in(), 1e-3 * FEED, "the tank is fed its flow");
        assertEquals(fine.in(), fine.out(), .01 * FEED, "and passes it");
        var tank = fine.graph().reservoirs().get(1).state();
        double oil = tank.liquidSlotVolume() * PortStreams.phaseDensity(model, tank, FluidThermodynamics.OIL);
        System.out.printf(Locale.ROOT, "SEGMENT_BAND settled: oil %.6e kg (flow x step %.6e)%n", oil, held);
        assertEquals(held, oil, .05 * held, "it holds its flow over a step");
    }

    @Test void anUncappedPortDecidesAsBeforeOnBothSidesOfItsCapacity() {
        assertEquals(0, StepEquations.segmentBand(.7273, Double.POSITIVE_INFINITY), 0, "no cap, no band");
        assertEquals(0, StepEquations.segmentBand(.7273, 72.73), 0, "a cap a hundred times the flow: (y/cap)^8 rounds away");
        double c = .7272727430625693; double[] capacity = {.13414695955025766, c, 0};
        int[] order = {FluidThermodynamics.OIL, FluidThermodynamics.AQUEOUS, FluidThermodynamics.GAS};
        boolean[] held = {true, true, false};
        var pinned = PhaseDraw.Segment.decide(order, capacity, held, held, c * 2, true);
        var released = PhaseDraw.Segment.decide(order, capacity, held, held, c / 2, true);
        assertTrue(pinned.pins(FluidThermodynamics.OIL) && !released.pins(FluidThermodynamics.OIL));
        for (double flow : new double[]{c * (1 + 1e-12), c * (1 - 1e-12), c})
            for (var standing : new PhaseDraw.Segment[]{null, pinned, released}) {
                var before = PhaseDraw.Segment.decide(order, capacity, held, held, flow, true);
                var now = PhaseDraw.Segment.decide(order, capacity, held, held, flow, true, StepEquations.segmentBand(flow, Double.POSITIVE_INFINITY), standing);
                assertTrue(before.samePhases(now) && before.code() == now.code(), "flow " + flow + " standing " + standing);
            }
        assertTrue(PhaseDraw.Segment.decide(order, capacity, held, held, c * (1 + 1e-12), true).pins(FluidThermodynamics.OIL), "above: pinned");
        assertFalse(PhaseDraw.Segment.decide(order, capacity, held, held, c * (1 - 1e-12), true).pins(FluidThermodynamics.OIL), "under: released");
    }

    @Test void insideTheGapTheStandingSegmentIsKept() {
        // Seed 941's converged point: law flow 0.72809, transported 0.72442 under the pinned segment's cap.
        double y = .7280900, q = .724418727129574, c = .7272727430625693;
        double r8 = Math.pow(y / q, 8) - 1, cap = y / Math.pow(r8, 1. / 8);
        double band = StepEquations.segmentBand(y, cap);
        System.out.printf(Locale.ROOT, "SEGMENT_BAND 941: cap %.6f kg/s, band %.5e, c(1-g) %.6f, c(1+g) %.6f%n", cap, band, c * (1 - band), c * (1 + band));
        assertEquals(1 - q / y, band, 1e-9, "the gap at the cap the flow was transported under");
        double[] capacity = {.13414695955025766, c, 0}; int[] order = {FluidThermodynamics.OIL, FluidThermodynamics.AQUEOUS, FluidThermodynamics.GAS};
        boolean[] held = {true, true, false};
        var pinned = PhaseDraw.Segment.decide(order, capacity, held, held, c * 2, true);
        var released = PhaseDraw.Segment.decide(order, capacity, held, held, c / 2, true);
        assertTrue(PhaseDraw.Segment.decide(order, capacity, held, held, q, true, band, pinned).pins(FluidThermodynamics.OIL), "the pinned segment stands at 0.72442");
        assertFalse(PhaseDraw.Segment.decide(order, capacity, held, held, y, true, band, released).pins(FluidThermodynamics.OIL), "the released segment stands at 0.72809");
        assertFalse(PhaseDraw.Segment.decide(order, capacity, held, held, c * (1 - 1.01 * band), true, band, pinned).pins(FluidThermodynamics.OIL), "under the band: released");
        assertTrue(PhaseDraw.Segment.decide(order, capacity, held, held, c * (1 + 1.01 * band), true, band, released).pins(FluidThermodynamics.OIL), "above the band: pinned");
    }
}
