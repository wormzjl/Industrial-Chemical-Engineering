package com.wormzjl.icheme.science.fluid.network;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.fluid.support.FluidTestSupport;
import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.material.MaterialCatalog;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.CrackingPlan;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * A warm passage's cracking term in the tag pass (batch 2026-11-16-solute-reaction-system, T3 stage 1): of {@code cracked}
 * a link carries the passage converts {@code X} and its receiver gains {@code X (m - S)}, {@code m} the carrier's mass the
 * link moved and {@code S} what it carried of the spent tags; a fixed receiver books it as {@code EXCHANGE}. The medium
 * crude's residue through a vacuum heater, 613.15 to 683.15 K in 30 s, against the plan's table (0.154 % of the stream).
 */
class PassageCrackingTest {
    private static final Runnable NOOP = () -> {};
    private static final MaterialCatalog CATALOG = MaterialCatalog.bundled();
    private static final List<String> RESIDUE = List.of("crude_pc10", "crude_pc11", "crude_pc12");
    /** The residue's mass shares by the assay (pc10 to pc12 of the medium crude), as CrackingEngineTest's tank holds them. */
    private static final double[] SHARES = {0.0892052942723466, 0.060017683174603605, 0.05300905201189427};
    private static final FluidThermodynamics MODEL = FluidTestSupport.model(CATALOG, "icheme:refinery").on(List.of("Nitrogen", "crude_pc10", "crude_pc11", "crude_pc12"));
    private static final List<Reaction> RECORDS = CATALOG.reactions();
    private static final PipeResistance.Geometry LINE = new PipeResistance.Geometry(20, .05, PipeResistance.DEFAULT_ROUGHNESS_METRES, 0);
    private static final long SUPPLY = 1, RECEIVER = 2, PIPE = 10;
    private final TagModel tags = MODEL.tagModel();
    private final CrackingPlan plan = tags.cracking();
    private final double[] mw = MODEL.molecularWeights();
    private final int cracked = tag("cracked");

    @AfterEach void counters() { SolverDiagnostics.ENABLED = false; SolverDiagnostics.reset(); }

    private int tag(String id) {
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        throw new AssertionError(id);
    }
    private static int record(String id) {
        for (int r = 0; r < RECORDS.size(); r++) if (RECORDS.get(r).id().equals(id)) return r;
        throw new AssertionError(id);
    }
    private int index(String id) { return MODEL.components().indexOf(id); }
    /** 1 m3 at {@code t}: 0.6 m3 of the residue (900 kg/m3, the assay's shares), the rest nitrogen at 20 bar. */
    private FluidThermodynamics.State residue(double t) {
        var n = new double[mw.length]; double sum = SHARES[0] + SHARES[1] + SHARES[2];
        for (int k = 0; k < 3; k++) n[index(RESIDUE.get(k))] = .6 * 900 * SHARES[k] / sum / mw[index(RESIDUE.get(k))];
        n[index("Nitrogen")] = 20e5 * .4 / (FluidThermodynamics.R * t);
        var once = MODEL.flashTP(t, 20e5, n, NOOP);
        for (int c = 0; c < n.length; c++) n[c] /= once.volume();
        return MODEL.flashTP(t, 20e5, n, NOOP);
    }
    /** A node of {@code state} at its default contents. */
    private PassiveNetwork.Reservoir node(long id, FluidThermodynamics.State state, PassiveNetwork.NodeKind kind) {
        var plain = new PassiveNetwork.Reservoir(id, 0, state, kind);
        return new PassiveNetwork.Reservoir(id, 0, state, kind, plain.inventory().withTags(tags.defaults(plain.inventory().moles())));
    }
    /** {@code mass} kg of the residue's oil over 5 s, its volume {@code volume} m³ at the donor. */
    private PipeTransfer stream(double mass, double volume, int row) {
        var rows = new double[3][mw.length]; double sum = SHARES[0] + SHARES[1] + SHARES[2];
        for (int k = 0; k < 3; k++) rows[row][index(RESIDUE.get(k))] = mass * SHARES[k] / sum / mw[index(RESIDUE.get(k))];
        var volumes = new double[3]; volumes[row] = volume;
        return new PipeTransfer(PIPE, new PipeTransfer.Stream(mass, rows, volumes), new PipeTransfer.Stream(0, new double[3][mw.length], new double[3]));
    }
    private static PassiveIntervalSolver.Result result(PassiveNetwork graph, List<PipeTransfer> transfers) {
        int pipes = graph.pipes().size();
        return new PassiveIntervalSolver.Result(graph, 5, new double[pipes], 1, 0, 0, List.of(), Map.of(), Collections.nCopies(pipes, FlowControl.Mode.PASSIVE), new double[pipes], new double[pipes], transfers);
    }
    /** The lumped share of carrier {@code c} (plan 7.1): Simpson's mean of the law's rate at the ends and the middle, over {@code tau}. */
    private double share(int c, double in, double out, double tau) {
        double k = (plan.rate(c, in) + 4 * plan.rate(c, (in + out) / 2) + plan.rate(c, out)) / 6;
        return Reaction.passage(k, tau);
    }

    /**
     * T3 stage 1 test: the residue from a supply at 613.15 K into a vessel at 683.15 K, 30 s in the passage. The receiver
     * gains {@code X_c (m_c - S_c)} of cracked per carrier to 1e-12, {@code S_c} what the supply gave of the four spent tags;
     * the ledger books it as made; the share of the stream against the plan's plug (0.154 %, within 5 %: Simpson's mean is 1.0481 times the
     * exact mean here; the lumped form's own number printed); a void receiver books the same as an exchange.
     */
    @Test void aWarmPassagePostsItsSharesOfTheReactingFlowAsCrackedAtItsReceiver() {
        double in = 613.15, out = 683.15, tau = 30, mass = 100;
        var supply = node(SUPPLY, residue(in), PassiveNetwork.NodeKind.GENERATOR);
        for (var kind : new PassiveNetwork.NodeKind[]{PassiveNetwork.NodeKind.RESERVOIR, PassiveNetwork.NodeKind.VOID}) {
            var receiver = node(RECEIVER, residue(out), kind);
            var pipe = new PassiveNetwork.Pipe(PIPE, 0, 1, LINE);
            var graph = new PassiveNetwork(List.of(supply, receiver), List.of(pipe));
            // The stream's volume at the donor sets tau: the passage's volume over its volume flow.
            var transfer = stream(mass, pipe.volume() / tau * 5, 0);
            var terms = new java.util.ArrayList<TagPlan.Crack>();
            var x = new double[mw.length];
            for (String id : RESIDUE) { int c = index(id); x[c] = share(c, in, out, tau); terms.add(new TagPlan.Crack(record("thermal_cracking"), c, x[c])); }
            var passages = TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(PIPE, terms));
            SolverDiagnostics.reset(); SolverDiagnostics.ENABLED = true;
            var applied = TagTransport.run(tags, graph, result(graph, List.of(transfer)), passages);
            assertEquals(3, SolverDiagnostics.crackingPassageTerms.sum(), "one passage term per cut");
            SolverDiagnostics.ENABLED = false;
            var moved = transfer.forward().phaseMoles()[0];
            double total = 0, maltenes = 0;
            for (String id : RESIDUE) {
                int c = index(id);
                // What the link carried of the spent tags: what the supply gave of them (the pass books it as entered there;
                // the spent tags are dissolved, so they move with the liquid's share, the cut's mass with the whole flow's).
                double s = 0;
                for (var b : applied.result().tagBoundaries()) if (b.nodeId() == SUPPLY && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE && b.direction() == 1)
                    for (int t : plan.spent()) s += b.kg().get(t, c);
                double expected = x[c] * (moved[c] * mw[c] - s);
                double got;
                if (kind == PassiveNetwork.NodeKind.VOID) {
                    got = 0;
                    for (var b : applied.result().tagBoundaries()) if (b.nodeId() == RECEIVER && b.kind() == ConservativeTransport.BoundaryTransfer.Kind.EXCHANGE && b.direction() == -1) got += b.kg().get(cracked, c);
                } else got = applied.result().graph().reservoirs().get(1).inventory().tags().get(cracked, c) - receiver.inventory().tags().get(cracked, c);
                assertEquals(expected, got, 1e-12 * expected, id + " (" + kind + "): X (m - S)");
                total += got; maltenes += moved[c] * mw[c] - s;
            }
            assertEquals(total, applied.made()[cracked], 1e-12 * total, "the ledger books the passage's cracked as made");
            double percent = 100 * total / mass;
            System.out.printf(Locale.ROOT, "T3_WARM vacuum heater %.2f to %.2f K, %.0f s (%s receiver): cracked %.4f %% of the stream (the plug: 0.154 %%), maltenes %.4f %% of it; X pc10 %.5e, pc11 %.5e, pc12 %.5e%n",
                    in, out, tau, kind, percent, 100 * maltenes / mass, x[index("crude_pc10")], x[index("crude_pc11")], x[index("crude_pc12")]);
            // Simpson's mean of an Arrhenius rate on a linear rise is 1.0481 times the exact mean at 613.15 to 683.15 K (the rate
            // rises 68-fold; 1.016 at the visbreaker's ends), so the lumped form stands 4.8 % above the plug here: 0.007 % of the
            // stream. The warm form only stands below 1 % per pass; a pass above that is the plug's.
            assertEquals(.154, percent, .05 * .154, "the lumped form within 5 % of the plug");
        }
    }

    /** What a link carries of cracked converts by {@code X} on its way: the receiver gets {@code x (1 - X) + X (m - S)}. */
    @Test void crackedAlreadyCarriedIsNotCrackedAgain() {
        double in = 653.15, out = 683.15, tau = 30, mass = 100, carried = .7;
        int c = index("crude_pc12");
        var cold = residue(in);
        var plain = new PassiveNetwork.Reservoir(SUPPLY, 0, cold, PassiveNetwork.NodeKind.RESERVOIR);
        var kg = tags.defaults(plain.inventory().moles()).kg();
        kg[cracked][c] = carried;
        var donor = new PassiveNetwork.Reservoir(SUPPLY, 0, cold, PassiveNetwork.NodeKind.RESERVOIR, plain.inventory().withTags(TagSet.of(kg, mw.length)));
        var receiver = node(RECEIVER, residue(out), PassiveNetwork.NodeKind.RESERVOIR);
        var pipe = new PassiveNetwork.Pipe(PIPE, 0, 1, LINE);
        var graph = new PassiveNetwork(List.of(donor, receiver), List.of(pipe));
        var transfer = stream(mass, pipe.volume() / tau * 5, 0);
        double x = share(c, in, out, tau);
        var passages = TagPlan.of(RECORDS, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(PIPE, List.of(new TagPlan.Crack(record("thermal_cracking"), c, x))));
        var applied = TagTransport.run(tags, graph, result(graph, List.of(transfer)), passages);
        var moved = transfer.forward().phaseMoles()[0][c];
        // The donor gains nothing and loses only what the link carries: each tag's start less its end is what the link carried.
        var end = applied.result().graph().reservoirs().get(0).inventory().tags();
        double s = 0;
        for (int t : plan.spent()) s += kg[t][c] - end.get(t, c);
        double donorLeft = end.get(cracked, c), xCarried = carried - donorLeft;
        double expected = xCarried * (1 - x) + x * (moved * mw[c] - s);
        double got = applied.result().graph().reservoirs().get(1).inventory().tags().get(cracked, c) - receiver.inventory().tags().get(cracked, c);
        assertEquals(expected, got, 1e-12 * expected, "x (1 - X) + X (m - S)");
        double net = applied.made()[cracked] - applied.used()[cracked];
        assertEquals(carried + net, donorLeft + applied.result().graph().reservoirs().get(1).inventory().tags().total(cracked) - receiver.inventory().tags().total(cracked), 1e-12 * carried, "cracked closes over the pass and the ledger");
    }
}
