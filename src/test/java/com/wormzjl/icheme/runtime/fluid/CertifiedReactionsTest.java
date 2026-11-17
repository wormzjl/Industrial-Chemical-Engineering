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
}
