package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The reactions at their sites (batch 2026-11-16-solute-reaction-system, WP4r): what each site's last committed state
 * gives as its coefficients, the island's plan built from them, and the plan applied by the next interval's tag pass and
 * over a certificate's span. One island (1) of the refinery package on nitrogen and two crude cuts; its results are
 * solved here and booked by hand, so the coordinator dispatches nothing.
 */
class ReactionsTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc05", "crude_pc11"));
    private static final List<Reaction> RECORDS = CATALOG.reactions();
    private static final PipeResistance.Geometry LINE = new PipeResistance.Geometry(10, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final PipeResistance.Geometry PASSAGE = HeatSides.tubePassage(1, 6);
    /** The devices: a closed vessel and an exchanger's tube side; the graph's other nodes. */
    private static final long VESSEL = 1, SIDE = 2, SUPPLY = 100, DRAIN = 101;
    private final TagModel tags = MODEL.tagModel();
    private final int nitrogen = MODEL.components().indexOf("Nitrogen"), pc05 = MODEL.components().indexOf("crude_pc05"),
            pc11 = MODEL.components().indexOf("crude_pc11"), water = MODEL.componentCount() - 1;
    private final double[] mw = MODEL.molecularWeights();

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }
    private static void countFromHere() { SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true; }

    // ---------------- fixtures ----------------

    private static PhysicalFluidTopology.Position at(int x) { return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, 0); }
    private static PhysicalFluidTopology.Port port(int x, PhysicalFluidTopology.ConnectionRole role) {
        return new PhysicalFluidTopology.Port(at(x), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, role);
    }
    /** A constructed closed vessel: registered with its nozzle port. */
    private static WorldTopologyLedger.Registration vessel() {
        var device = PhysicalFluidTopology.Device.builder(VESSEL, at(10), TopologyCompiler.Kind.RESERVOIR, PhysicalFluidTopology.Direction.NORTH, LINE, new FlowControl.Passive())
                .ports(List.of(port(10, PhysicalFluidTopology.ConnectionRole.VESSEL))).build();
        var spec = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG);
        return new WorldTopologyLedger.Registration(device, new FluidDeviceSpec(1, 298.15, 101325, spec.composition()), 0);
    }
    /** An exchanger's tube side of the passage {@link #PASSAGE}. */
    private static WorldTopologyLedger.Registration side() {
        var device = PhysicalFluidTopology.Device.builder(SIDE, at(-20), TopologyCompiler.Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, PASSAGE, new FlowControl.Passive())
                .ports(List.of(port(-20, PhysicalFluidTopology.ConnectionRole.INLET), port(-18, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                .heat(new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, 450, 99)).build();
        return new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0);
    }

    /** 1 m3 at {@code t}: {@code liquid} m3 of crude (pc05 and pc11 at 3:1 by mass, 800 kg/m3), {@code free} m3 of water, the rest nitrogen at {@code p}. */
    private FluidThermodynamics.State crude(double t, double p, double liquid, double free) {
        var n = new double[mw.length];
        n[pc05] = liquid * 600 / mw[pc05]; n[pc11] = liquid * 200 / mw[pc11]; n[water] = free * 990 / mw[water];
        n[nitrogen] = p * Math.max(.05, 1 - liquid - free) / (FluidThermodynamics.R * t);
        return unit(t, p, n);
    }
    /** 1 m3 at {@code t}: {@code liquid} m3 of the heavy cut alone (900 kg/m3), the rest nitrogen at {@code p}. */
    private FluidThermodynamics.State residue(double t, double p, double liquid) {
        var n = new double[mw.length];
        n[pc11] = liquid * 900 / mw[pc11];
        n[nitrogen] = p * (1 - liquid) / (FluidThermodynamics.R * t);
        return unit(t, p, n);
    }
    private static FluidThermodynamics.State unit(double t, double p, double[] n) {
        var once = MODEL.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return MODEL.flashTP(t, p, n, NOOP);
    }
    private int tag(String id) {
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    private static int record(String id) {
        for (int r = 0; r < RECORDS.size(); r++) if (RECORDS.get(r).id().equals(id)) return r;
        throw new AssertionError(id);
    }
    private static Reaction.FirstOrder law(String id) { return (Reaction.FirstOrder) RECORDS.get(record(id)).law(); }
    /** {@code state}'s moles at their default tags with {@code amounts} (tag id, carrier, kg) set. */
    private TagSet stock(FluidThermodynamics.State state, Object... amounts) {
        var kg = tags.defaults(new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()).kg();
        for (int k = 0; k < amounts.length; k += 3) kg[tag((String) amounts[k])][(Integer) amounts[k + 1]] = (Double) amounts[k + 2];
        return TagSet.of(kg, mw.length);
    }
    private static PassiveNetwork.Reservoir node(long id, FluidThermodynamics.State state, NodeKind kind, TagSet held) {
        var plain = new PassiveNetwork.Reservoir(id, 0, state, kind);
        return held == null ? plain : new PassiveNetwork.Reservoir(id, 0, state, kind, plain.inventory().withTags(held));
    }
    private static PassiveIntervalSolver.Result solve(PassiveNetwork graph, double seconds, TagPlan plan) {
        var settings = PassiveIntervalSolver.Settings.defaults();
        return new PassiveIntervalSolver(MODEL).solve(graph, seconds, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), plan);
    }
    /** A synthesized result of 5 s on {@code graph} with {@code transfers}. */
    private static PassiveIntervalSolver.Result result(PassiveNetwork graph, List<PipeTransfer> transfers) {
        int pipes = graph.pipes().size();
        return new PassiveIntervalSolver.Result(graph, 5, new double[pipes], 1, 0, 0, List.of(), Map.of(), Collections.nCopies(pipes, FlowControl.Mode.PASSIVE), new double[pipes], new double[pipes], transfers);
    }
    private static double booked(PassiveIntervalSolver.Result result, long node, int direction, int t) {
        double sum = 0;
        for (var b : result.tagBoundaries()) if (b.nodeId() == node && b.direction() == direction) sum += b.kg().total(t);
        return sum;
    }
    private static TagSet held(PassiveNetwork graph, long id) {
        for (var n : graph.reservoirs()) if (n.id() == id) return n.inventory().tags();
        throw new AssertionError(id);
    }

    /** The world: the ledger with {@code registrations} in island 1, the coordinator holding it, and the reactions. */
    private static final class Rig {
        final long[] epoch = {0};
        final IslandCoordinator coordinator;
        final WorldTopologyLedger ledger;
        final Map<Long, WorldTopologyLedger.Registration> active = new LinkedHashMap<>();
        Reactions reactions;

        Rig(Collection<WorldTopologyLedger.Registration> registrations, PassiveNetwork graph) { this(registrations, graph, MODEL); }

        Rig(Collection<WorldTopologyLedger.Registration> registrations, PassiveNetwork graph, FluidThermodynamics model) {
            coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers() { return 0; }
                public long nextRequestId() { return 1; }
                public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) { throw new AssertionError("nothing dispatches here"); }
                public void cancel(long request) { throw new AssertionError("nothing dispatches here"); }
            }, changed -> {}, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()).withTime(SimulationTime.of(1)), () -> epoch[0]);
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            for (var r : registrations) active.put(r.device().id(), r);
            ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            coordinator.register(new IslandCoordinator.Snapshot(1, 0, graph, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
            reactions = reload();
        }

        /** The reactions as a load builds them: on the same world, with nothing in memory. */
        Reactions reload() { return new Reactions(ledger, id -> active.containsKey(id) ? 1L : null, coordinator, RECORDS); }

        /** Island 1 commits a span of 100 online ticks ending now with {@code result}, and the cadence runs. */
        void book(PassiveIntervalSolver.Result result) {
            epoch[0] += 100;
            reactions.booked(1, epoch[0] - 100, epoch[0], result);
            reactions.cadence();
        }

        TagPlan plan() { return reactions.plan(1); }
    }

    // ---------------- the cases ----------------

    // 1. An island without tags: the empty plan, and its results bit for bit those without the reactions.
    @Test void anIslandWithoutTagsHasTheEmptyPlanAndSolvesBitForBit() {
        var gas = MODEL.initialNitrogenCharge(1, 650, 3e5, NOOP);
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, gas), new PassiveNetwork.Reservoir(SUPPLY, 0, MODEL.initialNitrogenCharge(1, 650, 2e5, NOOP))),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, LINE)));
        var rig = new Rig(List.of(vessel()), graph);
        countFromHere();
        var first = solve(graph, 5, TagPlan.EMPTY);
        rig.book(first);
        assertSame(TagPlan.EMPTY, rig.plan(), "no tag held: the empty plan itself");
        assertEquals(1, SolverDiagnostics.reactionEvaluations.sum(), "one site evaluated");
        assertEquals(0, SolverDiagnostics.reactionRates.sum(), "an island without tags costs one test and no rate");
        var with = solve(first.graph(), 5, rig.plan());
        var without = new PassiveIntervalSolver(MODEL).solve(first.graph(), 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        for (int n = 0; n < with.graph().reservoirs().size(); n++) {
            var a = with.graph().reservoirs().get(n).inventory(); var b = without.graph().reservoirs().get(n).inventory();
            assertArrayEquals(a.moles(), b.moles(), "node " + n + ": moles bit for bit");
            assertEquals(a.internalEnergy(), b.internalEnergy(), "node " + n + ": energy bit for bit");
            assertNull(a.tags()); assertNull(b.tags());
        }
        assertArrayEquals(without.averageMassFlows(), with.averageMassFlows());
    }

    // 2. A vessel of salted crude below 393 K: no first-order term and no exp evaluated.
    @Test void aSaltedCrudeBelowTheWindowGetsNoTermAndNoRate() {
        var state = crude(380, 3e5, .5, 0);
        var graph = new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, stock(state, "hydrolysable_chloride", pc11, 1e-3, "salt", pc11, 2e-3))), List.of());
        var rig = new Rig(List.of(vessel()), graph);
        countFromHere();
        rig.book(solve(graph, 5, TagPlan.EMPTY));
        assertEquals(1, SolverDiagnostics.reactionEvaluations.sum());
        assertEquals(0, SolverDiagnostics.reactionRates.sum(), "the temperature is compared before any exp");
        assertEquals(List.of(), rig.plan().node(VESSEL), "380 K is below hydrolysis (393 K) and the coking records (613 K)");
        // The at-once caustic record has no temperature window: it is listed (and with no caustic held it settles nothing).
        assertEquals(List.of(record("caustic_on_oil")), rig.plan().atOnce(VESSEL));
    }

    // 3. The same vessel at 613 K at steady through-flow: kτ / (1 + kτ) of the feed's chloride converts; chlorine exact.
    @Test void aHotVesselAtSteadyThroughFlowConvertsKTauOverOnePlusKTau() {
        double t = 613, dt = 20;
        var feed = crude(t, 31e5, .6, 0);
        var supply = node(SUPPLY, feed, NodeKind.GENERATOR, stock(feed, "hydrolysable_chloride", pc11, 1e-3, "acid_chloride", pc05, 0.0, "salt", pc11, 0.0));
        var held = crude(t, 30e5, .6, 0);
        var graph = new PassiveNetwork(List.of(supply, node(VESSEL, held, NodeKind.RESERVOIR, stock(held, "hydrolysable_chloride", pc11, 0.0, "acid_chloride", pc05, 0.0)),
                new PassiveNetwork.Reservoir(DRAIN, 0, crude(t, 29e5, .6, 0), NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(10, 0, 1, LINE), new PassiveNetwork.Pipe(11, 1, 2, LINE)));
        var rig = new Rig(List.of(vessel()), graph);
        int hydrolysable = tag("hydrolysable_chloride"), acid = tag("acid_chloride"), salt = tag("salt");
        int[] chlorine = {hydrolysable, acid, salt};
        countFromHere();
        double converted = Double.NaN, previous = Double.NaN, tau = Double.NaN, k = Double.NaN;
        int intervals = 0;
        for (; intervals < 400; intervals++) {
            var plan = rig.plan();
            var solved = solve(graph, dt, plan);
            // Chlorine exact over the interval: start + entered = end + left, over its three tags.
            double start = 0, end = 0, entered = 0, left = 0;
            for (int c : chlorine) {
                start += held(graph, VESSEL).total(c); end += held(solved.graph(), VESSEL).total(c);
                entered += booked(solved, SUPPLY, 1, c); left += booked(solved, DRAIN, -1, c);
            }
            assertEquals(start + entered, end + left, 1e-12 * Math.max(start + entered, end + left), "interval " + intervals + ": chlorine exact");
            graph = solved.graph();
            rig.book(solved);
            if (!plan.empty()) {
                converted = 1 - booked(solved, DRAIN, -1, hydrolysable) / booked(solved, SUPPLY, 1, hydrolysable);
                k = plan.node(VESSEL).getFirst().coefficient();
                // The tag pass's residence time on the carrier: the cut held over the cut leaving per second.
                double carried = 0;
                for (var p : solved.pipeTransfers()) if (p.pipeId() == 11) for (int phase = 0; phase < 3; phase++) carried += (p.forward().phaseMoles()[phase][pc11] - p.reverse().phaseMoles()[phase][pc11]);
                tau = graph.reservoirs().get(1).inventory().moles()[pc11] / (carried / dt);
                if (intervals > 10 && Math.abs(converted - previous) < 1e-7) break;
                previous = converted;
            }
        }
        assertEquals(record("chloride_hydrolysis"), rig.plan().node(VESSEL).getFirst().reaction());
        assertEquals(law("chloride_hydrolysis").k(graph.reservoirs().get(1).state().temperature()), k, .01 * k, "the stored k(T) of the vessel's state");
        double expected = k * tau / (1 + k * tau);
        String counters = "site evaluations " + SolverDiagnostics.reactionEvaluations.sum() + ", plans built " + SolverDiagnostics.reactionPlans.sum()
                + ", tag factorizations " + SolverDiagnostics.tagFactorizations.sum() + " over " + (intervals + 1) + " intervals";
        System.out.println("WP4R_STEADY k " + k + " 1/s, tau " + tau + " s, converted " + converted + ", k tau / (1 + k tau) " + expected + "; " + counters);
        assertEquals(expected, converted, .01 * expected, "k " + k + ", tau " + tau);
        assertTrue(held(graph, VESSEL).total(acid) > 0, "acid_chloride appears");
    }

    // 4. A heat side: X from its passage and the oil liquid's volume flow, against the hand value; a gas-only side none.
    @Test void aHeatSidesShareIsOneMinusExpOfKBarTauAndAGasSideHasNone() {
        double tin = 600, tout = 640;
        var hot = crude(tout, 30e5, .6, 0); var cold = crude(tin, 30e5, .6, 0);
        // The passage's volume: length x bore area x channels (PipeResistance.Geometry.area holds the channels).
        double volume = PASSAGE.length() * PASSAGE.area();
        double rhoIn = density(cold), rhoOut = density(hot);
        // 5 s moving the oil liquid at a residence time of about 20 s at the inlet.
        double mass = rhoIn * volume / 20 * 5;
        var oil = new double[3][mw.length];
        oil[0][pc05] = .75 * mass / mw[pc05]; oil[0][pc11] = .25 * mass / mw[pc11];
        var transfer = new PipeTransfer(PhysicalFluidTopology.sideIdentity(SIDE), new PipeTransfer.Stream(mass, oil, new double[3]), new PipeTransfer.Stream(0, new double[3][mw.length], new double[3]));
        var graph = new PassiveNetwork(List.of(node(SUPPLY, cold, NodeKind.GENERATOR, stock(cold, "hydrolysable_chloride", pc11, 1e-3)), new PassiveNetwork.Reservoir(DRAIN, 0, hot, NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, PASSAGE)));
        var rig = new Rig(List.of(side()), graph);
        rig.book(result(graph, List.of(transfer)));
        double tau = volume / ((mass / rhoIn + mass / rhoOut) / 2 / 5);
        double kBar = law("chloride_hydrolysis").k(tin, (tin + tout) / 2, tout), x = 1 - Math.exp(-kBar * tau);
        var terms = rig.plan().pipe(PhysicalFluidTopology.sideIdentity(SIDE));
        assertEquals(1, terms.size(), "hydrolysis alone serves a heat side among the first-order records: " + terms);
        double got = terms.getFirst().coefficient();
        String message = "hand: V " + volume + " m3, tau " + tau + " s, k " + kBar + " 1/s, X " + x + "; Reactions: X " + got;
        System.out.println("WP4R_SIDE " + message);
        assertEquals(x, got, .01 * x, message);
        assertEquals(List.of(), rig.plan().atOnce(SUPPLY)); assertTrue(rig.plan().atOnceIds().isEmpty(), "a heat side lists no at-once record");

        // Gas at both ends: no oil liquid, no term, though the island holds the chloride in a vessel.
        var gasIn = MODEL.initialNitrogenCharge(1, tin, 3e5, NOOP); var gasOut = MODEL.initialNitrogenCharge(1, tout, 3e5, NOOP);
        var cool = crude(330, 3e5, .5, 0);
        var gas = new double[3][mw.length]; gas[2][nitrogen] = 10;
        var gasGraph = new PassiveNetwork(List.of(node(VESSEL, cool, NodeKind.RESERVOIR, stock(cool, "hydrolysable_chloride", pc11, 1e-3)),
                new PassiveNetwork.Reservoir(SUPPLY, 0, gasIn, NodeKind.GENERATOR), new PassiveNetwork.Reservoir(DRAIN, 0, gasOut, NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 1, 2, PASSAGE)));
        var gasRig = new Rig(List.of(side(), vessel()), gasGraph);
        gasRig.book(result(gasGraph, List.of(new PipeTransfer(PhysicalFluidTopology.sideIdentity(SIDE), new PipeTransfer.Stream(10 * mw[nitrogen], gas, new double[3]),
                new PipeTransfer.Stream(0, new double[3][mw.length], new double[3])))));
        assertEquals(List.of(), gasRig.plan().pipe(PhysicalFluidTopology.sideIdentity(SIDE)), "gas only: no term");
    }
    private double density(FluidThermodynamics.State state) {
        var moles = FluidThermodynamics.phaseMoles(state, FluidThermodynamics.OIL);
        double kg = 0;
        for (int c = 0; c < moles.length; c++) kg += moles[c] * mw[c];
        return kg / FluidThermodynamics.phaseVolume(state, FluidThermodynamics.OIL);
    }

    // 5. Caustic held with the chloride: the at-once record leaves only the excess of one reactant.
    @Test void causticAtOnceLeavesOnlyTheExcessOfOneReactant() {
        double ratio = RECORDS.get(record("caustic_on_oil")).uses().get(1).ratio();
        int hydrolysable = tag("hydrolysable_chloride"), caustic = tag("caustic");
        var state = crude(330, 3e5, .5, 0);
        for (double[] amounts : new double[][]{{1e-3, 2e-3}, {3e-3, 1e-3}}) {
            var graph = new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, stock(state, "hydrolysable_chloride", pc11, amounts[0], "caustic", pc11, amounts[1]))), List.of());
            var rig = new Rig(List.of(vessel()), graph);
            var first = solve(graph, 5, rig.plan());
            assertEquals(amounts[0], held(first.graph(), VESSEL).total(hydrolysable), 1e-15, "the empty plan before the first pass");
            rig.book(first);
            assertEquals(List.of(record("caustic_on_oil")), rig.plan().atOnce(VESSEL), "oil liquid: caustic on oil; no free water: not caustic in water");
            var end = held(solve(first.graph(), 5, rig.plan()).graph(), VESSEL);
            double reacted = Math.min(amounts[0], amounts[1] / ratio);
            assertEquals(amounts[0] - reacted, end.total(hydrolysable), 1e-15, "chloride left");
            assertEquals(amounts[1] - reacted * ratio, end.total(caustic), 1e-15, "caustic left");
            assertTrue(end.total(hydrolysable) == 0 || end.total(caustic) == 0, "only the excess of one reactant");
        }
    }

    // 6. A closed vessel of the heavy residue at 673.15 K: the first coke_fines between 30 and 50 process minutes.
    @Test void aClosedHeavyResidueAt400CMakesItsFirstCokeWithinThirtyToFiftyMinutes() {
        double t = 673.15, dt = 30;
        var state = residue(t, 10e5, .6);
        double oil = new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()[pc11] * mw[pc11];
        int coke = tag("coke_fines"), cores = tag("asphaltene_cores");
        var graph = new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR,
                stock(state, "resins", pc11, .2210 * oil, "asphaltenes", pc11, .2545 * oil, "asphaltene_cores", pc11, 0.0, "coke_fines", pc11, 0.0))), List.of());
        var rig = new Rig(List.of(vessel()), graph);
        double first = -1;
        for (int interval = 1; interval <= 120 && first < 0; interval++) {
            var solved = solve(graph, dt, rig.plan());
            graph = solved.graph();
            rig.book(solved);
            if (held(graph, VESSEL).total(coke) > 0) first = interval * dt / 60;
        }
        var end = held(graph, VESSEL);
        System.out.println("WP4R_BATCH first coke after " + first + " process minutes; cores " + end.total(cores) / oil + ", coke " + end.total(coke) / oil + " kg/kg");
        assertTrue(first >= 30 && first <= 50, "first coke after " + first + " min");
        // The residue holds no hydrolysable chloride: the coking records alone.
        assertEquals(new TreeSet<>(List.of(record("asphaltene_reaction"), record("resin_reaction"))),
                new TreeSet<>(rig.plan().node(VESSEL).stream().map(TagPlan.Term::reaction).toList()), "the first-order records of the residue at 673 K");
        assertTrue(rig.plan().atOnce(VESSEL).contains(record("core_coking")));
    }

    // 6b (WP4c, test 5). The same vessel past its first coke: the fines become a population at the next interval's start, and
    // from then its coke mass rises; the coke carries no heat since T2 (core_coking r3, X4), so the vessel keeps its temperature.
    @Test void theResiduesFirstCokeBecomesASolidAndTheVesselKeepsItsTemperature() {
        double t = 673.15, dt = 30, heat = 0;
        var state = residue(t, 10e5, .6);
        double oil = new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()[pc11] * mw[pc11];
        int coke = tag("coke_fines");
        var graph = new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR,
                stock(state, "resins", pc11, .2210 * oil, "asphaltenes", pc11, .2545 * oil, "asphaltene_cores", pc11, 0.0, "coke_fines", pc11, 0.0))), List.of());
        var rig = new Rig(List.of(vessel()), graph);
        int first = -1;
        for (int interval = 1; interval <= 120 && first < 0; interval++) {
            var solved = solve(graph, dt, rig.plan());
            graph = solved.graph(); rig.book(solved);
            if (held(graph, VESSEL).total(coke) > 0) first = interval;
        }
        assertTrue(first > 0, "no coke within an hour");
        double fines = held(graph, VESSEL).total(coke);
        assertTrue(vesselNode(graph).inventory().solids().empty(), "the fines are a tag until the next start");
        // The next interval's start: the fines (above the flag) become the 50 um population.
        var solved = solve(graph, dt, rig.plan());
        graph = solved.graph(); rig.book(solved);
        var node = vesselNode(graph);
        assertEquals(1, node.inventory().solids().populations().size());
        assertEquals("icheme:coke", node.inventory().solids().populations().getFirst().material().id());
        assertTrue(node.inventory().solids().massKg() >= fines * (1 - 1e-12), "the population holds at least the first fines");
        // Ten process minutes on: the coke rises; the vessel's drop is the coke made over them times the heat (none) over C.
        double t0 = node.state().temperature(), m0 = node.inventory().solids().massKg();
        var n = node.inventory().moles(); var solids = node.inventory().solids(); double p = node.state().pressure();
        double c = MODEL.flashTP(t0 + .5, p, n, NOOP).withSolids(solids).internalEnergy() - MODEL.flashTP(t0 - .5, p, n, NOOP).withSolids(solids).internalEnergy();
        double fines0 = held(graph, VESSEL).total(coke);
        for (int interval = 0; interval < 20; interval++) {
            solved = solve(graph, dt, rig.plan());
            graph = solved.graph(); rig.book(solved);
        }
        node = vesselNode(graph);
        double t1 = node.state().temperature(), m1 = node.inventory().solids().massKg();
        // The coke made over the ten minutes: the population's gain, less the fines that were a tag at the window's start, plus those left as a tag at its end.
        double made = m1 - m0 - fines0 + held(graph, VESSEL).total(coke), expected = made * heat / c;
        System.out.printf(Locale.ROOT, "WP4C_RUN first coke after %.1f min (%.4e kg); population %.4f kg at its start, %.4f kg ten minutes on; made %.4f kg; drop %.5f K, stated heat over C %.5f K (C %.4e J/K)%n",
                first * dt / 60, fines, m0, m1, made, t0 - t1, expected, c);
        assertTrue(m1 > m0, "the coke mass rises");
        // What is left is the closure at the wall when the coke takes the place of its oil: 3.1e-5 K for 19.7 kg (5.5 K at 0.5 MJ/kg before T2).
        assertEquals(expected, t0 - t1, 1e-4, "no coking heat: the vessel keeps its temperature");
    }
    private static PassiveNetwork.Reservoir vesselNode(PassiveNetwork graph) {
        for (var r : graph.reservoirs()) if (r.id() == VESSEL) return r;
        throw new AssertionError(VESSEL);
    }

    // 7. A coefficient that moves by less than 1 % keeps the plan's instance; one that moves by more replaces it.
    @Test void aMoveUnderOnePercentKeepsThePlanAndOneOverReplacesIt() {
        double t = 500;
        var rig = new Rig(List.of(vessel()), closed(t));
        rig.book(result(closed(t), List.of()));
        var plan = rig.plan();
        double k = plan.node(VESSEL).getFirst().coefficient();
        // dk / k = E dT / T²: 0.3 K is 0.62 %, 1.5 K 3.1 %.
        rig.book(result(closed(t + .3), List.of()));
        assertSame(plan, rig.plan(), "a move of " + 100 * (law("chloride_hydrolysis").k(t + .3) / k - 1) + " % keeps the instance");
        rig.book(result(closed(t + 1.5), List.of()));
        assertNotSame(plan, rig.plan());
        double stored = rig.plan().node(VESSEL).getFirst().coefficient(), state = rig.reactions == null ? 0 : closed(t + 1.5).reservoirs().getFirst().state().temperature();
        assertEquals(law("chloride_hydrolysis").k(state), stored, 1e-12 * k, "the new k stored");
    }
    private PassiveNetwork closed(double t) {
        var state = crude(t, 30e5, .5, 0);
        return new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, stock(state, "hydrolysable_chloride", pc11, 1e-3, "acid_chloride", pc05, 0.0))), List.of());
    }

    // 8. A certified island: the span's tags are the one-step value with the plan; a changed plan ends the span.
    @Test void aSpanAppliesItsPlanInOneStepAndAChangedPlanEndsIt() {
        double t = 613.15;
        var after = closed(t);
        var rest = solve(after, 5, TagPlan.EMPTY);
        int hydrolysable = tag("hydrolysable_chloride");
        double k = law("chloride_hydrolysis").k(t);
        var plan = TagPlan.of(RECORDS, Map.of(VESSEL, List.of(new TagPlan.Term(record("chloride_hydrolysis"), k))), Map.of(), Map.of());
        var issued = IslandCertificate.issue(new IslandCertificate.Summary(new IslandCertificate.Interval(0, 100, after, rest), MODEL, plan), CertificatePolicy.defaults());
        assertNotNull(issued.certificate(), issued.refusal());
        var certificate = issued.certificate();
        long tick = certificate.baseTick() + 2000;
        double seconds = MODEL.time().seconds(2000);
        var span = held(certificate.graphAt(tick), VESSEL);
        double start = held(rest.graph(), VESSEL).total(hydrolysable);
        // A resting span runs in n = ceil(k t / 0.1) equal parts (WP4r-2; one implicit step over the whole span in WP4r).
        int n = (int) Math.ceil(k * seconds / IslandCertificate.PART_SHARE);
        var part = solve(rest.graph(), seconds / n, TagPlan.EMPTY);
        var graph = rest.graph();
        for (int i = 0; i < n; i++) graph = TagTransport.apply(tags, graph, part, plan).graph();
        assertEquals(start * Math.pow(1 + k * seconds / n, -n), span.total(hydrolysable), 1e-12 * start, n + " implicit steps over the span's " + seconds + " s, though the map is the identity");
        assertEquals(held(graph, VESSEL).total(hydrolysable), span.total(hydrolysable), 1e-12 * start, "the value of " + n + " passes of a solve over a part");

        // On the coordinator: a certified island whose plan changes wakes at the next decision point and goes on with the new one.
        var islands = new CertifyingRig.Islands() {};
        var rig = new CertifyingRig(CertificatePolicy.defaults(), islands.model, 0);
        TagPlan[] current = {TagPlan.EMPTY};
        var handed = new ArrayList<TagPlan>();
        rig.coordinator.tagPlans(island -> { handed.add(current[0]); return current[0]; });
        rig.register(1, islands.closedPair(1, 0));
        assertTrue(rig.certifiedAt(1, 40_000) > 0, "the closed pair certifies: " + rig.coordinator.certificationRefusal(1));
        var moved = TagPlan.of(RECORDS, Map.of(1L, List.of(new TagPlan.Term(record("chloride_hydrolysis"), .01))), Map.of(), Map.of());
        current[0] = moved;
        rig.tick();
        assertTrue(rig.stored(1).certificate().isPresent(), "a changed plan alone is not told: the certificate stands until the coordinator hears of it");
        rig.coordinator.plansMoved(1);
        handed.clear();
        rig.tick();
        assertTrue(rig.stored(1).certificate().isEmpty(), "the span ends at the next decision point");
        assertTrue(rig.certifiedAt(1, 40_000) > 0, rig.coordinator.certificationRefusal(1));
        assertFalse(handed.isEmpty());
        for (var p : handed) assertSame(moved, p, "every command after the wake carries the new plan");
    }

    // 9. After a reload the plan is empty until the first pass, then equal to the one before.
    @Test void aReloadedWorldHasTheEmptyPlanUntilItsFirstPass() {
        var graph = closed(613);
        var rig = new Rig(List.of(vessel()), graph);
        var solved = solve(graph, 5, TagPlan.EMPTY);
        rig.book(solved);
        var before = rig.plan();
        assertFalse(before.empty());
        rig.reactions = rig.reload();
        assertSame(TagPlan.EMPTY, rig.plan(), "coefficients are state: nothing saved");
        rig.book(solved);
        assertEquals(before, rig.plan(), "the first pass gives the plan again");
        assertNotSame(before, rig.plan());
    }

    // WP4d-4: a vessel holding the salt's solid on an island that lists neither gas names both, so it can give them back.
    @Test void aStockHoldingTheSaltsSolidNamesBothItsGases() {
        assertFalse(MODEL.compounds().contains("HydrogenChloride")); assertFalse(MODEL.compounds().contains("Ammonia"));
        var solid = new com.wormzjl.icheme.science.fluid.state.SolidInventory(List.of(new com.wormzjl.icheme.science.fluid.state.SolidInventory.Population(
                MODEL.solids.require("icheme:ammonium_chloride"), com.wormzjl.icheme.science.fluid.state.ParticleSize.micrometres("50"), 1e-3)));
        var state = crude(313.15, 3e5, .3, 0).withSolids(solid);
        var plain = new PassiveNetwork.Reservoir(VESSEL, 0, state);
        var node = new PassiveNetwork.Reservoir(VESSEL, 0, state, NodeKind.RESERVOIR, plain.inventory().with(plain.inventory().moles(), plain.inventory().internalEnergy(), solid));
        var listed = IslandSets.held(new PassiveNetwork(List.of(node), List.of()), MODEL, Map.of());
        assertTrue(listed.contains("HydrogenChloride") && listed.contains("Ammonia"), "both volatiles: " + listed);
        var without = IslandSets.held(new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, crude(313.15, 3e5, .3, 0))), List.of()), MODEL, Map.of());
        assertFalse(without.contains("HydrogenChloride") || without.contains("Ammonia"), "no solid, no gases");
    }

    // WPK-2: a stock holding a compound's account, a debt too, names the compound, so the island carries what it settles into.
    @Test void aStockHoldingAnAccountNamesItsCompound() {
        assertFalse(MODEL.compounds().contains("Oxygen")); assertFalse(MODEL.compounds().contains("CarbonDioxide"));
        var state = crude(313.15, 3e5, .3, .3);
        var axis = MODEL.tagModel(); var kg = axis.defaults(new PassiveNetwork.Reservoir(VESSEL, 0, state).inventory().moles()).kg();
        int o2 = -1, co2 = -1;
        for (int t = 0; t < axis.tagCount(); t++) { if (axis.tags().get(t).id().equals("oxygen_account")) o2 = t; if (axis.tags().get(t).id().equals("carbon_dioxide_account")) co2 = t; }
        kg[o2][water] = -1e-3; kg[co2][water] = 2e-3;
        var listed = IslandSets.held(new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, axis.set(kg))), List.of()), MODEL, Map.of());
        assertTrue(listed.contains("Oxygen") && listed.contains("CarbonDioxide"), "a debt and a gift both name their compounds: " + listed);
        assertFalse(IslandSets.held(new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, null)), List.of()), MODEL, Map.of()).contains("Oxygen"), "no account, no compound");
    }

    // 11. WP4b-2 step 4: a vessel holding acid chloride on an island that does not list hydrogen chloride grows it, once.
    @Test void anIslandHoldingIonsOfACompoundItLacksGrowsItOnce() {
        assertFalse(MODEL.compounds().contains("HydrogenChloride"));
        var state = crude(313.15, 3e5, .3, .3);
        var graph = new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, stock(state, "acid_chloride", water, 1e-3))), List.of());
        var listed = IslandSets.held(graph, MODEL, Map.of());
        assertTrue(listed.contains("HydrogenChloride"), "the recompiled list holds the compound: " + listed);
        assertFalse(IslandSets.held(new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, null)), List.of()), MODEL, Map.of()).contains("HydrogenChloride"), "no ions, no compound");
        var rig = new Rig(List.of(vessel()), graph);
        var edits = new ArrayList<WorldTopologyLedger.Edit>();
        rig.book(result(graph, List.of()));
        rig.reactions.grow(edits::addAll);
        assertEquals(1, edits.size(), "one edit: " + edits);
        assertEquals(VESSEL, edits.getFirst().id());
        assertEquals(vessel().revision() + 1, edits.getFirst().replacement().revision(), "the vessel at its next revision");
        // The next cadences ask nothing more of the same island.
        rig.book(result(graph, List.of()));
        rig.book(result(graph, List.of()));
        rig.reactions.grow(edits::addAll);
        assertEquals(1, edits.size(), "once per island and record");
    }

    // ---------------- the salt term at a dry heat side (WP4d-2) ----------------

    private static final FluidThermodynamics SALT = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "HydrogenChloride", "Ammonia"));
    private static final FluidThermodynamics ACID_ONLY = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "HydrogenChloride"));
    /** 1 m3 at {@code t} and {@code p}: 50 ppm of the acid (where listed), 100 ppm of the base (where listed), {@code free} m3 of water, the rest nitrogen. */
    private static FluidThermodynamics.State saltGas(FluidThermodynamics model, double t, double p, double free) {
        var names = model.components(); var w = model.molecularWeights(); var n = new double[w.length]; double total = p / (FluidThermodynamics.R * t);
        int h = names.indexOf("HydrogenChloride"), a = names.indexOf("Ammonia");
        if (h >= 0) n[h] = 5e-5 * total;
        if (a >= 0) n[a] = 1e-4 * total;
        n[w.length - 1] = free * 990 / w[w.length - 1];
        n[names.indexOf("Nitrogen")] = total * (1 - 1.5e-4);
        var once = model.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return model.flashTP(t, p, n, NOOP);
    }
    /** A gas side from a supply at 400 K to a drain at {@code cold} K, both at 1.5 bar, the drain {@code free} m3 of water. */
    private static PassiveNetwork saltSide(FluidThermodynamics model, double cold, double free) {
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(SUPPLY, 0, saltGas(model, 400, 1.5e5, 0), NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(DRAIN, 0, saltGas(model, cold, 1.5e5, free), NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, PASSAGE)));
    }

    @Test void aDryHeatSideGetsTheSaltTermOfItsColderEnd() {
        long pipe = PhysicalFluidTopology.sideIdentity(SIDE); int r = record("ammonium_chloride");
        var law = (Reaction.Equilibrium) RECORDS.get(r).law();
        var graph = saltSide(SALT, 393.15, 0);
        var rig = new Rig(List.of(side()), graph, SALT);
        countFromHere();
        rig.book(result(graph, List.of()));
        var salts = rig.plan().salts(pipe);
        assertEquals(1, salts.size(), "one salt term: " + rig.plan());
        assertEquals(r, salts.getFirst().reaction());
        assertEquals(3.0272e-9, salts.getFirst().constant(), 1e-4 * 3.0272e-9, "K at the colder end");
        assertEquals(law.constant(393.15), salts.getFirst().constant(), 1e-12 * law.constant(393.15));
        assertEquals(1.5, salts.getFirst().pressureBar(), 1e-12, "its pressure in bar");
        assertEquals(List.of(), rig.plan().pipe(pipe), "no first-order term on a gas side");
        long rates = SolverDiagnostics.reactionRates.sum();
        assertEquals(1, rates, "one constant evaluated");

        // The cold end moved by 0.05 K keeps the plan (0.66 %); by 0.2 K it gets a new one (2.7 %).
        var plan = rig.plan();
        rig.book(result(saltSide(SALT, 393.20, 0), List.of()));
        assertSame(plan, rig.plan(), "0.05 K keeps the plan");
        rig.book(result(saltSide(SALT, 393.35, 0), List.of()));
        assertNotSame(plan, rig.plan(), "0.2 K replaces it");
        assertEquals(law.constant(393.35), rig.plan().salts(pipe).getFirst().constant(), 1e-12 * law.constant(393.35));
    }

    @Test void aWetColdEndOrAnIslandWithoutTheBaseHasNoSaltTerm() {
        long pipe = PhysicalFluidTopology.sideIdentity(SIDE);
        var wet = saltSide(SALT, 330, .2);
        assertTrue(FluidThermodynamics.holdsPhase(wet.reservoirs().get(1).state(), FluidThermodynamics.AQUEOUS), "the cold end holds free water");
        var wetRig = new Rig(List.of(side()), wet, SALT);
        wetRig.book(result(wet, List.of()));
        assertEquals(List.of(), wetRig.plan().salts(pipe), "free water forbidden: no term");

        var acid = saltSide(ACID_ONLY, 393.15, 0);
        var acidRig = new Rig(List.of(side()), acid, ACID_ONLY);
        countFromHere();
        acidRig.book(result(acid, List.of()));
        assertEquals(List.of(), acidRig.plan().salts(pipe), "no base on the island: no term");
        assertEquals(0, SolverDiagnostics.reactionRates.sum(), "and no constant evaluated");
    }

    // ---------------- the wash at a wet heat side (WP4d-3) ----------------

    /** A gas side as {@link #saltSide} at 330 K, both ends with {@code free} m3 of water, and its 5 s result moving {@code water} mol of liquid water. */
    private static PassiveIntervalSolver.Result wetSide(double free, double water) {
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(SUPPLY, 0, saltGas(SALT, 330, 1.5e5, free), NodeKind.GENERATOR),
                new PassiveNetwork.Reservoir(DRAIN, 0, saltGas(SALT, 330, 1.5e5, free), NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, PASSAGE)));
        int w = SALT.componentCount() - 1; var phases = new double[3][w + 1]; phases[1][w] = water;
        var transfer = new PipeTransfer(PhysicalFluidTopology.sideIdentity(SIDE), new PipeTransfer.Stream(water * SALT.molecularWeights()[w], phases, new double[3]), new PipeTransfer.Stream(0, new double[3][w + 1], new double[3]));
        return result(graph, List.of(transfer));
    }

    @Test void aWetSideWithSaltOnItsWallOffersItAtTheDispatch() {
        long pipe = PhysicalFluidTopology.sideIdentity(SIDE); int r = record("ammonium_chloride");
        var wet = wetSide(.2, 50);
        assertTrue(FluidThermodynamics.holdsPhase(wet.graph().reservoirs().get(0).state(), FluidThermodynamics.AQUEOUS));
        var rig = new Rig(List.of(side()), wet.graph(), SALT);
        double[] load = {.0765};
        rig.reactions.saltLoads(id -> id == SIDE ? load[0] : 0);
        rig.book(wet);
        double area = SurfaceCoking.wall(wet.graph().pipes().getFirst());
        var plan = rig.plan();
        assertEquals(List.of(new TagPlan.Wash(r, .0765 * area, .3)), plan.washes(pipe), "load x area at the record's solubility");
        assertSame(plan.steady(), TagPlan.EMPTY, "the stored plan underneath is empty");
        load[0] = 0;
        assertSame(TagPlan.EMPTY, rig.plan(), "no load: the stored instance");
        // A dry side with a load: no wash.
        var dry = saltSide(SALT, 393.15, 0);
        var dryRig = new Rig(List.of(side()), dry, SALT);
        dryRig.reactions.saltLoads(id -> .0765);
        dryRig.book(result(dry, List.of()));
        assertEquals(List.of(), dryRig.plan().washes(pipe), "a dry side washes nothing");
    }

    // Batch 2026-12-04-steam-generation, plan 3.1a: hardness in free water neutralises hydrogen chloride at once as salt,
    // 1.41159 kg of hardness (as CaCO3) per kg of chlorine; caustic_in_water sorts first and takes the acid first; a water
    // with hardness and no acid gets no at-once record (the record's first used tag is the acid).
    @Test void hardnessInWaterTakesTheAcidAfterTheCausticAndKeepsTheChlorine() {
        double ratio = RECORDS.get(record("hardness_in_water")).uses().get(1).ratio(), soda = RECORDS.get(record("caustic_in_water")).uses().get(1).ratio();
        int acid = tag("acid_chloride"), hardness = tag("hardness"), caustic = tag("caustic"), salt = tag("salt");
        var state = crude(330, 3e5, .3, .3);
        // {acid, hardness, caustic}, kg on the water: hardness short, acid short, and caustic with hardness.
        for (double[] amounts : new double[][]{{1e-3, 1e-3, 0}, {1e-3, 3e-3, 0}, {1e-3, 1e-3, 4e-4}}) {
            var graph = new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR,
                    stock(state, "acid_chloride", water, amounts[0], "hardness", water, amounts[1], "caustic", water, amounts[2]))), List.of());
            var rig = new Rig(List.of(vessel()), graph);
            var first = solve(graph, 5, rig.plan());
            rig.book(first);
            assertEquals(List.of(record("caustic_in_water"), record("hardness_in_water")), rig.plan().atOnce(VESSEL), "free water with acid: both, in the catalog's order");
            var start = held(first.graph(), VESSEL);
            var end = held(solve(first.graph(), 5, rig.plan()).graph(), VESSEL);
            double byCaustic = Math.min(start.total(acid), start.total(caustic) / soda);
            double byHardness = Math.min(start.total(acid) - byCaustic, start.total(hardness) / ratio);
            assertEquals(start.total(caustic) - byCaustic * soda, end.total(caustic), 1e-15, "the caustic first");
            assertEquals(start.total(hardness) - byHardness * ratio, end.total(hardness), 1e-15, "then the hardness, by its ratio");
            assertEquals(start.total(acid) - byCaustic - byHardness, end.total(acid), 1e-15, "the acid left");
            assertTrue(end.total(acid) == 0 || end.total(hardness) == 0, "only the excess of one reactant");
            assertEquals(start.total(salt) + byCaustic + byHardness, end.total(salt), 1e-15, "salt by the chlorine");
            double chlorine = start.total(acid) + start.total(salt);
            assertEquals(chlorine, end.total(acid) + end.total(salt), 1e-15 * chlorine, "chlorine exact");
        }
        var alone = new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, stock(state, "hardness", water, 1e-3, "acid_chloride", water, 0.0))), List.of());
        var rig = new Rig(List.of(vessel()), alone);
        rig.book(solve(alone, 5, rig.plan()));
        assertEquals(List.of(), rig.plan().atOnce(VESSEL), "hardness without acid: no at-once record");
    }
}
