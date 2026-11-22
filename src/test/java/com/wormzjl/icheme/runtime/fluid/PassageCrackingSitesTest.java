package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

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
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A heat side's cracking terms at its site (batch 2026-11-16-solute-reaction-system, T3 stage 1): {@code Reactions} gives the
 * side a passage share per cut, {@code X_c = 1 - exp(-k_c tau)}, {@code k_c} Simpson's mean of the law's rate at the ends
 * and the middle, {@code tau} the passage's volume over the whole stream's volume flow; a vapour stream has a term too; a
 * side below the record's window has none.
 */
class PassageCrackingSitesTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final List<String> RESIDUE = List.of("crude_pc10", "crude_pc11", "crude_pc12");
    private static final double[] SHARES = {0.0892052942723466, 0.060017683174603605, 0.05300905201189427};
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc10", "crude_pc11", "crude_pc12"));
    private static final List<Reaction> RECORDS = CATALOG.reactions();
    private static final PipeResistance.Geometry PASSAGE = HeatSides.tubePassage(1, 6);
    private static final long SIDE = 2, SUPPLY = 100, DRAIN = 101;
    private final TagModel tags = MODEL.tagModel();
    private final double[] mw = MODEL.molecularWeights();

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    private static PhysicalFluidTopology.Position at(int x) { return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, 0); }
    private static PhysicalFluidTopology.Port port(int x, PhysicalFluidTopology.ConnectionRole role) {
        return new PhysicalFluidTopology.Port(at(x), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, role);
    }
    /** An exchanger's tube side of the passage {@link #PASSAGE}. */
    private static WorldTopologyLedger.Registration side() {
        var device = PhysicalFluidTopology.Device.builder(SIDE, at(-20), TopologyCompiler.Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, PASSAGE, new FlowControl.Passive())
                .ports(List.of(port(-20, PhysicalFluidTopology.ConnectionRole.INLET), port(-18, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                .heat(new HeatUnit(HeatSides.Unit.EXCHANGER, HeatSides.Side.TUBE, 450, 99)).build();
        return new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0);
    }
    private int index(String id) { return MODEL.components().indexOf(id); }
    private FluidThermodynamics.State residue(double t) {
        var n = new double[mw.length]; double sum = SHARES[0] + SHARES[1] + SHARES[2];
        for (int k = 0; k < 3; k++) n[index(RESIDUE.get(k))] = .6 * 900 * SHARES[k] / sum / mw[index(RESIDUE.get(k))];
        n[index("Nitrogen")] = 20e5 * .4 / (FluidThermodynamics.R * t);
        var once = MODEL.flashTP(t, 20e5, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return MODEL.flashTP(t, 20e5, n, NOOP);
    }
    /** A node of {@code state}, its default contents without the hydrolysable chloride (no other record's term on the side). */
    private PassiveNetwork.Reservoir node(long id, FluidThermodynamics.State state, NodeKind kind) {
        var plain = new PassiveNetwork.Reservoir(id, 0, state, kind);
        var kg = tags.defaults(plain.inventory().moles()).kg();
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals("hydrolysable_chloride")) Arrays.fill(kg[t], 0);
        return new PassiveNetwork.Reservoir(id, 0, state, kind, plain.inventory().withTags(com.wormzjl.icheme.science.solute.TagSet.of(kg, mw.length)));
    }
    private static PassiveIntervalSolver.Result result(PassiveNetwork graph, List<PipeTransfer> transfers) {
        int pipes = graph.pipes().size();
        return new PassiveIntervalSolver.Result(graph, 5, new double[pipes], 1, 0, 0, List.of(), Map.of(), Collections.nCopies(pipes, FlowControl.Mode.PASSIVE), new double[pipes], new double[pipes], transfers);
    }
    /** {@code mass} kg of the residue over 5 s in phase row {@code row}, its volume {@code volume} m³ at the donor. */
    private PipeTransfer stream(double mass, double volume, int row) {
        var rows = new double[3][mw.length]; double sum = SHARES[0] + SHARES[1] + SHARES[2];
        for (int k = 0; k < 3; k++) rows[row][index(RESIDUE.get(k))] = mass * SHARES[k] / sum / mw[index(RESIDUE.get(k))];
        var volumes = new double[3]; volumes[row] = volume;
        return new PipeTransfer(PhysicalFluidTopology.sideIdentity(SIDE), new PipeTransfer.Stream(mass, rows, volumes), new PipeTransfer.Stream(0, new double[3][mw.length], new double[3]));
    }

    /** The world: the side in island 1, the coordinator holding it, and the reactions; its results booked by hand. */
    private static final class Rig {
        final long[] epoch = {0};
        final IslandCoordinator coordinator;
        final Reactions reactions;
        Rig(PassiveNetwork graph) {
            coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers() { return 0; }
                public long nextRequestId() { return 1; }
                public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) { throw new AssertionError("nothing dispatches here"); }
                public void cancel(long request) { throw new AssertionError("nothing dispatches here"); }
            }, changed -> {}, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()).withTime(SimulationTime.of(1)), () -> epoch[0]);
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            var active = new LinkedHashMap<Long, WorldTopologyLedger.Registration>();
            active.put(SIDE, side());
            var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            coordinator.register(new IslandCoordinator.Snapshot(1, 0, graph, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), MODEL);
            reactions = new Reactions(ledger, id -> active.containsKey(id) ? 1L : null, coordinator, RECORDS);
        }
        void book(PassiveIntervalSolver.Result result) {
            epoch[0] += 100;
            reactions.booked(1, epoch[0] - 100, epoch[0], result);
            reactions.cadence();
        }
        TagPlan plan() { return reactions.plan(1); }
    }

    private TagPlan plan(double in, double out, int row, double tau) {
        var graph = new PassiveNetwork(List.of(node(SUPPLY, residue(in), NodeKind.GENERATOR), node(DRAIN, residue(out), NodeKind.VOID)),
                List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, PASSAGE)));
        double volume = graph.pipes().getFirst().volume();
        var rig = new Rig(graph);
        rig.book(result(graph, List.of(stream(100, volume / tau * 5, row))));
        return rig.plan();
    }

    /**
     * T3 stage 1 test: an exchanger's tube side from 613.15 to 683.15 K with the residue's oil at 30 s in the passage: one
     * passage term per cut, {@code X_c} to 1e-12 against Simpson's mean of the law's rate over the whole stream's tau; no
     * first-order term on the side (the oil-liquid form is the other records', and none holds here: the side's one pipe term
     * is the surface coking's threshold term).
     */
    @Test void aWarmSideHasOnePassageSharePerCutByItsWholeStreamsResidenceTime() {
        double in = 613.15, out = 683.15, tau = 30;
        var plan = plan(in, out, 0, tau);
        var crackingPlan = tags.cracking();
        var terms = plan.passages(PhysicalFluidTopology.sideIdentity(SIDE));
        assertEquals(3, terms.size(), "one term per cut: " + plan);
        for (var term : terms) {
            int c = term.carrier();
            double k = (crackingPlan.rate(c, in) + 4 * crackingPlan.rate(c, (in + out) / 2) + crackingPlan.rate(c, out)) / 6;
            double x = Reaction.passage(k, tau);
            assertEquals(x, term.coefficient(), 1e-12 * x, MODEL.components().get(c));
            System.out.printf(Locale.ROOT, "T3_SIDE %s: k %.6e 1/s, X %.6e%n", MODEL.components().get(c), k, x);
        }
        for (var term : plan.pipe(PhysicalFluidTopology.sideIdentity(SIDE))) assertInstanceOf(Reaction.ThresholdDeposit.class, RECORDS.get(term.reaction()).law(), "no first-order term: " + plan);
    }

    /**
     * T3 stage 2: the switch does not chatter. One side booked again and again with both ends at a temperature that gives its
     * largest share {@code X} (crude_pc12's) of 0.7 %, 1.2 %, 0.7 %, 0.4 % and 0.7 %: warm, hot, still hot inside the band,
     * warm below 0.5 %, still warm inside the band.
     */
    @Test void theSwitchHoldsItsStateInsideTheBand() {
        var crackingPlan = tags.cracking(); int c = index("crude_pc12"); double tau = 30;
        double[] targets = {.007, .012, .007, .004, .007};
        boolean[] hot = {false, true, true, false, false};
        PassiveNetwork first = null; Rig rig = null;
        for (int k = 0; k < targets.length; k++) {
            // Both ends at the temperature whose rate gives the target share over tau.
            double want = -Math.log1p(-targets[k]) / tau, lo = 613.5, hi = 800;
            for (int i = 0; i < 80; i++) { double mid = (lo + hi) / 2; if (crackingPlan.rate(c, mid) < want) lo = mid; else hi = mid; }
            double t = (lo + hi) / 2;
            var graph = new PassiveNetwork(List.of(node(SUPPLY, residue(t), NodeKind.GENERATOR), node(DRAIN, residue(t), NodeKind.VOID)),
                    List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, PASSAGE)));
            if (rig == null) { rig = new Rig(graph); first = graph; }
            double volume = first.pipes().getFirst().volume();
            rig.book(result(graph, List.of(stream(100, volume / tau * 5, 0))));
            var plan = rig.plan();
            double largest = 0;
            for (var term : plan.passages(PhysicalFluidTopology.sideIdentity(SIDE))) largest = Math.max(largest, term.coefficient());
            System.out.printf(Locale.ROOT, "T3_SWITCH %.2f K: largest X %.4f %%, hot %s%n", t, 100 * largest, plan.hotIds().contains(PhysicalFluidTopology.sideIdentity(SIDE)));
            assertEquals(targets[k], largest, .02 * targets[k], "the largest share");
            assertEquals(hot[k], plan.hotIds().contains(PhysicalFluidTopology.sideIdentity(SIDE)), "step " + k + " at X " + largest);
        }
    }

    /** The same side with the residue moving as a vapour (its volume in the gas row): it has its passage terms too. */
    @Test void aVapourSideHasItsTerms() {
        var plan = plan(613.15, 683.15, 2, 30);
        assertEquals(3, plan.passages(PhysicalFluidTopology.sideIdentity(SIDE)).size(), "a vapour cracks: " + plan);
    }

    /**
     * Below the record's 613 K window at both ends: no passage term, so the island's plan is the one before T3 (its surface
     * coking term alone) and its tag pass the same.
     */
    @Test void aSideBelowTheWindowHasNoTerm() {
        var plan = plan(560, 600, 0, 30);
        assertTrue(plan.passageIds().isEmpty(), "below 613 K: " + plan);
        for (var term : plan.pipe(PhysicalFluidTopology.sideIdentity(SIDE))) assertInstanceOf(Reaction.ThresholdDeposit.class, RECORDS.get(term.reaction()).law(), "the coking term alone: " + plan);
    }
}
