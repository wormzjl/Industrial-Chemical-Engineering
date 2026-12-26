package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.network.*;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork.NodeKind;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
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
 * A certified island's span reacts as its slices would (batch 2026-11-16-solute-reaction-system, WP4r-2): a saved
 * certificate carries its plan through the real codec, and a resting span runs its tag pass in equal parts. One closed
 * vessel (node 1) of the refinery package on nitrogen and two crude cuts; its intervals are solved here.
 */
class CertifiedReactionsTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final List<String> COMPOUNDS = List.of("Nitrogen", "crude_pc05", "crude_pc11");
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(COMPOUNDS);
    private static final List<Reaction> RECORDS = CATALOG.reactions();
    private static final PipeResistance.Geometry LINE = new PipeResistance.Geometry(10, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final long VESSEL = 1;
    private final TagModel tags = MODEL.tagModel();
    private final int nitrogen = MODEL.components().indexOf("Nitrogen"), pc05 = MODEL.components().indexOf("crude_pc05"), pc11 = MODEL.components().indexOf("crude_pc11");
    private final double[] mw = MODEL.molecularWeights();

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    // ---------------- fixtures ----------------

    private FluidThermodynamics.State crude(double t, double p, double liquid) {
        var n = new double[mw.length];
        n[pc05] = liquid * 600 / mw[pc05]; n[pc11] = liquid * 200 / mw[pc11];
        n[nitrogen] = p * (1 - liquid) / (FluidThermodynamics.R * t);
        return unit(t, p, n);
    }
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
    private static double k(String id, double t) { return ((Reaction.FirstOrder) RECORDS.get(record(id)).law()).k(t); }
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
    private static TagSet held(PassiveNetwork graph, long id) {
        for (var n : graph.reservoirs()) if (n.id() == id) return n.inventory().tags();
        throw new AssertionError(id);
    }
    /** The certificate of one interval of 100 ticks (5 s) from {@code before}, solved and certified with {@code plan}. */
    private static IslandCertificate certify(PassiveNetwork before, TagPlan plan) {
        var issued = IslandCertificate.issue(new IslandCertificate.Summary(new IslandCertificate.Interval(0, 100, before, solve(before, 5, plan)), MODEL, plan), CertificatePolicy.defaults());
        assertNotNull(issued.certificate(), issued.refusal());
        return issued.certificate();
    }
    private static long ticks(double seconds) { return Math.round(seconds / MODEL.time().seconds(1)); }
    private static void assertSameTags(TagSet a, TagSet b, String what) {
        double largest = 0;
        for (int t = 0; t < a.tags(); t++) for (int c = 0; c < a.carriers(); c++) largest = Math.max(largest, Math.abs(a.get(t, c)));
        for (int t = 0; t < a.tags(); t++) for (int c = 0; c < a.carriers(); c++) assertEquals(a.get(t, c), b.get(t, c), 1e-12 * largest, what + ": tag " + t + " on carrier " + c);
    }

    // ---------------- 1. a saved certificate carries its plan ----------------

    private PassiveNetwork hydrolysing() {
        var state = crude(613, 30e5, .5);
        return new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, stock(state, "hydrolysable_chloride", pc11, 1e-3, "acid_chloride", pc05, 0.0))), List.of());
    }
    private static TagPlan hydrolysis(List<Reaction> records) {
        return TagPlan.of(records, Map.of(VESSEL, List.of(new TagPlan.Term(record("chloride_hydrolysis"), k("chloride_hydrolysis", 613)))), Map.of(), Map.of(VESSEL, List.of(record("caustic_on_oil"))));
    }
    /** {@code certificate} saved at its base + {@code ahead} ticks through the real codec and loaded again. */
    private static IslandCoordinator.Snapshot saveAndLoad(IslandCertificate certificate, TagPlan plan, long ahead) {
        long committed = certificate.baseTick() + ahead;
        var signature = IslandCertificate.Signature.of(MODEL, CertificatePolicy.defaults());
        var saved = new IslandCertificate.Saved(certificate.baseTick(), certificate.horizonTick(), certificate.interval(), signature, plan);
        var certified = new IslandCoordinator.Certified(certificate.drift(), certificate.baseTick(), certificate.baseTick(), certificate.horizonTick(), certificate.largestFlow(), Optional.of(saved));
        var snapshot = new IslandCoordinator.Snapshot(7, 1, certificate.graphAt(committed), new IslandClock.Snapshot(committed, committed, 0, 100), Optional.of(certificate.interval().result()), "STEADY",
                Map.of(), Optional.of(certified), 1);
        var checkpoint = new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry(EventPathWorld.DIM, "icheme:refinery", COMPOUNDS, snapshot)));
        var loaded = FluidCheckpointCodec.decode(FluidCheckpointCodec.encode(checkpoint, committed, key -> MODEL), key -> MODEL);
        return loaded.islands().getFirst().snapshot();
    }

    @Test void aSavedCertificateCarriesItsPlanThroughTheCodec() {
        var plan = hydrolysis(RECORDS);
        var certificate = certify(hydrolysing(), plan);
        long ahead = 2000;
        var before = held(certificate.graphAt(certificate.baseTick() + ahead), VESSEL);
        int hydrolysable = tag("hydrolysable_chloride");
        assertTrue(before.total(hydrolysable) < .5 * held(certificate.interval().result().graph(), VESSEL).total(hydrolysable), "the span reacted: " + before.total(hydrolysable));

        var loaded = saveAndLoad(certificate, plan, ahead);
        var saved = loaded.certificate().orElseThrow().saved().orElseThrow();
        assertEquals(plan, saved.plan(), "the plan read back, by its records' ids and revisions");
        assertNull(saved.planDropped());
        assertSameTags(before, held(loaded.graph(), VESSEL), "the load materialises what the preview showed");
        var rebuilt = IslandCertificate.rebuild(saved, MODEL);
        assertSameTags(before, held(rebuilt.graphAt(certificate.baseTick() + ahead), VESSEL), "the rebuilt certificate's graphAt");
        assertNotNull(IslandCertificate.restore(saved, MODEL, CertificatePolicy.defaults()).certificate(), "a restored certificate stands");

        // Without the field: a certificate with no plan writes none and loads with the empty plan.
        var plain = certify(hydrolysing(), TagPlan.EMPTY);
        var none = saveAndLoad(plain, TagPlan.EMPTY, ahead).certificate().orElseThrow().saved().orElseThrow();
        assertSame(TagPlan.EMPTY, none.plan());

        // A plan naming a revision the catalog does not hold is dropped whole; the island materialises without it and the certificate goes.
        var records = new ArrayList<>(RECORDS);int r = record("chloride_hydrolysis");var old = records.get(r);
        records.set(r, new Reaction(old.id(), old.id() + "-r9", old.source(), old.uses(), old.makes(), old.law(), old.window(), old.sites()));
        var stale = hydrolysis(records);
        var dropped = saveAndLoad(certify(hydrolysing(), stale), stale, ahead);
        var gone = dropped.certificate().orElseThrow().saved().orElseThrow();
        assertSame(TagPlan.EMPTY, gone.plan());
        assertTrue(gone.planDropped().contains("chloride_hydrolysis-r9"), gone.planDropped());
        assertEquals(held(gone.interval().result().graph(), VESSEL).total(hydrolysable), held(dropped.graph(), VESSEL).total(hydrolysable), 1e-18, "the empty plan replays no reaction");
        var restored = IslandCertificate.restore(gone, MODEL, CertificatePolicy.defaults());
        assertNull(restored.certificate());
        assertTrue(restored.discarded().contains("plan"), restored.discarded());

        // WP4d-2: a heat side's salt term through the codec, term for term; its record at another revision drops the plan.
        var salted = withSalt(RECORDS);
        var read = saveAndLoad(certify(hydrolysing(), salted), salted, ahead).certificate().orElseThrow().saved().orElseThrow();
        assertEquals(salted, read.plan(), "the salt term read back");
        assertEquals(salted.salts(99), read.plan().salts(99), "constant and pressure bit for bit");
        var renamed = new ArrayList<>(RECORDS);int s = record("ammonium_chloride");var salt = renamed.get(s);
        renamed.set(s, new Reaction(salt.id(), salt.id() + "-r9", salt.source(), salt.uses(), salt.makes(), salt.law(), salt.window(), salt.sites()));
        var staleSalt = withSalt(renamed);
        var droppedSalt = saveAndLoad(certify(hydrolysing(), staleSalt), staleSalt, ahead).certificate().orElseThrow().saved().orElseThrow();
        assertSame(TagPlan.EMPTY, droppedSalt.plan());
        assertTrue(droppedSalt.planDropped().contains("ammonium_chloride-r9"), droppedSalt.planDropped());

        // WP4d-3: a wash is never written; the certificate's plan reads back steady.
        var washing = salted.withWashes(Map.of(99L, List.of(new TagPlan.Wash(record("ammonium_chloride"), 2.5, .3))));
        var readSteady = saveAndLoad(certify(hydrolysing(), salted), washing, ahead).certificate().orElseThrow().saved().orElseThrow();
        assertEquals(salted, readSteady.plan(), "the wash is not saved");
        assertTrue(readSteady.plan().washIds().isEmpty());

        // WP6 P3b: a vessel's salt entry (plan kind 7) reads back bit for bit, its infinite settling number among them.
        var entered = salted.withEntries(Map.of(VESSEL, new TagPlan.Entry(.6429, .1745, 2.35, .0496), 99L, new TagPlan.Entry(.92, .92, Double.POSITIVE_INFINITY, .05)));
        var readEntry = saveAndLoad(certify(hydrolysing(), salted), entered, ahead).certificate().orElseThrow().saved().orElseThrow();
        assertEquals(entered, readEntry.plan(), "the entries read back");
        assertEquals(entered.entry(VESSEL), readEntry.plan().entry(VESSEL));
        assertEquals(Double.POSITIVE_INFINITY, readEntry.plan().entry(99L).number());

        // T3: a passage's cracking terms (plan kind 6) are in the entry count, so what follows the plan reads back too.
        var warm = warmCoil(entered);
        var readWarm = saveAndLoad(certify(hydrolysing(), salted), warm, ahead).certificate().orElseThrow().saved().orElseThrow();
        assertEquals(warm, readWarm.plan(), "the passage's terms read back");
    }
    /** {@code plan} with two cracking terms on passage 98. */
    private TagPlan warmCoil(TagPlan plan) {
        var salts = new TreeMap<Long, List<TagPlan.Salt>>(); for (long id : plan.saltIds()) salts.put(id, plan.salts(id));
        var nodes = new TreeMap<Long, List<TagPlan.Term>>(); for (long id : plan.nodeIds()) nodes.put(id, plan.node(id));
        var atOnce = new TreeMap<Long, List<Integer>>(); for (long id : plan.atOnceIds()) atOnce.put(id, plan.atOnce(id));
        var entries = new TreeMap<Long, TagPlan.Entry>(); for (long id : plan.entryIds()) entries.put(id, plan.entry(id));
        int cracking = record("thermal_cracking");
        return TagPlan.of(RECORDS, nodes, Map.of(), atOnce, salts, Map.of(), Map.of(), Map.of(),
                Map.of(98L, List.of(new TagPlan.Crack(cracking, pc11, 3e-4), new TagPlan.Crack(cracking, pc11 - 1, 1e-4))), java.util.Set.of(), Map.of(), entries);
    }

    /**
     * An awake island whose last interval ran through a warm coil keeps its certification streak over a save: the streak's plan
     * holds passage terms, alone and beside others, and the port reads after it (batch 2026-12-22-test-world-vacuum-unit: the
     * count left the terms out, and the whole world's state was refused).
     */
    @Test void anAwakeIslandsStreakCarriesItsPassageTermsThroughTheCodec() {
        var before = hydrolysing(); var result = solve(before, 5, TagPlan.EMPTY);
        for (var plan : List.of(warmCoil(TagPlan.EMPTY), warmCoil(hydrolysis(RECORDS)))) {
            var streak = new IslandCoordinator.Streak(3, 100, before, plan);
            var reads = new IslandCoordinator.PortReads(new TreeMap<>(Map.of(5L, 1.5)), 40);
            var snapshot = new IslandCoordinator.Snapshot(7, 1, result.graph(), new IslandClock.Snapshot(200, 200, 0, 100), Optional.of(result), "RUNNING",
                    Map.of(), Optional.empty(), 1, Optional.of(streak), Optional.of(reads));
            var checkpoint = new FluidCheckpointCodec.Checkpoint(List.of(new FluidCheckpointCodec.IslandEntry(EventPathWorld.DIM, "icheme:refinery", COMPOUNDS, snapshot)));
            var loaded = FluidCheckpointCodec.decode(FluidCheckpointCodec.encode(checkpoint, 200, key -> MODEL), key -> MODEL).islands().getFirst().snapshot();
            assertEquals(plan, loaded.streak().orElseThrow().plan());
            assertEquals(3, loaded.streak().orElseThrow().count());
            assertEquals(reads, loaded.portReads().orElseThrow());
        }
    }
    /** The hydrolysis plan with a salt term on heat side pipe 99 (K at 393.15 K, 1.5 bar). */
    private static TagPlan withSalt(List<Reaction> records) {
        var h = hydrolysis(records);
        var nodes = new TreeMap<Long, List<TagPlan.Term>>(); for (long id : h.nodeIds()) nodes.put(id, h.node(id));
        var atOnce = new TreeMap<Long, List<Integer>>(); for (long id : h.atOnceIds()) atOnce.put(id, h.atOnce(id));
        double k = ((Reaction.Equilibrium) records.get(record("ammonium_chloride")).law()).constant(393.15);
        return TagPlan.of(records, nodes, Map.of(), atOnce, Map.of(99L, List.of(new TagPlan.Salt(record("ammonium_chloride"), k, 1.5))));
    }

    // ---------------- 2. a resting span reacts in parts, as its slices would ----------------

    @Test void aRestingResidueReactsOnItsCertificateAsByItsSlices() {
        double t = 673.15;
        var state = residue(t, 10e5, .6);
        double oil = new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()[pc11] * mw[pc11];
        int asphaltenes = tag("asphaltenes"), resins = tag("resins"), cores = tag("asphaltene_cores"), coke = tag("coke_fines");
        var start = new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR,
                stock(state, "resins", pc11, .2210 * oil, "asphaltenes", pc11, .2545 * oil, "asphaltene_cores", pc11, 0.0, "coke_fines", pc11, 0.0))), List.of());
        var plan = TagPlan.of(RECORDS, Map.of(VESSEL, List.of(new TagPlan.Term(record("asphaltene_reaction"), k("asphaltene_reaction", t)), new TagPlan.Term(record("resin_reaction"), k("resin_reaction", t)))),
                Map.of(), Map.of(VESSEL, List.of(record("core_coking"))));
        var certificate = certify(start, plan);
        var base = held(certificate.interval().result().graph(), VESSEL);
        double a0 = base.total(asphaltenes), r0 = base.total(resins), c0 = base.total(cores), k0 = base.total(coke);

        // The pure replay holds until its graph holds an exchange an interval's start would make (WP4c fix-up): it is read
        // only up to that tick, the first half minute whose replayed vessel holds fines above the flag.
        double first = -1, pending = -1;
        for (double minutes = 30; minutes <= 50 && pending < 0; minutes += .5) {
            var replayed = certificate.graphAt(certificate.baseTick() + ticks(60 * minutes));
            var cert = held(replayed, VESSEL);
            assertBalanced(cert, a0, r0, c0, k0, minutes + " min");
            if (first < 0 && cert.total(coke) > k0) first = minutes;
            if (!SoluteExchange.pending(replayed, MODEL).solid().isEmpty()) pending = minutes;
        }
        assertTrue(first >= 36 && first <= 42, "first coke on the certificate after " + first + " min");
        assertTrue(pending >= first && pending <= 42, "the replay's first pending tick at " + pending + " min");

        // The slices: the same vessel solved from the base in 30 s intervals; coke is the tag and the vessel's icheme:coke
        // solid (option A: each slice's start turns the fines above the flag into the solid).
        var slices = new TreeMap<Double, PassiveNetwork.Reservoir>();
        var graph = certificate.interval().result().graph();
        double firstBySlices = -1;
        for (int step = 1; step <= 2 * pending; step++) {
            graph = solve(graph, 30, plan).graph();
            var node = vessel(graph);
            if (firstBySlices < 0 && coke(node) > k0) firstBySlices = step * .5;
            slices.put(step * .5, node);
        }
        var rows = new StringBuilder();
        for (double minutes : new double[]{30, pending - 1, pending}) {
            SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
            var replayed = vessel(certificate.graphAt(certificate.baseTick() + ticks(60.0 * minutes)));
            long passes = SolverDiagnostics.tagPasses.sum(); SolverDiagnostics.ENABLED = false;
            var slice = slices.get(minutes); var cert = replayed.inventory().tags(); var cut = slice.inventory().tags();
            rows.append(String.format(Locale.ROOT, "%n  %5.1f min (%d passes): asphaltenes %.4f / %.4f, resins %.4f / %.4f, cores %.4f / %.4f, coke (tag and solid) %.5f / %.5f kg/kg (slices / certificate)",
                    minutes, passes, cut.total(asphaltenes) / oil, cert.total(asphaltenes) / oil, cut.total(resins) / oil, cert.total(resins) / oil,
                    cut.total(cores) / oil, cert.total(cores) / oil, coke(slice) / oil, coke(replayed) / oil));
            for (int tag : new int[]{asphaltenes, resins, cores})
                assertEquals(cut.total(tag), cert.total(tag), .05 * a0, minutes + " min, " + tags.tags().get(tag).id() + rows);
            assertEquals(coke(slice), coke(replayed), .05 * a0, minutes + " min, coke" + rows);
        }
        System.out.println("WP4R2_REST first coke by slices " + firstBySlices + " min, on the certificate " + first + " min, its replay pending from " + pending + " min" + rows);
    }
    /**
     * WPS-2 (owner decision D40 A amended, 2026-11-18: "A, closure stage"): the resting residue at 753 K, rigid and liquid-full,
     * 230 kPa above its bubble line, as hold-fuzz seed 4's tank 30 stood. Its 30 s slices make coke with no hold; once the
     * coke's shrink passes what the liquid's compressibility takes up over that margin, the vessel holds a gas space at its
     * bubble pressure. Mass closes over the cuts, the tags and the solids; the energy is the start's plus what the slices booked
     * at the vessel (the exchanges' transfers, the coking heat among them).
     */
    @Test void aRigidLiquidFullHotResidueCokesWithNoHoldAndOpensAGasSpace() {
        double t = 753.15;
        var n = new double[mw.length]; n[pc11] = 900 / mw[pc11];
        var probe = unit(t, 2e6, n);
        double bubble0 = bubble(t, probe.totals());
        var state = unit(t, bubble0 + 230e3, probe.totals());
        assertFalse(gas(state), "liquid-full");
        double oil = new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()[pc11] * mw[pc11];
        var plain = node(VESSEL, state, NodeKind.RESERVOIR, stock(state, "resins", pc11, .2210 * oil, "asphaltenes", pc11, .2545 * oil, "asphaltene_cores", pc11, 0.0, "coke_fines", pc11, 0.0));
        var graph = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, state, NodeKind.RESERVOIR, plain.inventory().withRigid(true))), List.of());
        var plan = TagPlan.of(RECORDS, Map.of(VESSEL, List.of(new TagPlan.Term(record("asphaltene_reaction"), k("asphaltene_reaction", t)), new TagPlan.Term(record("resin_reaction"), k("resin_reaction", t)))),
                Map.of(), Map.of(VESSEL, List.of(record("core_coking"))));
        double mass0 = mass(vessel(graph)), u0 = vessel(graph).inventory().internalEnergy(), booked = 0;
        int firstCoke = -1, opened = -1, steps = 0;
        var rows = new StringBuilder();
        for (int step = 1; step <= 120 && (opened < 0 || step <= opened + 2); step++) {
            var result = solve(graph, 30, plan);
            for (var b : result.boundaries()) if (b.nodeId() == VESSEL) booked += b.totalEnergyJoule();
            graph = result.graph(); steps = step;
            var node = vessel(graph); var s = node.state();
            if (firstCoke < 0 && coke(node) > 0) firstCoke = step;
            if (opened < 0 && gas(s)) opened = step;
            if (firstCoke > 0 && (step <= firstCoke + 1 || step >= opened - 1 && opened > 0))
                rows.append(String.format(Locale.ROOT, "%n  %5.1f min: %.3f K %.0f Pa, coke %.4f kg, gas %.4e of the volume", step * .5, s.temperature(), s.pressure(), coke(node), s.slotVolume(FluidThermodynamics.State.VAPOR) / s.volume()));
        }
        var end = vessel(graph); var s = end.state();
        System.out.printf(Locale.ROOT, "WPS2_ENGINE rigid hot residue: start %.2f K %.0f Pa (bubble %.0f Pa); first coke at %.1f min, gas space from %.1f min; end %.1f min: %.3f K %.0f Pa (bubble %.0f Pa), coke %.4f kg, gas %.4e of the volume; mass %.3e, energy %.3e relative%s%n",
                t, state.pressure(), bubble0, firstCoke * .5, opened * .5, steps * .5, s.temperature(), s.pressure(), bubble(s.temperature(), s.totals()), coke(end), s.slotVolume(FluidThermodynamics.State.VAPOR) / s.volume(),
                (mass(end) - mass0) / mass0, (end.inventory().internalEnergy() - u0 - booked) / Math.abs(u0), rows);
        assertTrue(firstCoke > 0, "it makes coke");
        assertTrue(opened > 0, "a gas space opens once the shrink passes the margin");
        assertTrue(end.inventory().rigid());
        assertEquals(end.inventory().volume(), s.volume(), 1e-9 * end.inventory().volume(), "the wall's volume");
        assertEquals(mass0, mass(end), 1e-12 * mass0, "mass closes over the cuts, the tags (on them) and the solids");
        assertEquals(u0 + booked, end.inventory().internalEnergy(), 1e-12 * Math.abs(u0), "the energy is the start's and what the slices booked");
        assertEquals(end.inventory().internalEnergy(), s.internalEnergy(), 1e-9 * Math.abs(u0), "the state holds the inventory's energy");
    }
    private static boolean gas(FluidThermodynamics.State s) { double n = 0; for (double v : s.vaporAmountsView()) n += v; return n > 0; }
    /** The pressure at which the TP flash of {@code n} at {@code t} first holds a gas, Pa (bisection in log P). */
    private static double bubble(double t, double[] n) {
        double lo = 1e1, hi = 5e7;
        assertTrue(gas(MODEL.flashTP(t, lo, n, NOOP)) && !gas(MODEL.flashTP(t, hi, n, NOOP)), "the bubble line is bracketed");
        for (int i = 0; i < 80; i++) { double mid = Math.sqrt(lo * hi); if (gas(MODEL.flashTP(t, mid, n, NOOP))) lo = mid; else hi = mid; }
        return hi;
    }
    private static PassiveNetwork.Reservoir vessel(PassiveNetwork graph) {
        for (var n : graph.reservoirs()) if (n.id() == VESSEL) return n;
        throw new AssertionError(VESSEL);
    }
    /** The coke a vessel holds, kg: its coke_fines tag and its icheme:coke solid. */
    private double coke(PassiveNetwork.Reservoir node) {
        double solid = 0;
        for (var p : node.inventory().solids().populations()) if (p.material().id().equals("icheme:coke")) solid += p.massKg();
        return node.inventory().tags().total(tag("coke_fines")) + solid;
    }
    /** The cores' balance: what is held as cores and as coke (over its 0.7 per kg) is what the asphaltenes and resins made. */
    private void assertBalanced(TagSet held, double a0, double r0, double c0, double k0, String what) {
        int asphaltenes = tag("asphaltenes"), resins = tag("resins"), cores = tag("asphaltene_cores"), coke = tag("coke_fines");
        double made = .825 * (a0 - held.total(asphaltenes)) + .55 * (r0 - held.total(resins));
        double holds = held.total(cores) - c0 + (held.total(coke) - k0) / .7;
        assertEquals(made, holds, 1e-12 * a0, what + ": cores and coke are what the asphaltenes and resins made");
    }

    // ---------------- 3. one pass for a resting island with only at-once records, and for one with flow ----------------

    @Test void onlyARestingSpanWithANodeTermRunsInParts() {
        var state = crude(330, 3e5, .5);
        var closed = new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR, stock(state, "hydrolysable_chloride", pc11, 1e-3, "caustic", pc11, 2e-3, "salt", pc11, 0.0))), List.of());
        var atOnce = TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(VESSEL, List.of(record("caustic_on_oil"))));
        assertEquals(0, atOnce.largestNodeCoefficient());
        var resting = certify(closed, atOnce);
        assertEquals(1, passes(resting, 20_000), "a resting span with only at-once records: one pass");

        // Generator, vessel, void at steady through-flow, hydrolysing at 613 K: certified with flow, one pass.
        double t = 613;
        var feed = crude(t, 31e5, .6);
        var plan = TagPlan.of(RECORDS, Map.of(VESSEL, List.of(new TagPlan.Term(record("chloride_hydrolysis"), k("chloride_hydrolysis", t)))), Map.of(), Map.of());
        var graph = new PassiveNetwork(List.of(node(100, feed, NodeKind.GENERATOR, stock(feed, "hydrolysable_chloride", pc11, 1e-3, "acid_chloride", pc05, 0.0)),
                node(VESSEL, crude(t, 30e5, .6), NodeKind.RESERVOIR, stock(crude(t, 30e5, .6), "hydrolysable_chloride", pc11, 0.0, "acid_chloride", pc05, 0.0)),
                new PassiveNetwork.Reservoir(101, 0, crude(t, 29e5, .6), NodeKind.VOID)), List.of(new PassiveNetwork.Pipe(10, 0, 1, LINE), new PassiveNetwork.Pipe(11, 1, 2, LINE)));
        for (int i = 0; i < 60; i++) graph = solve(graph, 5, plan).graph();
        var issued = IslandCertificate.issue(new IslandCertificate.Summary(new IslandCertificate.Interval(0, 100, graph, solve(graph, 5, plan)), MODEL, plan),
                new CertificatePolicy(true, 1e-9, 1e-3, 1000, 2, 0));
        var flowing = issued.certificate();
        assertNotNull(flowing, "the steady through-flow certifies: " + issued.refusal());
        assertTrue(flowing.largestFlow() > 0);
        assertEquals(1, passes(flowing, Math.min(flowing.horizonTick() - flowing.baseTick(), 100)), "a span with flow: one pass");
    }
    private static long passes(IslandCertificate certificate, long ahead) {
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        try { certificate.graphAt(certificate.baseTick() + ahead); return SolverDiagnostics.tagPasses.sum(); }
        finally { SolverDiagnostics.ENABLED = false; }
    }

    // ---------------- 4. a certificate ends where an exchange is pending (WP4c fix-up) ----------------

    private static PhysicalFluidTopology.Position at(int x) { return new PhysicalFluidTopology.Position(EventPathWorld.DIM, x, 64, 0); }
    /** A constructed closed vessel {@code id} at {@code x}, registered with its nozzle port. */
    private static WorldTopologyLedger.Registration registered(long id, int x) {
        var device = PhysicalFluidTopology.Device.builder(id, at(x), com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.RESERVOIR, PhysicalFluidTopology.Direction.NORTH, LINE, new FlowControl.Passive())
                .ports(List.of(new PhysicalFluidTopology.Port(at(x), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.VESSEL))).build();
        var spec = FluidDeviceSpec.nitrogen(EventPathWorld.CATALOG);
        return new WorldTopologyLedger.Registration(device, new FluidDeviceSpec(1, 298.15, 101325, spec.composition()), 0);
    }
    /**
     * The engine around one island: a certifying coordinator on {@code model}, the ledger holding the {@code vessels}, the
     * reactions at their sites told of each booked span through the shafts, installing their plans. {@link #cadence}: the
     * engine's publication read (it materialises a certified island) and the reactions' cadence.
     */
    private static final class Engine {
        final CertifyingRig rig; final Reactions reactions;
        /** Each vessel's island where it is not island 1 (WPR-1: a merge or a split moves a vessel). */
        final Map<Long, Long> owners = new HashMap<>();
        Engine(FluidThermodynamics model, PassiveNetwork graph, long... vessels) {
            rig = new CertifyingRig(new CertificatePolicy(true, 1e-6, 1e-3, 5, 2, 0), model, 0);
            var active = new LinkedHashMap<Long, WorldTopologyLedger.Registration>();
            for (int k = 0; k < vessels.length; k++) active.put(vessels[k], registered(vessels[k], 10 + 3 * k));
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            java.util.function.LongFunction<Long> owner = id -> active.containsKey(id) ? owners.getOrDefault(id, 1L) : null;
            reactions = new Reactions(ledger, owner, rig.coordinator, RECORDS);
            var trains = new ShaftTrains(ledger, owner, rig.coordinator); trains.host(ShaftTrains.Host.NONE); trains.reactions(reactions);
            rig.coordinator.shafts(trains); rig.coordinator.tagPlans(reactions::plan);
            rig.register(1, graph);
        }
        void cadence() { rig.read(1); reactions.cadence(); }
        /** {@code ticks} online ticks, the reactions' cadence at every {@link ElectricStores#CADENCE}th, with no read (WPX-1). */
        void quiet(long ticks) { for (long i = 0; i < ticks; i++) { rig.tick(); if (rig.epoch[0] % ElectricStores.CADENCE == 0) reactions.cadence(); } }
        /** {@code ticks} online ticks, the cadence at every {@link ElectricStores#CADENCE}th. */
        void run(long ticks) { for (long i = 0; i < ticks; i++) { rig.tick(); if (rig.epoch[0] % ElectricStores.CADENCE == 0) cadence(); } }
        boolean certified() { return rig.stored(1).certificate().isPresent(); }
        PassiveNetwork graph() { return rig.read(1).graph(); }
    }

    /** {@code node}'s mass, kg: its components and its solids (its tags ride on its components). */
    private double mass(PassiveNetwork.Reservoir node) {
        double kg = 0; var moles = node.inventory().moles();
        for (int c = 0; c < moles.length; c++) kg += moles[c] * mw[c];
        for (var p : node.inventory().solids().populations()) kg += p.massKg();
        return kg;
    }
    /** The residue of the WP4c tests (resins 0.2210, asphaltenes 0.2545 kg/kg of oil) in a closed vessel at {@code t}. */
    private PassiveNetwork closedResidue(double t) {
        var state = residue(t, 10e5, .6);
        double oil = new PassiveNetwork.Reservoir(0, 0, state).inventory().moles()[pc11] * mw[pc11];
        return new PassiveNetwork(List.of(node(VESSEL, state, NodeKind.RESERVOIR,
                stock(state, "resins", pc11, .2210 * oil, "asphaltenes", pc11, .2545 * oil, "asphaltene_cores", pc11, 0.0, "coke_fines", pc11, 0.0))), List.of());
    }
    /** The island's certificate as the coordinator holds it, or null. */
    private static IslandCertificate held(Engine engine) { return engine.rig.coordinator.require(1).certificate; }

    /**
     * WPX-1: a closed residue at 753 K at exact rest, in a world that reads nothing (no snapshot, save or view: the ticks and
     * the reactions' cadence only), ends its certificate at the first interval whose start makes the coke exchange due, wakes
     * by itself there, and its next slice makes the solid; mass and the cores' balance close.
     */
    @Test void aCertifiedHotResidueEndsItsCertificateWhereItsReplayMakesTheCokeExchangeDue() {
        double t = 753.15;
        var start = closedResidue(t);
        var engine = new Engine(MODEL, start, VESSEL);
        double mass0 = mass(vessel(start));
        var base0 = vessel(start).inventory().tags();
        int asphaltenes = tag("asphaltenes"), resins = tag("resins"), cores = tag("asphaltene_cores");
        double a0 = base0.total(asphaltenes), r0 = base0.total(resins);
        FluidRuntimeDiagnostics.reset(); FluidRuntimeDiagnostics.ENABLED = true;
        try {
            // Quiet until the island holds a certificate with its reactions' whole plan: the first plan is evaluated on a vessel
            // that holds no cores yet, so it lists no core_coking; the next evaluation, on a booked graph with cores, lists it
            // and ends that certificate (plansMoved).
            IslandCertificate certificate = null; long limit = ticks(600);
            while (engine.rig.epoch[0] < limit && certificate == null) {
                engine.quiet(1); var c = held(engine);
                if (c != null && !c.summary().plan.atOnce(VESSEL).isEmpty()) certificate = c;
            }
            assertNotNull(certificate, "the hot residue certifies with its plan: " + engine.rig.coordinator.certificationRefusal(1));
            long base = certificate.baseTick(), horizon = certificate.horizonTick(), d = certificate.interval().endTick() - certificate.interval().startTick();
            assertTrue(horizon < Long.MAX_VALUE, "a reacting certificate's horizon is finite");
            // The linear scan of the replay's interval starts: none due before the horizon, due at it.
            long first = -1;
            for (long tick = base; tick <= horizon && first < 0; tick += d)
                if (!SoluteExchange.pending(certificate.graphAt(tick), MODEL).solid().isEmpty()) first = tick;
            assertEquals(first, horizon, "the horizon is the first interval start whose replayed vessel holds fines above the flag");
            // Quiet on: the island wakes by itself at its horizon.
            long wokeAt = -1, wakes = FluidRuntimeDiagnostics.certificateWakes.sum();
            while (engine.rig.epoch[0] < limit && wokeAt < 0) { engine.quiet(1); if (held(engine) != certificate) wokeAt = engine.rig.epoch[0]; }
            assertEquals(horizon, wokeAt, "woken at its horizon, by itself");
            assertEquals(wakes + 1, FluidRuntimeDiagnostics.certificateWakes.sum(), "by its horizon");
            // Its next slice makes the exchange: the solid icheme:coke.
            long committed = -1;
            while (engine.rig.epoch[0] < limit && committed <= horizon) { engine.quiet(1); committed = engine.rig.stored(1).clock().committedTick(); }
            var node = vessel(engine.rig.stored(1).graph());
            double solid = 0;
            for (var p : node.inventory().solids().populations()) if (p.material().id().equals("icheme:coke")) solid += p.massKg();
            assertTrue(solid > 0, "the next slice holds icheme:coke");
            assertEquals(mass0, mass(node), 1e-12 * mass0, "mass closes over the cuts, the tags (on them) and the solids");
            var held = node.inventory().tags();
            double made = .825 * (a0 - held.total(asphaltenes)) + .55 * (r0 - held.total(resins));
            double holds = held.total(cores) + coke(node) / .7;
            assertEquals(made, holds, 1e-12 * a0, "the cores' balance closes over the tags and the solid: cores and coke are what the asphaltenes and resins made");
            System.out.printf(Locale.ROOT, "WPX1_HOT certified at tick %d (base %d, interval %d ticks); horizon %d ticks = %.1f process s after the base (%.1f s from the start); woken at %d; next slice at %d: %.6e kg of coke solid; mass %.3e, cores' balance %.3e relative%n",
                    base, base, d, horizon, MODEL.time().seconds(horizon - base), MODEL.time().seconds(horizon), wokeAt, committed, solid, (mass(node) - mass0) / mass0, (holds - made) / a0);
        } finally { FluidRuntimeDiagnostics.ENABLED = false; FluidRuntimeDiagnostics.reset(); }
    }

    /** T2: the refinery package on nitrogen, hydrogen sulfide, the heavy cut and every product of its cracking row. */
    private static final FluidThermodynamics CRACKING = FluidTestSupport.model(CATALOG, "icheme:refinery").on(crackingList());
    private static List<String> crackingList() {
        var table = CATALOG.crackingTable("icheme:refinery").orElseThrow();
        var out = new ArrayList<String>(List.of("Nitrogen", "HydrogenSulfide", "crude_pc11"));
        int r = table.reactantOf("crude_pc11");
        for (int j = 0; j < table.species().size(); j++) if (table.yield(r, j) > 0) out.add(table.species().get(j).id());
        return out;
    }

    /**
     * T2 test 4 (c): a closed tank of the heavy cut at 623 K, every product of its row on the island's list, in a world that
     * reads nothing. Its cracking terms replay under a certificate; the horizon ends at the first interval start whose
     * replayed vessel holds its cracked above the flag (1e-3 of its liquid); the island wakes there, its next slice makes the
     * cracking exchange, and a new certificate follows it (an interval that books the exchange certifies nothing).
     */
    @Test void aWarmTankIsCertifiedBetweenItsCrackingExchangesAndItsHorizonEndsWhereTheFlagIsDue() {
        double t = 623.15;
        var names = CRACKING.components(); var w = CRACKING.molecularWeights();
        var n = new double[w.length];
        n[names.indexOf("crude_pc11")] = .6 * 900 / w[names.indexOf("crude_pc11")];
        n[names.indexOf("Nitrogen")] = 10e5 * .4 / (FluidThermodynamics.R * t);
        var once = CRACKING.flashTP(t, 10e5, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        var state = CRACKING.flashTP(t, 10e5, n, NOOP);
        var plain = new PassiveNetwork.Reservoir(VESSEL, 0, state);
        var start = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, state, NodeKind.RESERVOIR, plain.inventory().withTags(CRACKING.tagModel().defaults(plain.inventory().moles())))), List.of());
        var engine = new Engine(CRACKING, start, VESSEL);
        long limit = Math.round(1200 / CRACKING.time().seconds(1));
        SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
        try {
            IslandCertificate certificate = null;
            while (engine.rig.epoch[0] < limit && certificate == null) {
                engine.quiet(1); var c = held(engine);
                // The first plan holds no cores yet, so no core_coking; the next, with cores, lists it and ends that certificate.
                if (c != null && !c.summary().plan.cracks(VESSEL).isEmpty() && !c.summary().plan.atOnce(VESSEL).isEmpty()) certificate = c;
            }
            assertNotNull(certificate, "the warm tank certifies with its cracking terms: " + engine.rig.coordinator.certificationRefusal(1));
            long base = certificate.baseTick(), horizon = certificate.horizonTick(), d = certificate.interval().endTick() - certificate.interval().startTick();
            assertTrue(horizon < Long.MAX_VALUE, "a cracking certificate's horizon is finite");
            long first = -1;
            for (long tick = base; tick <= horizon && first < 0; tick += d)
                if (!SoluteExchange.pending(certificate.graphAt(tick), CRACKING).cracking().isEmpty()) first = tick;
            assertEquals(first, horizon, "the horizon is the first interval start whose replayed vessel holds cracked above the flag");
            long exchanges = SolverDiagnostics.crackingExchanges.sum();
            long wokeAt = -1;
            while (engine.rig.epoch[0] < limit && wokeAt < 0) { engine.quiet(1); if (held(engine) != certificate) wokeAt = engine.rig.epoch[0]; }
            var replaced = held(engine);
            assertEquals(horizon, wokeAt, "woken at its horizon (base " + base + "); then held " + (replaced == null ? "none: " + engine.rig.coordinator.certificationRefusal(1) : "one from " + replaced.baseTick()));
            IslandCertificate next = null;
            while (engine.rig.epoch[0] < limit && next == null) { engine.quiet(1); var c = held(engine); if (c != null && c != certificate && c.baseTick() > horizon) next = c; }
            long after = SolverDiagnostics.crackingExchanges.sum();
            assertTrue(after > exchanges, "the slice after the horizon makes the cracking exchange");
            assertNotNull(next, "a new certificate after the exchange: " + engine.rig.coordinator.certificationRefusal(1));
            var node = vessel(engine.rig.stored(1).graph());
            double gas = node.inventory().moles()[names.indexOf("Methane")];
            assertTrue(gas > 0, "the exchange made methane");
            System.out.printf(Locale.ROOT, "T2_CERTIFIED 623 K tank: certified at tick %d (interval %d ticks), horizon %.1f process s after the base; cracking exchanges %d before the wake, %d after; next certificate from tick %d; methane %.4e mol%n",
                    base, d, CRACKING.time().seconds(horizon - base), exchanges, after, next.baseTick(), gas);
        } finally { SolverDiagnostics.ENABLED = false; }
    }

    // ---------------- WPR-1: a reaction site that arrives on an island rebuilds that island's plan ----------------

    private static final long OTHER = 2;
    /** The engine's quiet ticks until island {@code island}'s plan holds the vessel's first-order terms: its coefficients are stored. */
    private static TagPlan stored(Engine engine, long island) {
        while (engine.rig.epoch[0] < ticks(600) && engine.reactions.plan(island).node(VESSEL).isEmpty()) engine.quiet(1);
        var plan = engine.reactions.plan(island);
        assertFalse(plan.node(VESSEL).isEmpty(), "the hot residue's terms are stored");
        return plan;
    }
    private static Set<Integer> reactions(List<TagPlan.Term> terms) { var out = new TreeSet<Integer>(); for (var t : terms) out.add(t.reaction()); return out; }

    /**
     * WPR-1, test 1: the hot residue's island merges with another (both vessels move to island 7, which no span has booked
     * yet). At the next cadence the merged island's plan holds the tank's terms; its slices over 3 process minutes go on
     * making cores at 753 K's 0.0232 per second, mass and the cores' balance closed.
     */
    @Test void aMergedIslandTakesItsHotTanksTermsAtTheNextCadence() {
        double t = 753.15;
        var start = closedResidue(t);
        var engine = new Engine(MODEL, start, VESSEL, OTHER);
        engine.owners.put(OTHER, 2L);
        var before = stored(engine, 1);
        var graph = engine.graph();
        var base0 = vessel(start).inventory().tags();
        int asphaltenes = tag("asphaltenes"), resins = tag("resins"), cores = tag("asphaltene_cores");
        double a0 = base0.total(asphaltenes), r0 = base0.total(resins), mass0 = mass(vessel(start));
        double coresAtMerge = vessel(graph).inventory().tags().total(cores);
        assertEquals(.0232, k("asphaltene_reaction", t), 5e-4, "753 K");
        // The merge: island 7, holding both vessels; the coordinator holds it, nothing has booked it.
        long merged = 7;
        var other = new PassiveNetwork.Reservoir(OTHER, 0, residue(298.15, 1e5, 0));
        graph = new PassiveNetwork(List.of(vessel(graph), other), List.of());
        engine.rig.register(merged, graph);
        engine.owners.put(VESSEL, merged); engine.owners.put(OTHER, merged);
        engine.reactions.cadence();
        var plan = engine.reactions.plan(merged);
        assertEquals(reactions(before.node(VESSEL)), reactions(plan.node(VESSEL)), "the merged island's plan holds the tank's terms");
        assertEquals(before.node(VESSEL), plan.node(VESSEL), "with its stored coefficients");
        assertSame(TagPlan.EMPTY, engine.reactions.plan(1), "the old island's plan leaves with it");
        // 3 process minutes of 30 s slices on the merged island.
        long tick = engine.rig.epoch[0];
        for (int slice = 0; slice < 6; slice++) {
            var solved = solve(graph, 30, engine.reactions.plan(merged));
            graph = solved.graph();
            engine.reactions.booked(merged, tick, tick + ticks(30), solved); tick += ticks(30);
            engine.reactions.cadence();
            assertFalse(engine.reactions.plan(merged).node(VESSEL).isEmpty(), "the terms stay on the merged island");
        }
        var node = vessel(graph); var held = node.inventory().tags();
        double coresNow = held.total(cores);
        assertEquals(mass0, mass(node), 1e-12 * mass0, "mass closes");
        double made = .825 * (a0 - held.total(asphaltenes)) + .55 * (r0 - held.total(resins));
        assertEquals(made, coresNow + coke(node) / .7, 1e-12 * a0, "the cores' balance closes");
        System.out.printf(Locale.ROOT, "WPR1_MERGE cores %.6e kg at the merge, %.6e kg 3 min on; coke %.6e kg; mass %.3e, cores' balance %.3e relative%n",
                coresAtMerge, coresNow, coke(node), (mass(node) - mass0) / mass0, (coresNow + coke(node) / .7 - made) / a0);
        assertTrue(coresNow > coresAtMerge, "more cores than at the merge: " + coresAtMerge + " -> " + coresNow);
    }

    /** WPR-1, test 2: the hot residue's island splits; the tank's new island has its terms, the other part none. */
    @Test void aSplitGivesTheHotTanksTermsToItsNewIsland() {
        var engine = new Engine(MODEL, closedResidue(753.15), VESSEL, OTHER);
        var before = stored(engine, 1);
        var graph = engine.graph();
        engine.rig.register(5, graph);
        engine.rig.register(6, new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(OTHER, 0, residue(298.15, 1e5, 0))), List.of()));
        engine.owners.put(VESSEL, 5L); engine.owners.put(OTHER, 6L);
        engine.reactions.cadence();
        assertEquals(before.node(VESSEL), engine.reactions.plan(5).node(VESSEL), "the tank's new island has its terms");
        assertSame(TagPlan.EMPTY, engine.reactions.plan(6), "the other part has none");
        assertSame(TagPlan.EMPTY, engine.reactions.plan(1), "the old island has gone");
    }

    /**
     * WPR-1, test 3: a certified cool island that a hot tank joins (its coefficients stored on its own island) ends its
     * certificate at the next decision point: its plan changed by value (plansMoved).
     */
    @Test void aCertifiedIslandThatAHotTankJoinsEndsItsCertificate() {
        var engine = new Engine(MODEL, new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(OTHER, 0, residue(298.15, 1e5, 0))), List.of()), VESSEL, OTHER);
        engine.owners.put(VESSEL, 3L);
        while (engine.rig.epoch[0] < ticks(600) && held(engine) == null) engine.quiet(1);
        var certificate = held(engine);
        assertNotNull(certificate, "the cool island certifies: " + engine.rig.coordinator.certificationRefusal(1));
        assertTrue(certificate.summary().plan.empty(), "with no plan");
        // The hot tank on its own island until its coefficients are stored; the cool island keeps its certificate.
        engine.rig.register(3, closedResidue(753.15));
        var hot = stored(engine, 3);
        assertSame(certificate, held(engine), "the cool island is still certified when the tank joins");
        engine.owners.put(VESSEL, 1L);
        engine.reactions.cadence();
        assertEquals(hot.node(VESSEL), engine.reactions.plan(1).node(VESSEL), "the joined island's plan holds the tank's terms");
        engine.rig.tick();
        assertNotSame(certificate, held(engine), "the certificate ends at the next decision point");
    }

    /** WPX-1: a closed residue at 600 K, below the window, has no plan and keeps the horizon of exact rest: unbounded. */
    @Test void aCoolResidueKeepsItsUnboundedHorizon() {
        var engine = new Engine(MODEL, closedResidue(600), VESSEL);
        while (engine.rig.epoch[0] < ticks(600) && held(engine) == null) engine.quiet(1);
        var certificate = held(engine);
        assertNotNull(certificate, "the cool residue certifies: " + engine.rig.coordinator.certificationRefusal(1));
        assertTrue(certificate.summary().plan.empty(), "below the window: no plan");
        assertEquals(Long.MAX_VALUE, certificate.horizonTick(), "exact rest: unbounded");
    }

    /**
     * WPX-1: a flowing reacting vessel whose steady fines stay below the flag (resins enough that the cores never pass 1.3
     * resins) keeps the horizon of its drift.
     */
    @Test void aFlowingVesselBelowTheFlagKeepsItsHorizon() {
        double t = 700;
        var feed = residue(t, 31e5, .6);
        double oil = new PassiveNetwork.Reservoir(0, 0, feed).inventory().moles()[pc11] * mw[pc11];
        var held = residue(t, 30e5, .6);
        double heldOil = new PassiveNetwork.Reservoir(0, 0, held).inventory().moles()[pc11] * mw[pc11];
        var plan = TagPlan.of(RECORDS, Map.of(VESSEL, List.of(new TagPlan.Term(record("asphaltene_reaction"), k("asphaltene_reaction", t)), new TagPlan.Term(record("resin_reaction"), k("resin_reaction", t)))),
                Map.of(), Map.of(VESSEL, List.of(record("core_coking"))));
        var graph = new PassiveNetwork(List.of(node(100, feed, NodeKind.GENERATOR, stock(feed, "resins", pc11, .30 * oil, "asphaltenes", pc11, .02 * oil, "asphaltene_cores", pc11, 0.0, "coke_fines", pc11, 0.0)),
                node(VESSEL, held, NodeKind.RESERVOIR, stock(held, "resins", pc11, .30 * heldOil, "asphaltenes", pc11, .02 * heldOil, "asphaltene_cores", pc11, 0.0, "coke_fines", pc11, 0.0)),
                new PassiveNetwork.Reservoir(101, 0, residue(t, 29e5, .6), NodeKind.VOID)), List.of(new PassiveNetwork.Pipe(10, 0, 1, LINE), new PassiveNetwork.Pipe(11, 1, 2, LINE)));
        for (int i = 0; i < 60; i++) graph = solve(graph, 5, plan).graph();
        var summary = new IslandCertificate.Summary(new IslandCertificate.Interval(0, 100, graph, solve(graph, 5, plan)), MODEL, plan);
        var policy = new CertificatePolicy(true, 1e-9, 1e-3, 1000, 2, 0);
        var plain = IslandCertificate.unbounded(summary, policy).certificate(); var issued = IslandCertificate.issue(summary, policy);
        assertNotNull(plain, "the steady through-flow certifies");
        assertNotNull(issued.certificate(), issued.refusal());
        assertTrue(plain.largestFlow() > 0 && plain.horizonTick() < Long.MAX_VALUE);
        var end = plain.graphAt(plain.horizonTick());
        assertTrue(SoluteExchange.pending(end, MODEL).none(), "nothing due at the drift's horizon");
        assertEquals(plain.horizonTick(), issued.certificate().horizonTick(), "the horizon of its drift");
        System.out.printf(Locale.ROOT, "WPX1_FLOWING horizon %d ticks after its base; the vessel's fines at it %.3e kg, cores %.4f against 1.3 resins %.4f kg%n",
                plain.horizonTick() - plain.baseTick(), vessel(end).inventory().tags().total(tag("coke_fines")), vessel(end).inventory().tags().total(tag("asphaltene_cores")), 1.3 * vessel(end).inventory().tags().total(tag("resins")));
    }

    @Test void aFlowingWetDrumWhoseIntervalBooksItsExchangeKeepsItsCertificate() {
        // The refinery package on nitrogen, the light cut and hydrogen chloride: a generator of the cut's liquid with water at
        // 3 bar, its cut carrying acid_chloride, into a wet drum at 2.5 bar, out by its bulk to a 2 bar void, at 313.15 K.
        var model = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc05", "HydrogenChloride"));
        var w = model.molecularWeights(); var names = model.components(); int h2o = w.length - 1, n2 = names.indexOf("Nitrogen"), cut = names.indexOf("crude_pc05");
        var axis = model.tagModel(); int acid = -1;
        for (int k = 0; k < axis.tagCount(); k++) if (axis.tags().get(k).id().equals("acid_chloride")) acid = k;
        var feed = new double[w.length]; feed[cut] = .3 * 700 / w[cut]; feed[h2o] = .3 * 990 / w[h2o]; feed[n2] = 1;
        var unit = model.flashTP(313.15, 3e5, feed, NOOP); for (int c = 0; c < feed.length; c++) feed[c] /= unit.volume();
        var supply = model.flashTP(313.15, 3e5, feed, NOOP); var plain = new PassiveNetwork.Reservoir(100, 0, supply, NodeKind.GENERATOR);
        var kg = axis.defaults(plain.inventory().moles()).kg(); kg[acid][cut] = 1e-4 * plain.inventory().moles()[cut] * w[cut];
        var generator = new PassiveNetwork.Reservoir(100, 0, supply, NodeKind.GENERATOR, plain.inventory().withTags(axis.set(kg)));
        var held = model.flashTP(313.15, 2.5e5, feed, NOOP); var drum0 = new PassiveNetwork.Reservoir(VESSEL, 0, held);
        var drum = new PassiveNetwork.Reservoir(VESSEL, 0, held, NodeKind.RESERVOIR, drum0.inventory().withTags(axis.defaults(drum0.inventory().moles())));
        var sink = new PassiveNetwork.Reservoir(101, 0, model.flashTP(313.15, 2e5, feed, NOOP), NodeKind.VOID);
        var engine = new Engine(model, new PassiveNetwork(List.of(generator, drum, sink), List.of(new PassiveNetwork.Pipe(10, 0, 1, LINE), new PassiveNetwork.Pipe(11, 1, 2, LINE))), VESSEL);
        long certifiedAt = -1;
        for (long i = 0; i < 40_000 && certifiedAt < 0; i += ElectricStores.CADENCE) { engine.run(ElectricStores.CADENCE); if (engine.certified()) certifiedAt = engine.rig.epoch[0]; }
        assertTrue(certifiedAt > 0, "the drum certifies: " + engine.rig.coordinator.certificationRefusal(1));
        var certificate = engine.rig.stored(1).certificate().orElseThrow();
        long base = certificate.baseTick();
        boolean booked = false;
        for (var b : certificate.saved().orElseThrow().interval().result().boundaries()) booked |= b.nodeId() == VESSEL && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.SOLUTE && b.solids().empty();
        assertTrue(booked, "the certified interval books the drum's exchange");
        int pendingCadences = 0;
        for (int k = 0; k < 3; k++) {
            engine.run(ElectricStores.CADENCE);
            assertTrue(engine.certified(), "cadence " + k + ": the certificate stands");
            if (!SoluteExchange.pending(engine.rig.stored(1).graph(), model).speciation().isEmpty()) pendingCadences++;
        }
        System.out.printf(Locale.ROOT, "WP4C_FLOWING certified at tick %d (base %d); its replayed graph held a pending speciation part at %d of 3 cadences; certificate kept%n", certifiedAt, base, pendingCadences);
        assertEquals(base, engine.rig.stored(1).certificate().orElseThrow().baseTick(), "the same certificate across three cadences");
    }

    // ---------------- 5. a steady stream through a dry heat side (WP4d-2) ----------------

    @Test void aSteadyStreamThroughADrySideCertifiesAndItsSpanScalesTheSalt() {
        var model = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "HydrogenChloride", "Ammonia"));
        var names = model.components(); int w = model.componentCount() - 1;
        java.util.function.BiFunction<Double, Boolean, FluidThermodynamics.State> gas = (p, feed) -> {
            var n = new double[model.componentCount()]; double total = p / (FluidThermodynamics.R * 400);
            if (feed) { n[names.indexOf("HydrogenChloride")] = 5e-5 * total; n[names.indexOf("Ammonia")] = 1e-4 * total; }
            n[names.indexOf("Nitrogen")] = total * (feed ? 1 - 1.5e-4 : 1);
            var once = model.flashTP(400, p, n, NOOP); for (int c = 0; c < n.length; c++) n[c] /= once.volume();
            return model.flashTP(400, p, n, NOOP);
        };
        var axis = model.tagModel();
        var supplyState = gas.apply(1.6e5, true); var plain = new PassiveNetwork.Reservoir(100, 0, supplyState, NodeKind.GENERATOR);
        var supply = new PassiveNetwork.Reservoir(100, 0, supplyState, NodeKind.GENERATOR, plain.inventory().withTags(axis.defaults(plain.inventory().moles())));
        var graph = new PassiveNetwork(List.of(supply, new PassiveNetwork.Reservoir(101, 0, gas.apply(1.4e5, false), NodeKind.VOID)), List.of(new PassiveNetwork.Pipe(10, 0, 1, LINE)));
        int r = record("ammonium_chloride");
        var plan = TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(), Map.of(10L, List.of(new TagPlan.Salt(r, ((Reaction.Equilibrium) RECORDS.get(r).law()).constant(393.15), 1.5))));
        var settings = PassiveIntervalSolver.Settings.defaults();
        var interval = new PassiveIntervalSolver(model).solve(graph, 5, settings, NOOP, settings.initialStep(), Map.of(), Map.of(), plan);
        var issued = IslandCertificate.issue(new IslandCertificate.Summary(new IslandCertificate.Interval(0, 100, graph, interval), model, plan), CertificatePolicy.defaults());
        assertNotNull(issued.certificate(), "a steady stream through a dry side certifies: " + issued.refusal());
        var certificate = issued.certificate();
        long span = 2000;
        var replay = certificate.replay(certificate.baseTick(), certificate.baseTick() + span);
        double scale = model.time().seconds(span) / interval.advancedSeconds();
        int acid = -1, base = -1;
        for (int t = 0; t < axis.tagCount(); t++) { if (axis.tags().get(t).id().equals("acid_chloride")) acid = t; if (axis.tags().get(t).id().equals("ammonium")) base = t; }
        for (int t : new int[]{acid, base}) {
            double solved = booked(interval.tagBoundaries(), 10, ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT, t), replayed = booked(replay.tagBoundaries(), 10, ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT, t);
            double debt = booked(interval.tagBoundaries(), 101, ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE, t), replayedDebt = booked(replay.tagBoundaries(), 101, ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE, t);
            System.out.printf(Locale.ROOT, "WP4D2_SPAN %s: the interval's deposit %.9e kg, the span's %.9e kg (x %.1f); the drain's debt %.9e and %.9e kg%n", axis.tags().get(t).id(), solved, replayed, scale, debt, replayedDebt);
            assertTrue(solved > 0, "the interval made salt");
            assertEquals(solved * scale, replayed, 1e-9 * solved * scale, "the span's DEPOSIT, scaled");
            assertEquals(debt * scale, replayedDebt, 1e-9 * Math.abs(debt * scale), "the drain's debt, scaled");
        }
    }
    /** {@code tags}' bookings at {@code node} of {@code kind} for tag {@code t}, kg, each signed by its direction. */
    private static double booked(List<TagTransport.Boundary> tags, long node, ConservativeTransport.BoundaryTransfer.Kind kind, int t) {
        double sum = 0;
        for (var b : tags) if (b.nodeId() == node && b.kind() == kind) sum += -b.direction() * b.kg().total(t);
        return sum;
    }

    // ---------------- 6. the wall's salt in the engine (WP4d-3) ----------------

    private static final long SIDE = 2;
    private static final FluidThermodynamics SALT = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "HydrogenChloride", "Ammonia"));
    private static final PipeResistance.Geometry PASSAGE = com.wormzjl.icheme.science.equipment.HeatSides.tubePassage(1, 6);

    /** The engine around one heat side (device {@link #SIDE}) between a supply and a drain: the walls, the reactions, the shafts. */
    private static final class SaltEngine {
        final CertifyingRig rig; final Reactions reactions; final Integrity integrity;
        SaltEngine(PassiveNetwork graph) {
            rig = new CertifyingRig(new CertificatePolicy(true, 1e-6, 1e-3, 5, 2, 0), SALT, 0);
            var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, -20, 64, 0);
            var device = PhysicalFluidTopology.Device.builder(SIDE, at, com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, PASSAGE, new FlowControl.Passive())
                    .ports(List.of(new PhysicalFluidTopology.Port(at, PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                            new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM, -18, 64, 0), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                    .heat(new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER, com.wormzjl.icheme.science.equipment.HeatSides.Side.TUBE, 450, 99)).build();
            var active = new LinkedHashMap<Long, WorldTopologyLedger.Registration>(Map.of(SIDE, new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0)));
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            java.util.function.LongFunction<Long> owner = id -> active.containsKey(id) ? 1L : null;
            reactions = new Reactions(ledger, owner, rig.coordinator, RECORDS);
            var health = new MachineHealth(ledger, owner, rig.coordinator, id -> false, id -> null, () -> new com.wormzjl.icheme.science.machine.Wear.Settings(true, 1, 1));
            integrity = new Integrity(ledger, owner, rig.coordinator, health, () -> Integrity.Settings.DEFAULT, new Integrity.Host() {
                public boolean close(long id) { return true; }
                public boolean open(long id) { return true; }
                public void release(long id) {}
                public double corrosiveAir(PhysicalFluidTopology.Position p) { return 0; }
                public com.wormzjl.icheme.science.integrity.CorrosionStandard standard(List<String> compounds) { return null; }
            });
            integrity.salts(RECORDS, CATALOG.aqueous()); reactions.saltLoads(integrity::saltLoad);
            var trains = new ShaftTrains(ledger, owner, rig.coordinator); trains.host(ShaftTrains.Host.NONE); trains.reactions(reactions); trains.integrity(integrity);
            rig.coordinator.shafts(trains); rig.coordinator.tagPlans(reactions::plan);
            rig.register(1, graph);
        }
        void cadence() { rig.read(1); reactions.cadence(); }
        void run(long ticks) { for (long i = 0; i < ticks; i++) { rig.tick(); if (rig.epoch[0] % ElectricStores.CADENCE == 0) cadence(); } }
        boolean certified() { return rig.stored(1).certificate().isPresent(); }
        IslandCertificate.Saved saved() { return rig.stored(1).certificate().orElseThrow().saved().orElseThrow(); }
    }
    /** 1 m3 at {@code t} and {@code p}: mole fractions {@code hcl} and {@code nh3}, {@code free} m3 of liquid water, the rest nitrogen. */
    private static FluidThermodynamics.State saltState(double t, double p, double hcl, double nh3, double free) {
        var names = SALT.components(); var w = SALT.molecularWeights(); var n = new double[w.length]; double total = p * (1 - free) / (FluidThermodynamics.R * t);
        n[names.indexOf("HydrogenChloride")] = hcl * total; n[names.indexOf("Ammonia")] = nh3 * total; n[w.length - 1] = free * 990 / w[w.length - 1];
        n[names.indexOf("Nitrogen")] = total * (1 - hcl - nh3);
        var once = SALT.flashTP(t, p, n, NOOP); for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return SALT.flashTP(t, p, n, NOOP);
    }
    private static PassiveNetwork saltLine(FluidThermodynamics.State supply, FluidThermodynamics.State drain) {
        var plain = new PassiveNetwork.Reservoir(100, 0, supply, NodeKind.GENERATOR);
        var stocked = new PassiveNetwork.Reservoir(100, 0, supply, NodeKind.GENERATOR, plain.inventory().withTags(SALT.tagModel().defaults(plain.inventory().moles())));
        return new PassiveNetwork(List.of(stocked, new PassiveNetwork.Reservoir(101, 0, drain, NodeKind.VOID)), List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, PASSAGE)));
    }
    private static double ammonium(List<TagTransport.Boundary> tags, int direction) {
        var axis = SALT.tagModel(); int t = -1;
        for (int k = 0; k < axis.tagCount(); k++) if (axis.tags().get(k).id().equals("ammonium")) t = k;
        double kg = 0;
        for (var b : tags) if (b.nodeId() == PhysicalFluidTopology.sideIdentity(SIDE) && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT && b.direction() == direction) kg += b.kg().total(t);
        return kg;
    }

    @Test void aSteadyDryStreamSaltsItsWallUnderItsCertificate() {
        var engine = new SaltEngine(saltLine(saltState(400, 1.6e5, 5e-5, 1e-4, 0), saltState(393.15, 1.4e5, 0, 0, 0)));
        long certifiedAt = -1;
        for (long i = 0; i < 40_000 && certifiedAt < 0; i += ElectricStores.CADENCE) {
            engine.run(ElectricStores.CADENCE);
            if (engine.certified() && !engine.saved().plan().saltIds().isEmpty() && engine.saved().plan().equals(engine.reactions.plan(1))) certifiedAt = engine.rig.epoch[0];
        }
        assertTrue(certifiedAt > 0, "a steady dry stream certifies with its salt term: " + engine.rig.coordinator.certificationRefusal(1));
        var saved = engine.saved(); long base = saved.interval().endTick();
        double area = SurfaceCoking.wall(saved.interval().result().graph().pipes().getFirst());
        double perInterval = ammonium(saved.interval().result().tagBoundaries(), -1) / .014007 * .05349 / area;
        engine.rig.read(1); long t1 = engine.rig.read(1).clock().committedTick(); double l1 = engine.integrity.saltLoad(SIDE);
        engine.run(10 * ElectricStores.CADENCE);
        assertTrue(engine.certified(), "still certified");
        engine.rig.read(1); long t2 = engine.rig.read(1).clock().committedTick(); double l2 = engine.integrity.saltLoad(SIDE);
        double expected = perInterval * (t2 - t1) / (saved.interval().endTick() - saved.interval().startTick());
        System.out.printf(Locale.ROOT, "WP4D3_SPAN certified at tick %d (base %d); load %.9e -> %.9e kg/m2 over ticks %d -> %d; the interval's %.9e per interval, expected rise %.9e%n", certifiedAt, base, l1, l2, t1, t2, perInterval, expected);
        assertTrue(perInterval > 0, "the interval salts the wall");
        assertEquals(expected, l2 - l1, 1e-9 * expected, "the replayed span's deposit over the area");
        assertTrue(engine.saved().plan().washIds().isEmpty(), "a dry side washes nothing");
    }

    @Test void aWetStreamWashesTheWallToZeroAndCertifiesAgain() {
        var engine = new SaltEngine(saltLine(saltState(330, 3e5, 0, 0, .3), saltState(330, 2e5, 0, 0, .3)));
        long certifiedAt = -1;
        for (long i = 0; i < 40_000 && certifiedAt < 0; i += ElectricStores.CADENCE) { engine.run(ElectricStores.CADENCE); if (engine.certified()) certifiedAt = engine.rig.epoch[0]; }
        assertTrue(certifiedAt > 0, "the wet stream certifies: " + engine.rig.coordinator.certificationRefusal(1));
        // The wall is given about three slices' worth of what the water dissolves.
        var interval = engine.saved().interval().result(); int w = SALT.componentCount() - 1; double water = 0;
        for (var s : new PipeTransfer.Stream[]{interval.pipeTransfers().getFirst().forward(), interval.pipeTransfers().getFirst().reverse()}) water += (s.phaseMoles()[0][w] + s.phaseMoles()[1][w]) * SALT.molecularWeights()[w];
        double area = SurfaceCoking.wall(interval.graph().pipes().getFirst()), load0 = 3.5 * .3 * water / area;
        FluidRuntimeDiagnostics.reset(); FluidRuntimeDiagnostics.ENABLED = true;
        try {
            assertTrue(engine.integrity.set(SIDE, 0, 0, false, load0));
            var loads = new ArrayList<String>(); double last = load0; long zeroAt = -1, againAt = -1;
            for (long i = 0; i < 40_000 && againAt < 0; i++) {
                engine.run(1);
                double now = engine.integrity.saltLoad(SIDE);
                assertTrue(now >= 0 && now <= last, "the load only falls and never below 0: " + last + " -> " + now);
                if (now != last) loads.add(String.format(Locale.ROOT, "%d:%.6e", engine.rig.epoch[0], now));
                if (now == 0 && zeroAt < 0) zeroAt = engine.rig.epoch[0];
                if (zeroAt > 0 && engine.certified()) againAt = engine.rig.epoch[0];
                last = now;
            }
            System.out.printf(Locale.ROOT, "WP4D3_WASH load %.6e kg/m2 on %.4f m2 (%.6e kg of water a slice): loads by tick %s; 0 at tick %d; certified again at tick %d%n", load0, area, water, loads, zeroAt, againAt);
            assertTrue(loads.size() >= 2, "slice by slice: " + loads);
            assertEquals(0, engine.integrity.saltLoad(SIDE), "exactly 0");
            assertEquals(0, FluidRuntimeDiagnostics.saltOverdrawn.sum(), "never overdrawn");
            assertTrue(againAt > 0, "the island certifies again");
            assertTrue(engine.saved().plan().washIds().isEmpty(), "the certificate keeps no wash");
        } finally { FluidRuntimeDiagnostics.ENABLED = false; FluidRuntimeDiagnostics.reset(); }
    }

    // ---------------- 6b. the wall's coke in the engine (WPK-1) ----------------

    private static final FluidThermodynamics CRUDE = FluidTestSupport.networkModel();

    /** The engine around one heat side (device {@link #SIDE}) of crude: the walls booking the coke, the reactions, the shafts. */
    private static final class CokeEngine {
        final CertifyingRig rig; final Reactions reactions; final Integrity integrity;
        CokeEngine(PassiveNetwork graph) {
            rig = new CertifyingRig(new CertificatePolicy(true, 1e-6, 1e-3, 5, 2, 0), CRUDE, 0);
            var at = new PhysicalFluidTopology.Position(EventPathWorld.DIM, -20, 64, 0);
            var device = PhysicalFluidTopology.Device.builder(SIDE, at, com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.HEAT_SIDE, PhysicalFluidTopology.Direction.NORTH, PASSAGE, new FlowControl.Passive())
                    .ports(List.of(new PhysicalFluidTopology.Port(at, PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.INLET),
                            new PhysicalFluidTopology.Port(new PhysicalFluidTopology.Position(EventPathWorld.DIM, -18, 64, 0), PhysicalFluidTopology.Direction.UP, PassiveNetwork.PhasePort.BULK, PhysicalFluidTopology.ConnectionRole.OUTLET)))
                    .heat(new HeatUnit(com.wormzjl.icheme.science.equipment.HeatSides.Unit.EXCHANGER, com.wormzjl.icheme.science.equipment.HeatSides.Side.TUBE, 450, 99)).build();
            var active = new LinkedHashMap<Long, WorldTopologyLedger.Registration>(Map.of(SIDE, new WorldTopologyLedger.Registration(device, FluidDeviceSpec.water(EventPathWorld.CATALOG), 0)));
            var empty = WorldTopologyLedger.Snapshot.empty(EventPathWorld.CATALOG);
            var ledger = new WorldTopologyLedger(new WorldTopologyLedger.Snapshot(0, 1000, active, List.of(), empty.constructed(), empty.destroyed(), empty.basis()));
            java.util.function.LongFunction<Long> owner = id -> active.containsKey(id) ? 1L : null;
            reactions = new Reactions(ledger, owner, rig.coordinator, RECORDS);
            var health = new MachineHealth(ledger, owner, rig.coordinator, id -> false, id -> null, () -> new com.wormzjl.icheme.science.machine.Wear.Settings(true, 1, 1));
            integrity = new Integrity(ledger, owner, rig.coordinator, health, () -> Integrity.Settings.DEFAULT, new Integrity.Host() {
                public boolean close(long id) { return true; }
                public boolean open(long id) { return true; }
                public void release(long id) {}
                public double corrosiveAir(PhysicalFluidTopology.Position p) { return 0; }
                public com.wormzjl.icheme.science.integrity.CorrosionStandard standard(List<String> compounds) { return FluidWorldAuthority.corrosionStandards(CATALOG, CRUDE).apply(compounds); }
            });
            integrity.salts(RECORDS, CATALOG.aqueous()); integrity.deposits(reactions::depositRate); integrity.booksCoke(reactions::booksCoke); reactions.saltLoads(integrity::saltLoad);
            var trains = new ShaftTrains(ledger, owner, rig.coordinator); trains.host(ShaftTrains.Host.NONE); trains.reactions(reactions); trains.integrity(integrity);
            rig.coordinator.shafts(trains); rig.coordinator.tagPlans(reactions::plan);
            rig.register(1, graph);
        }
        /** The walls' and the reactions' cadence: the rate would grow the coke here if the tag pass did not book it. */
        void cadence() { rig.read(1); integrity.cadence(); reactions.cadence(); }
        void run(long ticks) { for (long i = 0; i < ticks; i++) { rig.tick(); if (rig.epoch[0] % ElectricStores.CADENCE == 0) cadence(); } }
        boolean certified() { return rig.stored(1).certificate().isPresent(); }
        IslandCertificate.Saved saved() { return rig.stored(1).certificate().orElseThrow().saved().orElseThrow(); }
    }
    /** The medium crude at {@code kelvin} and {@code pressure}, 1 m3 of it, with its preset's contents. */
    private static PassiveNetwork.Reservoir crudeNode(long id, double kelvin, double pressure, NodeKind kind, boolean contents) {
        var preset = FluidPresetCatalog.resolve(CATALOG).stream().filter(p -> p.id().equals("icheme:medium_crude")).findFirst().orElseThrow();
        var n = preset.moleFractions().clone();
        var once = CRUDE.flashTP(kelvin, pressure, n, NOOP); for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        var plain = new PassiveNetwork.Reservoir(id, 0, CRUDE.flashTP(kelvin, pressure, n, NOOP), kind);
        return contents ? new PassiveNetwork.Reservoir(id, 0, plain.state(), kind, plain.inventory().withTags(CRUDE.tagModel().defaults(plain.inventory().moles()))) : plain;
    }
    private static double asphaltenes(List<TagTransport.Boundary> tags) {
        var axis = CRUDE.tagModel(); int t = -1;
        for (int k = 0; k < axis.tagCount(); k++) if (axis.tags().get(k).id().equals("asphaltenes")) t = k;
        double kg = 0;
        for (var b : tags) if (b.nodeId() == PhysicalFluidTopology.sideIdentity(SIDE) && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.DEPOSIT && b.direction() < 0) kg += b.kg().total(t);
        return kg;
    }

    @Test void aCertifiedCokingSidesWallGrowsByWhatItsCertificateBooksOnce() {
        var graph = new PassiveNetwork(List.of(crudeNode(100, 623.15, 20e5, NodeKind.GENERATOR, true), crudeNode(101, 623.15, 19.98e5, NodeKind.VOID, false)),
                List.of(new PassiveNetwork.Pipe(PhysicalFluidTopology.sideIdentity(SIDE), 0, 1, PASSAGE)));
        var engine = new CokeEngine(graph);
        long certifiedAt = -1;
        for (long i = 0; i < 40_000 && certifiedAt < 0; i += ElectricStores.CADENCE) {
            engine.run(ElectricStores.CADENCE);
            if (engine.certified() && !engine.saved().plan().pipe(PhysicalFluidTopology.sideIdentity(SIDE)).isEmpty() && engine.saved().plan().equals(engine.reactions.plan(1))) certifiedAt = engine.rig.epoch[0];
        }
        assertTrue(certifiedAt > 0, "a steady crude stream certifies with its coking term: " + engine.rig.coordinator.certificationRefusal(1));
        assertTrue(engine.reactions.booksCoke(SIDE), "the tag pass books the coke");
        var saved = engine.saved();
        double area = SurfaceCoking.wall(graph.pipes().getFirst()); // the clean passage: the registration's, at level 0
        double perInterval = asphaltenes(saved.interval().result().tagBoundaries()) / area;
        engine.rig.read(1); long t1 = engine.rig.read(1).clock().committedTick(); double l1 = engine.integrity.cokeLoad(SIDE);
        engine.run(10 * ElectricStores.CADENCE);
        assertTrue(engine.certified(), "still certified");
        engine.rig.read(1); long t2 = engine.rig.read(1).clock().committedTick(); double l2 = engine.integrity.cokeLoad(SIDE);
        double expected = perInterval * (t2 - t1) / (saved.interval().endTick() - saved.interval().startTick());
        double rate = engine.reactions.depositRate(SIDE) * com.wormzjl.icheme.science.integrity.FoulingLaw.DEPOSIT_CONDUCTIVITY * com.wormzjl.icheme.science.integrity.FoulingLaw.DEPOSIT_DENSITY;
        System.out.printf(Locale.ROOT, "WPK1_CERTIFIED certified at tick %d; coke %.9e -> %.9e kg/m2 over ticks %d -> %d; the interval's %.9e kg/m2, expected rise %.9e (the rate alone %.9e kg/m2 per s)%n",
                certifiedAt, l1, l2, t1, t2, perInterval, expected, rate);
        assertTrue(perInterval > 0, "the interval cokes the wall");
        assertEquals(expected, l2 - l1, 1e-9 * expected, "the replayed span's deposit over the clean wall, once");
    }

    // ---------------- 7. a vessel's salt is a solid (WP4d-4) ----------------

    /** The brief's closed 10 m3 vessel at 1.5 bar and {@code t}: 483.47 mol, 50 ppm of acid and 100 ppm of ammonia. */
    private static FluidThermodynamics.State saltGas(double t) {
        var names = SALT.components(); double total = 1.5e5 * 10 / (FluidThermodynamics.R * 373.15);
        var n = new double[SALT.componentCount()];
        n[names.indexOf("HydrogenChloride")] = 50e-6 * total; n[names.indexOf("Ammonia")] = 100e-6 * total; n[names.indexOf("Nitrogen")] = total * (1 - 150e-6);
        return SALT.flashTP(t, 1.5e5, n, NOOP);
    }
    private static double saltSolid(PassiveNetwork.Reservoir node) {
        double kg = 0;
        for (var p : node.inventory().solids().populations()) if (p.material().id().equals("icheme:ammonium_chloride")) kg += p.massKg();
        return kg;
    }

    @Test void aDryVesselMakesItsSaltCertifiesAtItsEquilibriumAndACooledReplayWakesIt() {
        var engine = new Engine(SALT, new PassiveNetwork(List.of(node(VESSEL, saltGas(373.15), NodeKind.RESERVOIR, null)), List.of()), VESSEL);
        long certifiedAt = -1;
        for (long i = 0; i < 40_000 && certifiedAt < 0; i += ElectricStores.CADENCE) { engine.run(ElectricStores.CADENCE); if (engine.certified()) certifiedAt = engine.rig.epoch[0]; }
        assertTrue(certifiedAt > 0, "the vessel certifies: " + engine.rig.coordinator.certificationRefusal(1));
        double kg = saltSolid(vessel(engine.graph()));
        assertTrue(kg > 0, "its first start made the salt");
        long base = engine.rig.stored(1).certificate().orElseThrow().baseTick();
        FluidRuntimeDiagnostics.reset(); FluidRuntimeDiagnostics.ENABLED = true;
        try {
            for (int k = 0; k < 3; k++) {
                engine.run(ElectricStores.CADENCE);
                assertTrue(engine.certified(), "cadence " + k + ": at its equilibrium the certificate stands");
                assertTrue(SoluteExchange.pending(engine.rig.stored(1).graph(), SALT).none(), "nothing pending");
            }
            assertEquals(base, engine.rig.stored(1).certificate().orElseThrow().baseTick(), "the same certificate");
            assertFalse(held(engine).exchangeDue(engine.rig.stored(1).graph()), "nothing due at its equilibrium");
            // The replay's vessel cooled below where its gases stand at K: its salt part is pending, and the certificate's test finds an exchange due (WPX-1).
            var replay = engine.rig.stored(1).graph(); var held = vessel(replay);
            var cooled = SALT.flashTP(353.15, 1.5e5 * 353.15 / 373.15, held.inventory().moles(), NOOP).withSolids(held.inventory().solids());
            var cold = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, cooled, NodeKind.RESERVOIR, held.inventory())), List.of());
            var pending = SoluteExchange.pending(cold, SALT);
            assertEquals(List.of(VESSEL), pending.solid(), "cooled, the vessel must take more salt");
            assertTrue(held(engine).exchangeDue(cold), "an exchange due on the cooled replay");
            System.out.printf(Locale.ROOT, "WP4D4_ENGINE certified at tick %d with %.6e kg of salt; kept 3 cadences; a cooled replay pending %s: an exchange due%n",
                    certifiedAt, kg, pending.solid());
        } finally { FluidRuntimeDiagnostics.ENABLED = false; FluidRuntimeDiagnostics.reset(); }
    }

    // ---------------- 8. a compound's account (WPK-2) ----------------

    private static final FluidThermodynamics OXY = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "Oxygen"));

    /**
     * A certified resting vessel of nitrogen with 1 mol of oxygen: an oxygen account set on its booked graph (by the test:
     * no record posts one yet) makes its account part pending, the coordinator wakes it, and its next start settles it.
     */
    @Test void aCertifiedVesselThatReceivesAnAccountWakesAndSettlesIt() {
        var names = OXY.components(); var n = new double[OXY.componentCount()];
        n[names.indexOf("Oxygen")] = 1; n[names.indexOf("Nitrogen")] = 1.5e5 * 10 / (FluidThermodynamics.R * 373.15) - 1;
        var engine = new Engine(OXY, new PassiveNetwork(List.of(node(VESSEL, OXY.flashTP(373.15, 1.5e5, n, NOOP), NodeKind.RESERVOIR, null)), List.of()), VESSEL);
        long certifiedAt = -1;
        for (long i = 0; i < 40_000 && certifiedAt < 0; i += ElectricStores.CADENCE) { engine.run(ElectricStores.CADENCE); if (engine.certified()) certifiedAt = engine.rig.epoch[0]; }
        assertTrue(certifiedAt > 0, "the vessel certifies: " + engine.rig.coordinator.certificationRefusal(1));
        assertTrue(SoluteExchange.pending(engine.rig.stored(1).graph(), OXY).none(), "nothing pending at rest");
        var axis = OXY.tagModel(); int account = -1;
        for (int t = 0; t < axis.tagCount(); t++) if (axis.tags().get(t).id().equals("oxygen_account")) account = t;
        double m = axis.tags().get(account).molarMass();
        var held = vessel(engine.rig.stored(1).graph());
        var kg = axis.defaults(held.inventory().moles()).kg(); kg[account][OXY.componentCount() - 1] = -.25 * m;
        var owed = new PassiveNetwork(List.of(new PassiveNetwork.Reservoir(VESSEL, 0, held.state(), NodeKind.RESERVOIR, held.inventory().withTags(axis.set(kg)))), List.of());
        var pending = SoluteExchange.pending(owed, OXY);
        assertEquals(List.of(VESSEL), pending.speciation(), "its account part is pending");
        assertTrue(held(engine).exchangeDue(owed), "its certificate's test finds the exchange due (WPX-1)");
        // Its next start settles the account: 1 mol - 0.25 mol.
        var result = new PassiveIntervalSolver(OXY).solve(owed, 5, PassiveIntervalSolver.Settings.defaults(), NOOP);
        var end = vessel(result.graph());
        assertEquals(.75, end.inventory().moles()[names.indexOf("Oxygen")], 1e-12);
        assertEquals(0, end.inventory().tags().total(account));
        System.out.printf(Locale.ROOT, "WPK2_ENGINE certified at tick %d; an account of -0.25 mol pending %s is due; settled to %.12f mol of oxygen%n",
                certifiedAt, pending.speciation(), end.inventory().moles()[names.indexOf("Oxygen")]);
    }
}
