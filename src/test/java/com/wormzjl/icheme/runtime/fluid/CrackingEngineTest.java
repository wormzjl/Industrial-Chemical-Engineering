package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.runtime.ProcessSolveJobs;
import com.wormzjl.icheme.science.fluid.SimulationTime;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Cracking;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.CrackingPlan;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The thermal cracking law in the engine (batch 2026-11-16-solute-reaction-system, THERMAL_CRACKING_PLAN.md 6 and 7, T2 test
 * 4 a, b, d): the reaction sites give a hot vessel its cracking terms, the tag pass moves the reacting mass into
 * {@code cracked}, the interval's start turns it into products; a closed rigid tank of the medium crude's residue at 480 C
 * against the law's script; an island of cuts only grows the products once and loses nothing while {@code cracked} waits; a
 * tank below 613 K runs as without the law. The island's results are solved here and booked by hand.
 */
class CrackingEngineTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final List<Reaction> RECORDS = CATALOG.reactions();
    private static final Cracking.Table TABLE = CATALOG.crackingTable("icheme:refinery").orElseThrow();
    private static final PipeResistance.Geometry LINE = new PipeResistance.Geometry(10, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final long VESSEL = 1;
    private static final List<String> RESIDUE = List.of("crude_pc10", "crude_pc11", "crude_pc12");
    /** Nitrogen, hydrogen sulfide, the residue and every product of the heaviest cut's row (every lighter rung and the gases). */
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(products());
    /** The residue's cuts alone. */
    private static final FluidThermodynamics CUTS = FluidTestSupport.model(CATALOG, "icheme:refinery").on(RESIDUE);

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    private static List<String> products() {
        var out = new ArrayList<String>(List.of("Nitrogen", "HydrogenSulfide"));
        out.addAll(RESIDUE);
        int r = TABLE.reactantOf("crude_pc12");
        for (int j = 0; j < TABLE.species().size(); j++) if (TABLE.yield(r, j) > 0 && !out.contains(TABLE.species().get(j).id())) out.add(TABLE.species().get(j).id());
        return out;
    }
    private static int tag(FluidThermodynamics model, String id) {
        var tags = model.tagModel();
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    /**
     * 1 m3 at {@code t} and {@code p} on {@code model}: {@code liquid} m3 of the medium crude's residue (crude_pc10 to
     * crude_pc12 by the assay's mass fractions, 950 kg/m3), the rest nitrogen where the model lists it.
     */
    private static FluidThermodynamics.State residue(FluidThermodynamics model, double t, double p, double liquid) {
        var names = model.components(); var w = model.molecularWeights(); var n = new double[w.length];
        double[] x = {0.0892052942723466, 0.060017683174603605, 0.05300905201189427}; double sum = x[0] + x[1] + x[2];
        for (int k = 0; k < 3; k++) n[names.indexOf(RESIDUE.get(k))] = liquid * 950 * x[k] / sum / w[names.indexOf(RESIDUE.get(k))];
        int nitrogen = names.indexOf("Nitrogen");
        if (nitrogen >= 0) n[nitrogen] = p * (1 - liquid) / (FluidThermodynamics.R * t);
        var once = model.flashTP(t, p, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return model.flashTP(t, p, n, NOOP);
    }
    /** A vessel of {@code state} at its default contents (the cuts' resins, asphaltenes, sulfur and the rest), {@code rigid}. */
    private static PassiveNetwork tank(FluidThermodynamics model, FluidThermodynamics.State state, boolean rigid) {
        var plain = new PassiveNetwork.Reservoir(VESSEL, 0, state);
        var held = model.tagModel().defaults(plain.inventory().moles());
        var inventory = plain.inventory().withTags(held).withRigid(rigid);
        return new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, state, NodeKind.RESERVOIR, inventory)), List.of());
    }
    private static PassiveIntervalSolver.Result solve(FluidThermodynamics model, PassiveNetwork graph, double seconds, TagPlan plan) {
        var settings = PassiveIntervalSolver.Settings.defaults();
        return new PassiveIntervalSolver(model).solve(graph, seconds, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), plan);
    }
    /** A synthesized result of 5 s on {@code graph}: the sites read its state. */
    private static PassiveIntervalSolver.Result still(PassiveNetwork graph) {
        int pipes = graph.pipes().size();
        return new PassiveIntervalSolver.Result(graph, 5, new double[pipes], 1, 0, 0, List.of(), Map.of(), Collections.nCopies(pipes, FlowControl.Mode.PASSIVE), new double[pipes], new double[pipes], List.of());
    }
    private static PassiveNetwork.Reservoir vessel(PassiveNetwork graph) { return graph.reservoirs().getFirst(); }
    private static double mass(FluidThermodynamics model, PassiveNetwork.Reservoir node) {
        double kg = 0; var moles = node.inventory().moles(); var w = model.molecularWeights();
        for (int c = 0; c < moles.length; c++) kg += moles[c] * w[c];
        return kg + node.inventory().solids().massKg();
    }
    private static double solidCoke(PassiveNetwork.Reservoir node) {
        double kg = 0;
        for (var p : node.inventory().solids().populations()) if (p.material().id().equals("icheme:coke")) kg += p.massKg();
        return kg;
    }

    /** The world: one constructed closed vessel in island 1 on {@code model}, the coordinator holding it and the reactions. */
    private static final class Rig {
        final long[] epoch = {0};
        final IslandCoordinator coordinator;
        final Reactions reactions;
        Rig(PassiveNetwork graph, FluidThermodynamics model) {
            coordinator = new IslandCoordinator(new IslandCoordinator.Dispatcher() {
                public int availableWorkers() { return 0; }
                public long nextRequestId() { return 1; }
                public boolean submit(IslandCoordinator.Attempt attempt, ProcessSolveJobs.FluidIslandCommand command) { throw new AssertionError("nothing dispatches here"); }
                public void cancel(long request) { throw new AssertionError("nothing dispatches here"); }
            }, changed -> {}, () -> 0L, new IslandCoordinator.Settings(30_000_000_000L, 20_000_000_000L, 64, false, 100, CertificatePolicy.defaults()).withTime(SimulationTime.of(1)), () -> epoch[0]);
            var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, 10, 64, 0);
            var device = PhysicalFluidTopology.Device.builder(VESSEL, at, TopologyCompiler.Kind.RESERVOIR, PhysicalFluidTopology.Direction.NORTH, LINE, new FlowControl.Passive())
                    .ports(List.of(new PhysicalFluidTopology.Port(at, PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.VESSEL))).build();
            var spec = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG);
            var active = new LinkedHashMap<Long, WorldTopologyLedger.Registration>();
            active.put(VESSEL, new WorldTopologyLedger.Registration(device, new FluidDeviceSpec(1, 298.15, 101325, spec.composition()), 0));
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            coordinator.register(new IslandCoordinator.Snapshot(1, 0, graph, new IslandClock.Snapshot(0, 0, 0, 100), Optional.empty(), "READY"), model);
            reactions = new Reactions(ledger, id -> active.containsKey(id) ? 1L : null, coordinator, RECORDS);
        }
        void book(PassiveIntervalSolver.Result result) {
            epoch[0] += 100;
            reactions.booked(1, epoch[0] - 100, epoch[0], result);
            reactions.cadence();
        }
        TagPlan plan() { return reactions.plan(1); }
    }

    /** The law script's closed tank, 480 C, 150 s, wt% of the feed (THERMAL_CRACKING_PLAN.md 6; tools/cracking-law). */
    private static final double[] SCRIPT = {5.76, 8.85, 17.38, 18.89, 34.05, 15.07};
    /**
     * The same tank in the engine's form (tools/cracking-law, runEngine at 5 s, implicit, converted at the next start): the
     * implicit step leaves 1.1 wt% more residue, the cracked that waits for the next start 1.0 (1.47 wt% waiting).
     */
    private static final double[] ENGINE_FORM = {5.54, 8.43, 16.66, 18.50, 36.15, 14.71};
    private static final String[] GROUPS = {"gas", "naphtha", "distillate", "gas oil", "residue", "coke"};

    /**
     * T2 test 4 (a): a closed rigid tank of the medium crude's residue at 753.15 K, 0.5 m3 of oil under nitrogen, for 150 s in
     * 30 intervals of 5 s, its plan from the sites at each cadence. Held at 753.15 K by a heater (the law's script is
     * isothermal: after each interval the test adds, from the heat capacity at its pressure, the heat that sets the vessel
     * above 753.15 K by the interval's drop, which the next start's exchange takes, so the booked end temperatures the
     * rates read stay there; the heat is booked), its yields stand against the script's, each difference stated in the output. It makes gas and
     * coke, its pressure rises; mass, the energy (the start's, what the intervals booked and the heater's), the sulfur (the tag
     * and the hydrogen sulfide) and every tag no law changes close.
     */
    @Test void aClosedRigidResidueTankHeldAt480CCracksAndCokesAsTheLawsScriptWithMassAndEnergyClosed() {
        var r = tank480(true);
        assertTrue(r.groups()[0] > .03 * r.feed() && r.groups()[5] > .05 * r.feed(), "it makes gas and coke" + r.rows());
        assertEquals(753.15, r.mean(), .5, "the heater holds the booked temperatures at 753 K");
        // Against the script, within the engine's form's own offsets (residue +2.10 wt%); against the engine's form, within
        // 0.2 wt%, the gas with its hydrogen sulfide (whose mass the exchange takes from the gas products).
        for (int k = 0; k < 6; k++) assertEquals(SCRIPT[k], 100 * r.groups()[k] / r.feed(), 2.5, GROUPS[k] + r.rows());
        for (int k = 0; k < 6; k++) assertEquals(ENGINE_FORM[k], 100 * (r.groups()[k] + (k == 0 ? r.hydrogenSulfide() : 0)) / r.feed(), .2, GROUPS[k] + " in the engine's form" + r.rows());
    }

    /**
     * T2 test 4 (a'): the same tank with no heater: the cracking heat (85 kJ per mole made) cools it, and the law slows with
     * it (210 kJ/mol); everything closes as held.
     */
    @Test void theSameTankWithNoHeaterCoolsByTheCrackingHeatAndClosesAsHeld() {
        var r = tank480(false);
        assertTrue(r.end().state().temperature() < 753.15 - 10, "the cracking heat cools it: " + r.end().state().temperature());
        assertTrue(r.groups()[0] > .01 * r.feed(), "it makes gas" + r.rows());
    }

    private record Tank(double feed, double[] groups, double hydrogenSulfide, PassiveNetwork.Reservoir end, double mean, String rows) {}
    /** The 480 C tank of test 4 (a), {@code heater} holding it at its start temperature; asserts what closes in both forms. */
    private Tank tank480(boolean heater) {
        double t = 753.15;
        var graph = tank(MODEL, residue(MODEL, t, 10e5, .5), true);
        var names = MODEL.components(); var w = MODEL.molecularWeights();
        var start = vessel(graph);
        double feed = 0;
        for (String id : RESIDUE) feed += start.inventory().moles()[names.indexOf(id)] * w[names.indexOf(id)];
        double mass0 = mass(MODEL, start), u0 = start.inventory().internalEnergy(), p0 = start.state().pressure(), booked = 0, heated = 0, low = t, high = t, target = t, mean = 0;
        int sulfur = tag(MODEL, "sulfur"), fines = tag(MODEL, "coke_fines"), cracked = tag(MODEL, "cracked"), given = tag(MODEL, "hydrogen_given"), h2s = names.indexOf("HydrogenSulfide");
        double s0 = start.inventory().tags().total(sulfur);
        var rig = new Rig(graph, MODEL);
        rig.book(still(graph));
        assertFalse(rig.plan().cracks(VESSEL).isEmpty(), "the hot tank has its cracking terms");
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        for (int interval = 1; interval <= 30; interval++) {
            var result = solve(MODEL, graph, 5, rig.plan());
            for (var b : result.boundaries()) if (b.nodeId() == VESSEL) booked += b.totalEnergyJoule();
            graph = result.graph();
            rig.book(result);
            var node = vessel(graph); double at = node.state().temperature();
            low = Math.min(low, at); high = Math.max(high, at); mean += at / 30;
            if (heater) {
                var inv = node.inventory(); double p = node.state().pressure();
                double c = MODEL.flashTP(at + .5, p, inv.moles(), NOOP).withSolids(inv.solids()).internalEnergy() - MODEL.flashTP(at - .5, p, inv.moles(), NOOP).withSolids(inv.solids()).internalEnergy();
                // The exchange takes the cracking heat at the next start and the plan reads the booked end temperature: aim the
                // heated state above t by this interval's drop, so the next end, and the rate read from it, stays at t.
                target = t + (target - at);
                double q = c * (target - at);
                heated += q;
                graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, node.state(), node.kind(), inv.with(inv.moles(), inv.internalEnergy() + q, inv.solids()))), graph.pipes());
            }
        }
        long exchanges = SolverDiagnostics.crackingExchanges.sum();
        SolverDiagnostics.ENABLED = false;
        var end = vessel(graph); var held = end.inventory().tags(); var s = end.state();
        // The groups, wt% of the feed: the script's species; coke is the solid and the fines on the cuts (their mass is coke).
        var groups = new double[6];
        for (int c = 0; c < names.size(); c++) {
            var id = names.get(c); double kg = end.inventory().moles()[c] * w[c], coke = c < names.size() - 1 ? held.get(fines, c) : 0;
            groups[5] += coke;
            if (List.of("Methane", "Ethylene", "Propylene", "N-butane").contains(id)) groups[0] += kg;
            else if (id.equals("N-pentane") || id.matches("crude_pc0[1-3]")) groups[1] += kg - coke;
            else if (id.matches("crude_pc0[4-7]")) groups[2] += kg - coke;
            else if (id.matches("crude_pc0[89]")) groups[3] += kg - coke;
            else if (id.matches("crude_pc1[0-2]")) groups[4] += kg - coke;
        }
        groups[5] += solidCoke(end);
        var rows = new StringBuilder();
        for (int k = 0; k < 6; k++) rows.append(String.format(Locale.ROOT, "%n  %-10s engine %6.2f  script %6.2f  difference %+6.2f wt%%", GROUPS[k], 100 * groups[k] / feed, SCRIPT[k], 100 * groups[k] / feed - SCRIPT[k]) + String.format(Locale.ROOT, "  engine form %6.2f  difference %+6.2f wt%%", ENGINE_FORM[k], 100 * (groups[k] + (k == 0 ? end.inventory().moles()[h2s] * w[h2s] : 0)) / feed - ENGINE_FORM[k]));
        double waiting = held.total(cracked), hs = end.inventory().moles()[h2s] * w[h2s];
        System.out.printf(Locale.ROOT, "T2_TANK%s closed rigid residue %.1f kg at %.2f K, 150 s in 30 intervals of 5 s: %d cracking exchanges; temperature %.2f to %.2f K, booked mean %.2f K, end %.2f K (before the last heat), heater %.4e J; %.4e Pa (start %.4e Pa); cracked waiting %.3f wt%%, hydrogen sulfide %.3f wt%%, hydrogen given %.4f wt%%; mass %.2e, energy %.2e relative%s%n",
                heater ? "_HELD" : "_ADIABATIC", feed, t, exchanges, low, high, mean, s.temperature(), heated, s.pressure(), p0, 100 * waiting / feed, 100 * hs / feed, 100 * held.total(given) / feed,
                (mass(MODEL, end) - mass0) / mass0, (end.inventory().internalEnergy() - u0 - booked - heated) / Math.abs(u0), rows);
        assertTrue(exchanges >= 20, "the hot tank exchanges at most interval starts: " + exchanges);
        assertTrue(s.pressure() > p0, "its pressure rises");
        assertEquals(mass0, mass(MODEL, end), 1e-12 * mass0, "mass closes over the compounds and the solids");
        assertEquals(u0 + booked + heated, end.inventory().internalEnergy(), 1e-12 * Math.abs(u0), "the energy is the start's, what the intervals booked and the heater's");
        assertEquals(s0, held.total(sulfur) + end.inventory().moles()[h2s] * CrackingPlan.SULFUR_MOLAR_MASS, 1e-12 * s0, "sulfur: the tag and the hydrogen sulfide");
        for (String id : List.of("nickel", "vanadium", "nitrogen", "acid")) {
            int tg = tag(MODEL, id);
            assertEquals(start.inventory().tags().total(tg), held.total(tg), 1e-12 * start.inventory().tags().total(tg), id + ": no law changes it");
        }
        return new Tank(feed, groups, hs, end, mean, rows.toString());
    }

    /**
     * T2 test 4 (b): an island of the residue's cuts alone, hot: its cracked grows as a tag and waits (no exchange; mass and
     * every cut's moles stay), and the sites ask once for the island to grow; the list the growth compiles holds the four
     * gases, n-pentane, the ladder's cuts and hydrogen sulfide.
     */
    @Test void anIslandOfCutsOnlyGrowsTheProductsOnceAndLosesNothingWhileCrackedWaits() {
        double t = 753.15;
        var graph = tank(CUTS, residue(CUTS, t, 10e5, .5), false);
        var rig = new Rig(graph, CUTS);
        rig.book(still(graph));
        assertFalse(rig.plan().cracks(VESSEL).isEmpty());
        double mass0 = mass(CUTS, vessel(graph));
        var moles0 = vessel(graph).inventory().moles();
        int cracked = tag(CUTS, "cracked");
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        var edits = new ArrayList<WorldTopologyLedger.Edit>();
        for (int interval = 1; interval <= 4; interval++) {
            var result = solve(CUTS, graph, 5, rig.plan());
            graph = result.graph();
            rig.book(result);
            rig.reactions.grow(edits::addAll);
        }
        assertEquals(0, SolverDiagnostics.crackingExchanges.sum(), "cracked waits: no exchange");
        assertEquals(1, SolverDiagnostics.crackingGrowths.sum(), "one growth asked");
        SolverDiagnostics.ENABLED = false;
        assertEquals(1, edits.size(), "one edit: " + edits);
        assertEquals(VESSEL, edits.getFirst().id());
        var end = vessel(graph);
        assertTrue(end.inventory().tags().total(cracked) > 0, "cracked grows as a tag");
        assertEquals(mass0, mass(CUTS, end), 1e-12 * mass0);
        // Coke may form (the cores' law runs): the cuts' moles change only by it.
        for (int c = 0; c < moles0.length; c++) assertTrue(end.inventory().moles()[c] <= moles0[c] * (1 + 1e-12), "no compound gains: " + CUTS.components().get(c));
        var listed = IslandSets.held(graph, CUTS, Map.of());
        for (String id : List.of("Methane", "Ethylene", "Propylene", "N-butane", "N-pentane", "HydrogenSulfide")) assertTrue(listed.contains(id), id + " in " + listed);
        for (int k = 1; k <= 12; k++) assertTrue(listed.contains(String.format(Locale.ROOT, "crude_pc%02d", k)), "the ladder's cut " + k);
    }

    /**
     * T2 test 4 (d): a tank of the residue below 613 K: no cracking term, no rate evaluated for it, no exchange; its interval
     * with the sites' plan is the interval with the empty plan, bit for bit.
     */
    @Test void aTankBelowTheWindowGetsNoTermAndRunsBitForBitAsWithoutTheLaw() {
        double t = 600;
        var graph = tank(MODEL, residue(MODEL, t, 10e5, .5), false);
        var rig = new Rig(graph, MODEL);
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        rig.book(still(graph));
        assertEquals(0, SolverDiagnostics.reactionRates.sum(), "the window is read before any rate");
        var plan = rig.plan();
        assertTrue(plan.cracks(VESSEL).isEmpty() && plan.empty(), "no term below 613 K");
        var with = solve(MODEL, graph, 5, plan);
        var without = solve(MODEL, graph, 5, TagPlan.EMPTY);
        assertEquals(0, SolverDiagnostics.crackingExchanges.sum());
        var a = vessel(with.graph()).inventory(); var b = vessel(without.graph()).inventory();
        assertArrayEquals(b.moles(), a.moles()); assertEquals(b.internalEnergy(), a.internalEnergy());
        assertTrue(Arrays.deepEquals(b.tags().kg(), a.tags().kg()), "the tags bit for bit");
        assertEquals(0, a.tags().total(tag(MODEL, "cracked")));
    }
}
