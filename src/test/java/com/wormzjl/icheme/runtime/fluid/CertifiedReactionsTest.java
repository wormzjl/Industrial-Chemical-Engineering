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

        // The slices: the same vessel solved from the base in 30 s intervals.
        var slices = new TreeMap<Integer, TagSet>();
        var graph = certificate.interval().result().graph();
        double firstBySlices = -1;
        for (int step = 1; step <= 1200; step++) {
            graph = solve(graph, 30, plan).graph();
            var now = held(graph, VESSEL);
            if (firstBySlices < 0 && now.total(coke) > k0) firstBySlices = step * .5;
            if (step == 76 || step == 90 || step == 1200) slices.put(step / 2, now);
        }
        var rows = new StringBuilder();
        for (int minutes : new int[]{38, 45, 600}) {
            SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
            var cert = held(certificate.graphAt(certificate.baseTick() + ticks(60.0 * minutes)), VESSEL);
            long passes = SolverDiagnostics.tagPasses.sum(); SolverDiagnostics.ENABLED = false;
            var slice = slices.get(minutes);
            rows.append(String.format(Locale.ROOT, "%n  %3d min (%d passes): asphaltenes %.4f / %.4f, resins %.4f / %.4f, cores %.4f / %.4f, coke %.5f / %.5f kg/kg (slices / certificate)",
                    minutes, passes, slice.total(asphaltenes) / oil, cert.total(asphaltenes) / oil, slice.total(resins) / oil, cert.total(resins) / oil,
                    slice.total(cores) / oil, cert.total(cores) / oil, slice.total(coke) / oil, cert.total(coke) / oil));
            for (int tag : new int[]{asphaltenes, resins, cores, coke})
                assertEquals(slice.total(tag), cert.total(tag), .05 * a0, minutes + " min, " + tags.tags().get(tag).id() + rows);
            assertBalanced(cert, a0, r0, c0, k0, minutes + " min");
        }
        double first = -1;
        for (double minutes = 30; minutes <= 50 && first < 0; minutes += .5) {
            var cert = held(certificate.graphAt(certificate.baseTick() + ticks(60 * minutes)), VESSEL);
            assertBalanced(cert, a0, r0, c0, k0, minutes + " min");
            if (cert.total(coke) > k0) first = minutes;
        }
        System.out.println("WP4R2_REST first coke by slices " + firstBySlices + " min, on the certificate " + first + " min" + rows);
        assertTrue(first >= 36 && first <= 42, "first coke on the certificate after " + first + " min" + rows);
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
}
