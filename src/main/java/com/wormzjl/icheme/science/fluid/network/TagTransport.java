package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.linalg.SparseLuSolver;
import com.wormzjl.icheme.science.fluid.linalg.SparseMatrix;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.state.SolidInventory;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.reaction.TagPlan;
import com.wormzjl.icheme.science.solute.TagKind;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.*;

/**
 * The tag pass of a solved interval (batch 2026-11-16-solute-reaction-system, plan sections 5.4 and 6, WP2 decisions D-a to
 * D-f): moves every stock's solute amounts by what the pipes moved ({@link PipeTransfer}), by phase and compound, books what
 * crossed the island's boundary and strands a dissolved tag whose carrier lost its liquid. Tags have no physical effect, so
 * the step's Newton, its booking and the certificates never see them; the pass runs once per interval, after
 * {@link PassiveIntervalSolver#solve}, never per step.
 *
 * <p><b>The law.</b> Per carrier {@code c} and scope (every phase, the liquids, or row by row the liquids where the node has
 * them and else the gas), an implicit donor: of what node {@code i} had and received, {@code A_i}, it keeps
 * {@code N_i / S_i}, sends {@code O_ij / S_i} to {@code j} and loses {@code E_i / S_i} to its boundaries, with
 * {@code S_i = N_i + sum_j O_ij + E_i} (its end moles, what its pipes moved out and what its boundaries removed, of the
 * carrier in that scope). {@code A_i = b_i + sum_k g_ki A_k}, {@code b_i} its start amount, what a boundary added at the
 * default contents and what the fixed nodes supplied. The matrix {@code I - G^T} is an M-matrix: every amount stays at or
 * above 0, the sum is exact by construction, and the result is stable at any interval length. A node whose scope holds and
 * moved nothing ({@code S_i = 0}) keeps what it has (a vessel's dry residue), and a junction then passes it with its total
 * flow over every compound and phase.</p>
 *
 * <p><b>Transformations</b> (WP4a, decisions D-r1 to D-r8): a {@link TagPlan} adds to a tag's node row the loss
 * {@code R_i = k dt N_i} (the node transforms {@code R_i / S_i} of what it had and received, {@code S_i} including
 * {@code R_i}: at steady through-flow the stirred vessel's {@code k tau / (1 + k tau)}) and converts the share {@code X}
 * of what a link carries; the products are sources of the made tags in the same pass, solved after the tags they are made
 * from. The at-once records settle on the end amounts after the solve. With the empty plan the pass is the one of WP2.</p>
 *
 * <p><b>The speciation exchange</b> (WP4b-2, plan 7.4): a vessel's {@link BoundaryTransfer.Kind#AQUEOUS} transfer, the
 * fluid's change at the interval's start ({@link AqueousExchange}), is booked mole for mole on the ion tags of the model's
 * water chemistry before the transport: a compound's {@code dn} moves {@code -dn M} kg of its ion tag, all of it to the
 * water carrier where the vessel holds free water (the ions on a cut moved there with it), from every carrier in proportion
 * where it holds none (every ion back to the compound). The moves are booked as {@code AQUEOUS} at the vessel, +1 into the
 * tags and -1 out of them, so per record the fluid's moles and the tag's kg over its molar mass sum to 0; the parts that move
 * other tags (an account, a solid, a crack) do the same as {@code SOLUTE}. It is no removal: what the fluid gains is no boundary at the default contents.</p>
 *
 * <p>Two layers: a core on plain arrays ({@link #solve}, {@link #strand}) and the adapter {@link #apply}, which reads the
 * graphs and the result.</p>
 */
public final class TagTransport {
    private TagTransport() {}

    /**
     * What crossed the island's boundary of the tags over the interval: at node {@code nodeId} (a vessel or junction a
     * boundary of {@code kind} acted on, or a fixed node a pipe joins: {@link BoundaryTransfer.Kind#EXCHANGE}), {@code kg}
     * on the model's tag axis, positive, {@code direction} +1 entered and -1 left.
     */
    public record Boundary(long nodeId, BoundaryTransfer.Kind kind, TagSet kg, int direction) {
        public Boundary {
            Objects.requireNonNull(kind); Objects.requireNonNull(kg);
            if (direction != 1 && direction != -1) throw new IllegalArgumentException("direction: +1 entered or -1 left");
        }
    }

    /**
     * The carrier's moles of every phase, of the liquids (oil and aqueous), of the gas, and of the free water (WP6 P3a: the
     * water carrier's aqueous liquid where the node holds water in an aqueous phase, else its liquid; every other carrier's
     * liquid). An ion is dissolved in free water: the water dissolved in the oil is single molecules and carries none.
     */
    static final int ALL = 0, LIQUID = 1, GAS = 2, FREE = 3;
    /** The removal kinds a boundary can book against a vessel or junction, in this order in {@link Rows#removed}. A take's
     * {@code MINT} record (owner, 2026-11-29) removes the placeholder's ambient whole, in every scope, as a flush does, and
     * what it adds carries what arrives at the junction ({@link Rows#filled}; fault 15 of batch
     * 2026-12-23-test-world-hydroprocessing). Every other boundary's positive amounts, a blanket's gas, an atmosphere's
     * air and what a contact's solvent gives, hold the model's default contents. A contact's solvent takes from the gas, and what drains to its
     * sump is liquid ({@link ContactExchange}). */
    static final List<BoundaryTransfer.Kind> REMOVALS = List.of(BoundaryTransfer.Kind.EXCHANGE, BoundaryTransfer.Kind.FLUSH,
            BoundaryTransfer.Kind.VENT, BoundaryTransfer.Kind.SPILL, BoundaryTransfer.Kind.ATMOSPHERE, BoundaryTransfer.Kind.MINT,
            BoundaryTransfer.Kind.CONTACT, BoundaryTransfer.Kind.DRAIN);

    // ---------------------------------------------------------------------------------------------------------------
    // The core, on plain arrays.

    /**
     * One (carrier, scope) system: {@code nodes} nodes, {@code fixed} and {@code junction} by node; {@code held[i]} the
     * carrier's moles at the end, {@code removed[k][i]} what boundaries of removal kind {@code k} ({@link #REMOVALS}) took;
     * directed links {@code donor[l] -> receiver[l]} that moved {@code moved[l]}; and the same three over every compound and
     * phase ({@code heldTotal}, {@code removedTotal}, {@code movedTotal}), read only for a junction whose scope holds and
     * moved nothing. Links from a fixed donor are not read: what it supplies is in the caller's right-hand side.
     * {@code outgoing[i]}: the links whose donor is {@code i}, in ascending index ({@link #outgoing}), so the pass is linear
     * in the links. {@code loss[i]} (WP4a, D-r1): the node's transformation term {@code R_i = k dt N_i} in the carrier's
     * moles, added to {@code S_i}; {@code conversion[l]} (D-r2): the share {@code X} in [0, 1] of what link {@code l}
     * carries that arrives as product; null for none, and then every operation and its order are those of WP2.
     * {@code filled[i]}, 0 at every other node (null: at all), is a junction that first filled in the interval: its fill over the
     * moles that arrived. Its fill is more of the streams that reached it: what a link brings with
     * the carrier counts once and that many times more, so the fill's content per mole of carrier is the arriving streams' mean, and what it
     * added ({@code filled} times what arrived) is the {@code MINT} record's: kept as that share, for one of 1e-14 beside the 1 is
     * a percent of rounding (NETWORK_FAULTS_REVIEW.md, section 45). What the node held, what was made or booked
     * in it and what a link brings without the carrier (a dry residue passed on with the total flow) count once: next to
     * nothing may arrive, and the number has no bound (NETWORK_FAULTS_REVIEW.md, section 13).
     */
    record Rows(int nodes, boolean[] fixed, boolean[] junction, double[] held, double[][] removed, int[] donor, int[] receiver,
                double[] moved, double[] heldTotal, double[][] removedTotal, double[] movedTotal, int[][] outgoing, double[] loss, double[] conversion, double[] filled) {
        /** The rows without transformations. */
        Rows(int nodes, boolean[] fixed, boolean[] junction, double[] held, double[][] removed, int[] donor, int[] receiver,
             double[] moved, double[] heldTotal, double[][] removedTotal, double[] movedTotal, int[][] outgoing) {
            this(nodes, fixed, junction, held, removed, donor, receiver, moved, heldTotal, removedTotal, movedTotal, outgoing, null, null, null);
        }
        /** The rows with {@code outgoing} derived from {@code donor}. */
        Rows(int nodes, boolean[] fixed, boolean[] junction, double[] held, double[][] removed, int[] donor, int[] receiver,
             double[] moved, double[] heldTotal, double[][] removedTotal, double[] movedTotal) {
            this(nodes, fixed, junction, held, removed, donor, receiver, moved, heldTotal, removedTotal, movedTotal, TagTransport.outgoing(nodes, donor));
        }
    }

    /** The share of the amounts a system moves under which an amount is none: the rounding of its solve. */
    private static final double NOTHING = 1e-12;
    /**
     * Whether a first fill of {@code mint} mol of a carrier takes {@code minted} kg of a tag that are more than the {@code richest} kg/mol of the streams that brought it give:
     * a defect. An excess that is {@link #NOTHING} beside the {@code arrived} kg is none.
     */
    static boolean overRichest(double minted, double mint, double richest, double arrived) {
        return minted > mint * richest * (1 + 1e-9) + NOTHING * arrived;
    }

    /** Each node's outgoing links: the indices of {@code donor} that name it, in ascending order. */
    static int[][] outgoing(int nodes, int[] donor) {
        var count = new int[nodes];
        for (int i : donor) count[i]++;
        var out = new int[nodes][];
        for (int i = 0; i < nodes; i++) out[i] = new int[count[i]];
        var filled = new int[nodes];
        for (int l = 0; l < donor.length; l++) out[donor[l]][filled[donor[l]]++] = l;
        return out;
    }

    /**
     * The solution of one system for several tags: {@code end[t][i]} each non-fixed node's amount at the end (0 at a fixed
     * node), {@code toFixed[t][l]} what link {@code l} delivered to a fixed receiver (left there), {@code left[t][k][i]} what
     * the boundaries of removal kind {@code k} took at node {@code i}, {@code roundoff[t][i]} what a vanishing negative amount
     * set to 0 added (booked as entered at the node); {@code factored} whether the system needed a factorization.
     * {@code reacted[t][i] = A_i R_i / S_i}, what node {@code i} transformed, and {@code converted[t][l] = A_i share_l X_l},
     * what link {@code l} delivered to its receiver as product (WP4a); null where the rows have no loss or no conversion.
     * {@code passed[t][l] = A_i share_l}, what link {@code l} carried of the tag from a donor {@code i} that is not fixed
     * (WP4d-2), 0 from a fixed one. {@code minted[t][i]} what a first fill added at junction {@code i}; null without one.
     */
    record Solved(double[][] end, double[][] toFixed, double[][][] left, double[][] roundoff, boolean factored, double[][] reacted, double[][] converted, double[][] passed, double[][] minted) {}

    /**
     * Solves {@code (I - G^T) A = b[t]} for every tag {@code t} of the system with one factorization (none where no link joins
     * two non-fixed nodes: then {@code A = b}), and books the end amounts, the deliveries to fixed nodes and the boundary
     * removals. A negative {@code A_i} below {@code -1e-12} of the largest {@code |b|} is a defect
     * ({@link IllegalStateException} naming {@code what}); a smaller one is set to 0 and the amount that creates booked as
     * entered at the node ({@code roundoff}), so the balance stays closed. A row {@code t} with {@code signed[t]} (an account,
     * WP4d-1) is linear in its right-hand side, a debt included: its amounts are taken as solved, never set to 0 or booked
     * as roundoff ({@code signed} null: none). {@code factors} keeps the LU storage and ordering of the systems of one pass:
     * its carriers and tag classes share a few patterns, those of the links their scope moves on.
     */
    static Solved solve(Rows rows, double[][] b, String what, boolean[] signed, ConservativeTransport.Workspace factors) {
        int n = rows.nodes(), links = rows.donor().length, kinds = rows.removed().length;
        var keep = new double[n]; var share = new double[links]; var lost = new double[kinds][n]; var outgoing = rows.outgoing();
        double[] loss = rows.loss(), conversion = rows.conversion(), reactShare = loss == null ? null : new double[n];
        for (int i = 0; i < n; i++) {
            if (rows.fixed()[i]) continue;
            double s = rows.held()[i];
            for (int l : outgoing[i]) s += rows.moved()[l];
            for (int k = 0; k < kinds; k++) s += rows.removed()[k][i];
            if (s > 0) {
                // D-r1: the loss joins S_i only where the scope holds or moved something.
                if (loss != null && loss[i] > 0) { s += loss[i]; reactShare[i] = loss[i] / s; }
                keep[i] = rows.held()[i] / s;
                for (int l : outgoing[i]) share[l] = rows.moved()[l] / s;
                for (int k = 0; k < kinds; k++) lost[k][i] = rows.removed()[k][i] / s;
                continue;
            }
            // Nothing of the scope here: a vessel keeps it (dry residue); a junction passes it with its total flow.
            double total = 0;
            if (rows.junction()[i]) {
                total = rows.heldTotal()[i];
                for (int l : outgoing[i]) total += rows.movedTotal()[l];
                for (int k = 0; k < kinds; k++) total += rows.removedTotal()[k][i];
            }
            if (!(total > 0)) { keep[i] = 1; continue; }
            keep[i] = rows.heldTotal()[i] / total;
            for (int l : outgoing[i]) share[l] = rows.movedTotal()[l] / total;
            for (int k = 0; k < kinds; k++) lost[k][i] = rows.removedTotal()[k][i] / total;
        }
        // D-r2: a link passes g (1 - X) as the tag; the converted part g X reaches the receiver as product.
        double[] convertShare = null;
        if (conversion != null) {
            convertShare = new double[links]; var passed = new double[links];
            for (int l = 0; l < links; l++) { convertShare[l] = share[l] * conversion[l]; passed[l] = share[l] - convertShare[l]; }
            share = passed;
        }
        // A first fill: what a link brings with the carrier arrives once and once more for every part of the fill it is.
        var filled = rows.filled(); double[] brings = share;
        if (filled != null) {
            brings = share.clone();
            for (int l = 0; l < links; l++) if (rows.moved()[l] > 0) brings[l] *= 1 + filled[rows.receiver()[l]];
        }
        // The matrix by columns: column i holds 1 on its diagonal and -g_ij in row j for each link of outgoing[i] to a
        // non-fixed j, rows ascending, the shares of links to one row added in link order.
        boolean coupled = false;
        for (int i = 0; i < n && !coupled; i++) {
            if (rows.fixed()[i]) continue;
            for (int l : outgoing[i]) if (!rows.fixed()[rows.receiver()[l]] && brings[l] != 0) { coupled = true; break; }
        }
        int tags = b.length;
        double[][] amounts;
        if (!coupled || tags == 0) {
            amounts = new double[tags][];
            for (int t = 0; t < tags; t++) amounts[t] = b[t].clone();
        } else {
            int[] offsets = new int[n + 1], at = new int[n + links], picked = new int[links]; double[] values = new double[at.length]; int next = 0;
            for (int i = 0; i < n; i++) {
                int m = 0;
                if (!rows.fixed()[i]) for (int l : outgoing[i]) if (!rows.fixed()[rows.receiver()[l]] && brings[l] != 0) picked[m++] = l;
                // A stable insertion sort by receiver: the links to one row stay in ascending link order.
                for (int a = 1; a < m; a++) {
                    int l = picked[a], row = rows.receiver()[l], k = a - 1;
                    while (k >= 0 && rows.receiver()[picked[k]] > row) { picked[k + 1] = picked[k]; k--; }
                    picked[k + 1] = l;
                }
                boolean diagonal = false;
                for (int a = 0; a < m; ) {
                    int row = rows.receiver()[picked[a]];
                    if (!diagonal && i < row) { at[next] = i; values[next++] = 1; diagonal = true; }
                    double value = -brings[picked[a++]];
                    while (a < m && rows.receiver()[picked[a]] == row) value += -brings[picked[a++]];
                    at[next] = row; values[next++] = value;
                }
                if (!diagonal) { at[next] = i; values[next++] = 1; }
                offsets[i + 1] = next;
            }
            at = Arrays.copyOf(at, next); values = Arrays.copyOf(values, next);
            try {
                amounts = factors.factor(SparseMatrix.adopting(n, offsets, at, values)).solveMultiple(b, SparseLuSolver.Verification.UNTIL_VERIFIED);
            } catch (SparseLuSolver.SolveFailure failure) {
                throw new IllegalStateException("Tag transport of " + what + " failed: " + failure.getMessage(), failure);
            }
        }
        var end = new double[tags][n]; var toFixed = new double[tags][links]; var left = new double[tags][kinds][n]; var roundoff = new double[tags][n];
        var reacted = loss == null ? null : new double[tags][n]; var converted = conversion == null ? null : new double[tags][links];
        var passed = new double[tags][links]; var minted = filled == null ? null : new double[tags][n];
        for (int t = 0; t < tags; t++) {
            double largest = 0;
            for (double value : b[t]) largest = Math.max(largest, Math.abs(value));
            var a = amounts[t]; boolean debt = signed != null && signed[t];
            for (int i = 0; i < n; i++) {
                if (rows.fixed()[i]) { a[i] = 0; continue; }
                // An account's negative amount is a debt it carries (WP4d-1): no roundoff, no flush.
                if (debt) continue;
                if (!(a[i] >= 0)) {
                    if (!(a[i] >= -NOTHING * largest)) throw new IllegalStateException("Tag transport of " + what + ": node " + i + " ends with " + a[i] + " kg, below -1e-12 of " + largest);
                    // The node's bookings at 0 instead of a[i]: what its non-fixed receivers got from it stays in their
                    // amounts, so the stocks gain -a[i] times the share not sent to them; booked as entered here.
                    double inside = 0;
                    for (int l : outgoing[i]) if (!rows.fixed()[rows.receiver()[l]]) inside += brings[l];
                    roundoff[t][i] = -a[i] * Math.max(0, 1 - inside);
                    a[i] = 0;
                }
            }
            for (int i = 0; i < n; i++) {
                if (rows.fixed()[i]) continue;
                end[t][i] = a[i] * keep[i];
                for (int k = 0; k < kinds; k++) left[t][k][i] = a[i] * lost[k][i];
                if (reacted != null) reacted[t][i] = a[i] * reactShare[i];
            }
            for (int l = 0; l < links; l++) {
                int i = rows.donor()[l], j = rows.receiver()[l];
                if (!rows.fixed()[i]) passed[t][l] = a[i] * share[l];
                if (!rows.fixed()[i] && rows.fixed()[j]) toFixed[t][l] = a[i] * share[l];
                if (converted != null && !rows.fixed()[i]) converted[t][l] = a[i] * convertShare[l];
                if (minted != null && rows.moved()[l] > 0 && !rows.fixed()[i] && !rows.fixed()[j]) minted[t][j] += a[i] * share[l] * filled[j];
            }
        }
        return new Solved(end, toFixed, left, roundoff, coupled && tags > 0, reacted, converted, passed, minted);
    }

    /**
     * Stranding in one vessel (plan 5.4, decision D-e): each {@link TagKind.TagClass#DISSOLVED} tag stranded
     * {@link TagKind.Stranded#HEAVIEST_CUT} or {@link TagKind.Stranded#WATER} on a carrier {@code c} with an amount above 0
     * and no liquid moles {@code liquid[c]} moves to its target: the compound with the largest
     * {@link TagModel#cutLowerKelvinAt} (ties: the higher index) among those that carry the tag and hold liquid, or the water
     * where it carries the tag and holds liquid. Without a target it stays. {@code tags[t][c]} is changed in place.
     * <p>The re-spread (CONTENTS_DISPLAY_REVIEW.md): a tag stranded on the heaviest cut and spread
     * {@link TagKind.Distribution#HOLDUP} (salt, hydrolysable chloride) that is no account pools its amounts on every cut and
     * on every carrier with no liquid, and spreads the pool over the cuts that carry it and hold liquid by their liquid mass
     * times their holdup weight ({@link TagModel#cutWeights}, {@link TagModel#spread}): the oil phase as a whole carries it, as at the crude's
     * entry. The water's amount stays while the water holds liquid (the brine), as does a pure compound's that holds liquid;
     * a debt never enters the pool. With no such cut nothing moves. {@code weight} is a scratch row of the carriers' length.
     */
    static void strand(TagModel model, double[][] tags, double[] liquid) { strand(model, tags, liquid, new double[liquid.length]); }

    static void strand(TagModel model, double[][] tags, double[] liquid, double[] weight) {
        int water = model.water();
        for (int t = 0; t < model.tagCount(); t++) {
            var kind = model.tags().get(t);
            if (kind.tagClass() != TagKind.TagClass.DISSOLVED || kind.stranded() == TagKind.Stranded.STAY) continue;
            int target = -1;
            if (kind.stranded() == TagKind.Stranded.WATER) target = model.carriesAt(t, water) && liquid[water] > 0 ? water : -1;
            else target = model.heaviestCut(t, liquid);
            if (target < 0) continue;
            if (kind.stranded() == TagKind.Stranded.HEAVIEST_CUT && kind.distribution() == TagKind.Distribution.HOLDUP && !model.accountAt(t)) {
                double pool = 0;
                for (int c = 0; c < liquid.length; c++) {
                    double a = tags[t][c];
                    if (!(a > 0) || (Double.isNaN(model.cutLowerKelvinAt(c)) && liquid[c] != 0)) continue;
                    pool += a; tags[t][c] = 0;
                }
                model.cutWeights(t, liquid, weight);
                if (pool > 0) TagModel.spread(pool, weight, tags[t]);
                // What is left on a carrier with no liquid is a debt: it strands below as before.
            }
            for (int c = 0; c < liquid.length; c++) {
                // A debt on an account strands as an amount does (WP4d-1): it rides its tag's carrier.
                if (c == target || tags[t][c] == 0 || liquid[c] != 0) continue;
                tags[t][target] += tags[t][c]; tags[t][c] = 0;
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The adapter.

    /** {@link #apply(TagModel, PassiveNetwork, PassiveIntervalSolver.Result, TagPlan)} with the empty plan. */
    public static PassiveIntervalSolver.Result apply(TagModel model, PassiveNetwork initial, PassiveIntervalSolver.Result result) {
        return apply(model, initial, result, TagPlan.EMPTY);
    }

    /**
     * The interval's result with its tags moved and transformed by {@code plan} over the interval's length
     * {@code result.advancedSeconds()}: each non-fixed node's inventory {@code withTags} its end amounts, and
     * {@code tagBoundaries} what entered and left. The start amounts are read from {@code initial} by node id (D-c), a
     * {@code null} stock at its defaults. Returns {@code result} itself, after one loop over the nodes, when no node of
     * {@code initial} holds tags, no boundary is an exchange and {@code plan} has no burn. With {@link TagPlan#EMPTY} the pass is the one of WP2, bit for bit.
     */
    public static PassiveIntervalSolver.Result apply(TagModel model, PassiveNetwork initial, PassiveIntervalSolver.Result result, TagPlan plan) {
        return run(model, initial, result, plan).result();
    }

    /**
     * A pass's result and what its transformations used and made, per tag in kg (both null for a skipped pass): the balance
     * of every tag is {@code start + entered + made = end + left + used}.
     */
    record Applied(PassiveIntervalSolver.Result result, double[] used, double[] made) {}

    /**
     * The pass ({@link #apply(TagModel, PassiveNetwork, PassiveIntervalSolver.Result, TagPlan)}) with its ledger. With a plan
     * (decisions D-r1 to D-r7): first every tag with a term, in the records' order ({@link Reaction#order}), each in its own
     * system per carrier (its loss {@code k dt N_i} on its node rows, its conversion on its links), the products it makes
     * left as sources of the made tags at the node or the receiver; then every other tag shared per carrier and class as
     * without a plan, the sources in its right-hand side; then the at-once records on their nodes' end amounts; then the
     * stranding.
     */
    /**
     * {@code minted} with the contents of what a mint's balance brought its junctions (fault 15 of batch
     * 2026-12-23-test-world-hydroprocessing): the balance's {@code flows} (kg/s by pipe, NaN where they balance nothing), each a
     * stream of its donor's end, pass once through the junctions {@code graph} came without a buffer for, every one filled by what
     * arrives, so its contents per mole of carrier are the arriving streams' mean. Its vessels and its other junctions give their
     * own. A junction no balanced flow reaches (a line at rest on its supply, a set that did not converge) holds what it is joined
     * to, hop by hop, equal shares of each, as its fluid does ({@link BalanceStart#supplierSeeds}): nothing comes through a connection of
     * {@code shut}. A placeholder keeps the defaults. Nothing is booked (D46).
     */
    static PassiveNetwork minted(FluidThermodynamics thermo, PassiveNetwork graph, PassiveNetwork minted, double[] flows, boolean[] shut) {
        if (graph.reservoirs().stream().allMatch(node -> node.inventory().tags() == null)) return minted;
        int n = graph.reservoirs().size();
        var reached = new boolean[n]; var filling = new boolean[n]; var pipes = minted.pipes(); var nodes = minted.reservoirs(); flows = flows.clone();
        for (int i = 0; i < n; i++) { filling[i] = PassiveNetwork.unsized(graph.reservoirs().get(i)) && !nodes.get(i).inventory().placeholder(); reached[i] = !filling[i] && !nodes.get(i).inventory().placeholder(); }
        for (int e = 0; e < flows.length; e++) if (Math.abs(flows[e]) > 0) reached[flows[e] > 0 ? pipes.get(e).second() : pipes.get(e).first()] = true;
        for (boolean grew = true; grew; ) {
            grew = false; var next = reached.clone();
            for (int e = 0; e < flows.length; e++) {
                if (Math.abs(flows[e]) > 0 || shut[e]) continue;
                int a = pipes.get(e).first(), b = pipes.get(e).second(); boolean forward = reached[a] && !reached[b] && filling[b], back = reached[b] && !reached[a] && filling[a];
                if (!forward && !back || !PassiveStepSolver.boundaryAllowed(minted, pipes.get(e), forward ? 1 : -1)) continue;
                flows[e] = forward ? 1 : -1; next[forward ? b : a] = grew = true;
            }
            reached = next;
        }
        var start = new ArrayList<PassiveNetwork.Reservoir>(n); var end = new ArrayList<PassiveNetwork.Reservoir>(n); var fills = new ArrayList<BoundaryTransfer>();
        for (int i = 0; i < n; i++) {
            var node = nodes.get(i); var held = node.inventory();
            if (!filling[i] || !reached[i]) {
                var port = node.fixed() ? node : new PassiveNetwork.Reservoir(node.id(), node.elevation(), node.state(), PassiveNetwork.NodeKind.PORT, held);
                start.add(port); end.add(port);
                continue;
            }
            start.add(new PassiveNetwork.Reservoir(node.id(), node.elevation(), node.state(), node.kind(), held.with(new double[held.moles().length], 0, SolidInventory.EMPTY)));
            end.add(node);
            fills.add(new BoundaryTransfer(node.id(), held.moles(), 0, SolidInventory.EMPTY, 0, BoundaryTransfer.Kind.MINT));
        }
        if (fills.isEmpty()) return minted;
        var streams = new ArrayList<PipeTransfer>(flows.length);
        for (int e = 0; e < flows.length; e++) {
            if (!(Math.abs(flows[e]) > 0)) continue;
            var pipe = pipes.get(e); boolean forward = flows[e] > 0; var donor = nodes.get(forward ? pipe.first() : pipe.second());
            var stream = PortStreams.endStream(thermo, donor.state(), PortEnd.of(donor, forward ? pipe.firstPort() : pipe.secondPort(), pipe));
            // A moment of the flow: against it every buffer is large, so what a junction passes on is its mean whatever the balance leaves open.
            if (stream != null) streams.add(PipeTransfer.of(pipe.id(), stream, Math.abs(flows[e]) * MOMENT, forward));
        }
        var filled = apply(thermo.tagModel(), new PassiveNetwork(start, pipes), new PassiveIntervalSolver.Result(new PassiveNetwork(end, pipes), MOMENT, new double[pipes.size()], 0, 0, 0,
                fills, Map.of(), List.of(), new double[pipes.size()], new double[pipes.size()], streams)).graph();
        var out = new ArrayList<PassiveNetwork.Reservoir>(n);
        for (int i = 0; i < n; i++) {
            var node = nodes.get(i); boolean fixed = end.get(i).fixed();
            out.add(fixed ? node : new PassiveNetwork.Reservoir(node.id(), node.elevation(), node.state(), node.kind(), node.inventory().withTags(filled.reservoirs().get(i).inventory().tags())));
        }
        return new PassiveNetwork(out, pipes, minted.scheduledTransfers());
    }
    /** The seconds of flow {@link #minted} passes through the junctions, and the share of a fill {@link #joined} has moved. */
    private static final double MOMENT = 1e-9;

    /** Whether {@code boundary}'s solids are all a salt plan's material (WP4d-4): its compounds exchanged with the solid, no tag moved. */
    static boolean salt(TagModel model, BoundaryTransfer boundary) {
        var salts = model.salts();
        if (salts == null) return false;
        for (var p : boundary.solids().populations()) if (salts.ofMaterial(p.material().id()) == null) return false;
        return true;
    }

    static Applied run(TagModel model, PassiveNetwork initial, PassiveIntervalSolver.Result result, TagPlan plan) {
        Objects.requireNonNull(plan);
        boolean any = false;
        for (var node : initial.reservoirs()) if (node.inventory().tags() != null) { any = true; break; }
        // An exchange (WP4b-2) moves tags of a stock at its defaults too.
        if (!any) for (var boundary : result.boundaries()) if (boundary.kind().conversion()) { any = true; break; }
        // So does a burn (CK-2b): a decoking gas of steam and air holds no tag before its first slice.
        if (!any && !plan.burnIds().isEmpty()) any = true;
        if (!any) return new Applied(result, null, null);
        SolverDiagnostics.count(SolverDiagnostics.tagPasses);
        var graph = result.graph(); var nodes = graph.reservoirs(); int n = nodes.size(), carriers = model.carrierCount(), tagCount = model.tagCount();
        if (initial.reservoirs().size() != n) throw new IllegalStateException("Tag transport: the result has " + n + " nodes, the interval started with " + initial.reservoirs().size());
        var index = new HashMap<Long, Integer>();
        for (int i = 0; i < n; i++) {
            if (initial.reservoirs().get(i).id() != nodes.get(i).id()) throw new IllegalStateException("Tag transport: node " + i + " is " + nodes.get(i).id() + " in the result, " + initial.reservoirs().get(i).id() + " at the start");
            index.put(nodes.get(i).id(), i);
        }
        boolean[] fixed = new boolean[n], junction = new boolean[n];
        // Start amounts (non-fixed) and effective contents (fixed), [node][tag][carrier]; the end moles by scope.
        var start = new double[n][][]; var held = new double[4][n][carriers];
        // WP6 P3a: whether each node's end state holds water in an aqueous phase (its free water is its scope FREE).
        var aqueousWater = new boolean[n]; int water = model.water();
        for (int i = 0; i < n; i++) {
            var node = nodes.get(i); fixed[i] = node.fixed(); junction[i] = node.junction();
            // D-c: every node's start (a fixed node's contents too) from the interval's initial graph, never the result's.
            var first = initial.reservoirs().get(i).inventory();
            if (first.moles().length != carriers || first.tags() != null && first.tags().tags() != tagCount) throw new IllegalStateException("Tag transport: node " + node.id() + " is not on the model's tag axis");
            start[i] = (first.tags() != null ? first.tags() : model.defaults(first.moles())).kg();
            // A node's moles by scope: its inventory's, split by its end state's slots (a junction's state is a buffer's
            // relaxation state, not its amount, so every node is split the same way).
            var moles = node.inventory().moles(); var state = node.state(); var total = state.totals();
            int oil = state.slot(FluidThermodynamics.OIL), aqueous = state.slot(FluidThermodynamics.AQUEOUS), gas = state.slot(FluidThermodynamics.GAS);
            for (int c = 0; c < carriers; c++) {
                held[ALL][i][c] = moles[c];
                if (!(total[c] > 0)) continue;
                double liquid = (oil < 0 ? 0 : state.amountsView(oil)[c]) + (aqueous < 0 ? 0 : state.amountsView(aqueous)[c]);
                double vapour = gas < 0 ? 0 : state.amountsView(gas)[c];
                held[LIQUID][i][c] = moles[c] * (liquid / total[c]);
                held[GAS][i][c] = moles[c] * (vapour / total[c]);
            }
            for (int c = 0; c < carriers; c++) held[FREE][i][c] = held[LIQUID][i][c];
            if (water >= 0 && aqueous >= 0 && total[water] > 0 && state.amountsView(aqueous)[water] > 0) {
                aqueousWater[i] = true;
                held[FREE][i][water] = moles[water] * (state.amountsView(aqueous)[water] / total[water]);
            }
        }
        // Directed links: each pipe's forward (first to second) and reverse stream; [scope][link][carrier].
        var pipes = graph.pipes(); int links = 2 * pipes.size();
        var pipeIndex = new HashMap<Long, Integer>();
        for (int p = 0; p < pipes.size(); p++) pipeIndex.put(pipes.get(p).id(), p);
        int[] donor = new int[links], receiver = new int[links];
        for (int p = 0; p < pipes.size(); p++) {
            var pipe = pipes.get(p);
            donor[2 * p] = pipe.first(); receiver[2 * p] = pipe.second(); donor[2 * p + 1] = pipe.second(); receiver[2 * p + 1] = pipe.first();
        }
        var outgoing = outgoing(n, donor);
        var moved = new double[4][links][carriers];
        for (var transfer : result.pipeTransfers()) {
            var p = pipeIndex.get(transfer.pipeId());
            if (p == null) throw new IllegalStateException("Tag transport: pipe " + transfer.pipeId() + " moved fluid but is not in the graph");
            for (int direction = 0; direction < 2; direction++) {
                var rows = (direction == 0 ? transfer.forward() : transfer.reverse()).phaseMoles();
                int l = 2 * p + direction;
                for (int c = 0; c < carriers; c++) {
                    moved[LIQUID][l][c] = rows[0][c] + rows[1][c]; moved[GAS][l][c] = rows[2][c];
                    moved[ALL][l][c] = rows[0][c] + rows[1][c] + rows[2][c];
                    moved[FREE][l][c] = moved[LIQUID][l][c];
                }
                // A donor that holds free water sends its free water's tags with the aqueous row alone (its oil port's dissolved
                // water carries none); any other with its liquid water, so no tag strands where the only water is dissolved.
                if (water >= 0 && aqueousWater[donor[l]]) moved[FREE][l][water] = rows[1][water];
            }
        }
        // Boundaries at vessels and junctions: removed [kind][scope][node][carrier], added [node][carrier] by kind.
        var scheduled = new HashMap<Long, Integer>();
        for (var transfer : graph.scheduledTransfers()) {
            if (index.containsKey(transfer.id())) throw new IllegalStateException("Tag transport: scheduled transfer " + transfer.id() + " has a node's id");
            scheduled.put(transfer.id(), transfer.node());
        }
        var removed = new double[REMOVALS.size()][4][n][carriers];
        var added = new EnumMap<BoundaryTransfer.Kind, double[][]>(BoundaryTransfer.Kind.class);
        for (var boundary : result.boundaries()) {
            var kind = boundary.kind();
            if (kind == BoundaryTransfer.Kind.HEAT || kind == BoundaryTransfer.Kind.SHAFT || kind.conversion() || kind == BoundaryTransfer.Kind.REACTION) continue;
            var amounts = boundary.moles(); boolean none = true;
            for (double value : amounts) if (value != 0) { none = false; break; }
            if (none) continue;
            Integer at;
            if (kind == BoundaryTransfer.Kind.EXCHANGE) {
                // A scheduled transfer is booked at its own id; any other exchange is a pipe's at a fixed node (its flows).
                at = scheduled.get(boundary.nodeId());
                if (at == null) {
                    var node = index.get(boundary.nodeId());
                    if (node == null || !fixed[node]) throw new IllegalStateException("Tag transport: an exchange of amounts at " + boundary.nodeId() + ", neither a scheduled transfer nor a fixed node");
                    continue;
                }
            } else {
                at = index.get(boundary.nodeId());
                if (at == null) throw new IllegalStateException("Tag transport: a " + kind + " boundary at " + boundary.nodeId() + ", which is no node");
            }
            int i = at;
            if (fixed[i]) continue;
            int k = REMOVALS.indexOf(kind);
            for (int c = 0; c < carriers; c++) {
                double value = amounts[c];
                if (value > 0) { added.computeIfAbsent(kind, x -> new double[n][carriers])[i][c] += value; continue; }
                if (!(value < 0)) continue;
                double out = -value;
                switch (kind) {
                    case VENT, ATMOSPHERE, CONTACT -> { removed[k][ALL][i][c] += out; removed[k][GAS][i][c] += out; }
                    case SPILL -> {
                        removed[k][ALL][i][c] += out; removed[k][LIQUID][i][c] += out;
                        double liquid = held[LIQUID][i][c];
                        removed[k][FREE][i][c] += liquid > 0 ? out * (held[FREE][i][c] / liquid) : out;
                    }
                    case DRAIN -> { removed[k][ALL][i][c] += out; removed[k][LIQUID][i][c] += out; removed[k][FREE][i][c] += out; }
                    case FLUSH, MINT -> { removed[k][ALL][i][c] += out; removed[k][LIQUID][i][c] += out; removed[k][GAS][i][c] += out; removed[k][FREE][i][c] += out; }
                    case EXCHANGE -> {
                        double all = held[ALL][i][c];
                        removed[k][ALL][i][c] += out;
                        removed[k][LIQUID][i][c] += all > 0 ? out * (held[LIQUID][i][c] / all) : out;
                        removed[k][GAS][i][c] += all > 0 ? out * (held[GAS][i][c] / all) : out;
                        removed[k][FREE][i][c] += all > 0 ? out * (held[FREE][i][c] / all) : out;
                    }
                    default -> throw new IllegalStateException("Tag transport: unexpected boundary kind " + kind);
                }
            }
        }
        if (added.get(BoundaryTransfer.Kind.MINT) != null) joined(graph, added.get(BoundaryTransfer.Kind.MINT), fixed, donor, receiver, held, moved);
        // The totals over every compound and phase, for a junction whose scope holds and moved nothing.
        var heldTotal = new double[n]; var movedTotal = new double[links]; var removedTotal = new double[REMOVALS.size()][n];
        for (int i = 0; i < n; i++) for (int c = 0; c < carriers; c++) {
            heldTotal[i] += held[ALL][i][c];
            for (int k = 0; k < REMOVALS.size(); k++) removedTotal[k][i] += removed[k][ALL][i][c];
        }
        for (int l = 0; l < links; l++) for (int c = 0; c < carriers; c++) movedTotal[l] += moved[ALL][l][c];

        // T3: per carrier and link what the link carried of the spent tags (the reacting mass of a passage is the carrier's
        // flow less them), on an island whose plan has a passage's cracking term.
        boolean[] spent = null;
        if (model.cracking() != null && !plan.passageIds().isEmpty()) { spent = new boolean[tagCount]; for (int t : model.cracking().spent()) spent[t] = true; }
        var pass = new Pass(model, nodes, n, carriers, tagCount, fixed, junction, start, held, donor, receiver, outgoing, moved, removed, added,
                heldTotal, removedTotal, movedTotal, new double[n][tagCount][carriers], new TreeMap<>(), spent, spent == null ? null : new double[carriers][links],
                new ConservativeTransport.Workspace(com.wormzjl.icheme.science.fluid.SolverOwnership.confinedToCurrentThread()), new double[carriers][]);
        // WP4b-2: the interval's speciation exchanges on the start amounts of their vessels, before every system. T2: each part
        // reads the vessel's moles as the parts before it left them (the cracking part reads what the solid part left).
        var exchanged = new HashMap<Integer, double[]>();
        for (var boundary : result.boundaries()) if (boundary.kind().conversion()) {
            var at = index.get(boundary.nodeId());
            if (at == null) throw new IllegalStateException("Tag transport: a " + boundary.kind() + " boundary at " + boundary.nodeId() + ", which is no node");
            if (fixed[at]) continue;
            var moles = exchanged.computeIfAbsent(at, i -> initial.reservoirs().get(i).inventory().moles());
            var dn = boundary.moles();
            // The water's chemistry marks its own: its ions, on their tags, or gas bound to an amine, which moves no tag.
            if (boundary.kind() == BoundaryTransfer.Kind.AQUEOUS) {
                if (!SoluteExchange.binds(model, boundary)) pass.exchange(at, dn, initial.reservoirs().get(at).state());
                for (int c = 0; c < carriers; c++) moles[c] += dn[c];
                continue;
            }
            // WP4c: a transfer that carries solids is a tag become its solid. WP4d-4: a salt's solid (the salt plan's material) is its two
            // compounds exchanged with the solid, and moves no tag. T2: one that moves a cut's moles is the cracking part's (no other
            // part moves a cut without solids). WPK-2: any other is a vessel's accounts settled on its start stock.
            if (!boundary.solids().empty() && salt(model, boundary)) { for (int c = 0; c < carriers; c++) moles[c] += dn[c]; continue; }
            if (!boundary.solids().empty()) pass.solidify(at, boundary, moles.clone());
            else if (SoluteExchange.cracks(model, boundary)) pass.crack(at, moles.clone());
            else pass.account(at, dn, initial.reservoirs().get(at).inventory().moles());
            for (int c = 0; c < carriers; c++) moles[c] += dn[c];
        }
        var plan_ = plan.empty() ? null : new Planned(pass, plan, index, pipeIndex, result.advancedSeconds());
        // WP4d-3: what a wet side's wall gives back, as sources of the accounts, before any system is solved.
        if (plan_ != null && !plan.washIds().isEmpty()) plan_.settleWashes(pipeIndex);
        // CK-2: what a coked side's burn gives to and takes from the six accounts, as their sources and debts, before any system.
        if (plan_ != null && !plan.burnIds().isEmpty()) plan_.settleBurns(pipeIndex);
        // T3 stage 2: what a hot coil's plug cracked, as cracked_paid's sources at each link's receiver, before any system.
        if (plan_ != null && !plan.paidIds().isEmpty()) plan_.settlePaid(pipeIndex);
        // The tags with a term, each alone in the records' order (D-r3, D-r4); their products become the made tags' sources.
        if (plan_ != null) for (int t : plan_.order) if (plan_.term(t)) for (int c = 0; c < carriers; c++) plan_.solveAlone(t, c);
        // WP6 P3b: a tag that enters a vessel with a salt entry and has no term, alone too (the water carrier last, after its landings).
        if (plan_ != null) for (int t = 0; t < tagCount; t++) if (plan_.entering(t) && !plan_.term(t)) for (int c = 0; c < carriers; c++) plan_.solveAlone(t, c);
        // The kinds of system: BOUND every phase, DISSOLVED the liquids, ACID_GAS row by row the liquids where held, else the gas.
        var classes = TagKind.TagClass.values();
        for (int c = 0; c < carriers; c++) {
            for (var tagClass : classes) {
                var members = new ArrayList<Integer>();
                for (int t = 0; t < tagCount; t++) if (model.tags().get(t).tagClass() == tagClass && (plan_ == null || !plan_.term(t) && !plan_.salted(t) && !plan_.cracking(t) && !plan_.entering(t))) members.add(t);
                if (members.isEmpty()) continue;
                var system = pass.system(c, tagClass);
                // Right-hand sides: the start amount, what a boundary added at the default contents, what a fixed node supplied.
                var rhs = new ArrayList<double[]>(); var tags = new ArrayList<Integer>(); var signed = new ArrayList<Boolean>();
                for (int t : members) {
                    var b = pass.rhs(t, c, system, null);
                    boolean holds = b != null;
                    if (plan_ != null && plan_.sources[t] != null) {
                        if (b == null) b = new double[n];
                        // A source below 0 is a debt (a burn's loss, CK-2): only an account takes one.
                        for (int i = 0; i < n; i++) if (plan_.sources[t][i][c] != 0) { b[i] += plan_.sources[t][i][c]; holds = true; }
                    }
                    if (holds) { rhs.add(b); tags.add(t); signed.add(model.accountAt(t)); }
                }
                if (tags.isEmpty()) continue;
                var debts = new boolean[tags.size()];
                for (int m = 0; m < debts.length; m++) debts[m] = signed.get(m);
                var rows = new Rows(n, fixed, junction, system.held, system.removed, donor, receiver, system.moved, heldTotal, removedTotal, movedTotal, outgoing, null, null, pass.filled(c));
                var solved = solve(rows, rhs.toArray(double[][]::new), "carrier " + c + " (" + model.tags().get(tags.getFirst()).id() + ", " + TagKind.jsonName(tagClass) + ")", debts, pass.factors);
                if (solved.factored()) { SolverDiagnostics.count(SolverDiagnostics.tagFactorizations); SolverDiagnostics.count(SolverDiagnostics.tagSolves, tags.size()); }
                for (int m = 0; m < tags.size(); m++) pass.book(tags.get(m), c, solved, m);
            }
        }
        var end = pass.end;
        // WP4d-2: the salt at the dry heat sides, before the at-once records read the accounts' end amounts.
        if (plan_ != null && plan_.salted != null) plan_.settleSalts();
        if (plan_ != null) plan_.settleAtOnce();
        // T2: cracked, alone per carrier, after every tag whose mass does not crack holds its end amount (the at-once records'
        // fines and the oil they give back included).
        if (plan_ != null && plan_.crackTag >= 0) for (int c = 0; c < carriers; c++) plan_.settleCracks(c);
        var rebuilt = new ArrayList<PassiveNetwork.Reservoir>(n);
        var weight = new double[carriers];
        for (int i = 0; i < n; i++) {
            var node = nodes.get(i);
            if (fixed[i]) { rebuilt.add(node); continue; }
            if (node.kind() == PassiveNetwork.NodeKind.RESERVOIR) strand(model, end[i], held[LIQUID][i], weight);
            rebuilt.add(new PassiveNetwork.Reservoir(node.id(), node.elevation(), node.state(), node.kind(), node.inventory().withTags(model.set(end[i])), node.water()));
        }
        // WP4d-1: a debt booked (a negative amount at a node, kind and direction) is the same amount, positive, in the other
        // direction, so every booking stays not negative and entered less left keeps its sign. No other tag books one.
        for (var entry : new ArrayList<>(pass.booked.entrySet())) {
            var kg = entry.getValue();
            for (int t = 0; t < tagCount; t++) for (int c = 0; c < carriers; c++) {
                if (!(kg[t][c] < 0)) continue;
                var key = entry.getKey();
                pass.book(key.nodeId(), key.kind(), -key.direction())[t][c] -= kg[t][c];
                kg[t][c] = 0;
            }
        }
        var boundaries = new ArrayList<Boundary>(pass.booked.size());
        for (var entry : pass.booked.entrySet()) {
            var kg = TagSet.of(entry.getValue(), carriers);
            if (!kg.zero()) boundaries.add(new Boundary(entry.getKey().nodeId(), entry.getKey().kind(), kg, entry.getKey().direction()));
        }
        var out = new PassiveIntervalSolver.Result(new PassiveNetwork(rebuilt, graph.pipes(), graph.scheduledTransfers()), result.advancedSeconds(), result.averageMassFlows(),
                result.acceptedSubsteps(), result.rejectedSubsteps(), result.pumpWorkJoule(), result.boundaries(), result.rejectionReasons(), result.endpointModes(),
                result.endpointHeads(), result.endpointFlows(), result.pipeTransfers(), result.observations(), result.towers(), boundaries);
        return new Applied(out, plan_ == null ? new double[tagCount] : plan_.used, plan_ == null ? new double[tagCount] : plan_.made);
    }

    /**
     * What a first fill is filled by where the pipes' books bring it nothing of a carrier: a dead end takes its fill as the
     * step's start flows reach it, and full it passes nothing on. The fill is of what the junction is joined to, equal shares
     * of each neighbour that holds the carrier, hop by hop, as {@link #minted} fills a line at rest: {@link #MOMENT} of the
     * fill's moles is written as moved by those links ({@code moved}), against which every stock is large. Left at 0 the fill
     * had the default crude's contents, and at a rounding's 1e-35 mol it was right only by that rounding
     * (NETWORK_FAULTS_REVIEW.md, section 13). Where no neighbour holds the carrier the defaults stand.
     */
    private static void joined(PassiveNetwork graph, double[][] mint, boolean[] fixed, int[] donor, int[] receiver, double[][][] held, double[][][] moved) {
        int n = fixed.length, links = donor.length;
        for (int c = 0; c < held[ALL][0].length; c++) {
            var fed = new boolean[n]; boolean any = false;
            for (int i = 0; i < n; i++) { fed[i] = !(mint[i][c] > 0); any |= !fed[i]; }
            if (!any) continue;
            for (boolean grew = true; grew; ) {
                grew = false;
                for (int l = 0; l < links; l++) if (moved[ALL][l][c] > 0 && fed[donor[l]] && !fed[receiver[l]]) fed[receiver[l]] = grew = true;
            }
            for (boolean grew = true; grew; ) {
                grew = false; var next = fed.clone();
                for (int l = 0; l < links; l++) {
                    int g = donor[l], i = receiver[l];
                    if (fed[i] || !fed[g] || !(held[ALL][g][c] > 0) || !PassiveStepSolver.boundaryAllowed(graph, graph.pipes().get(l / 2), l % 2 == 0 ? 1 : -1)) continue;
                    if (!(moved[ALL][l][c] > 0)) for (int s = 0; s < moved.length; s++) moved[s][l][c] = MOMENT * mint[i][c] * (held[s][g][c] / held[ALL][g][c]);
                    next[i] = grew = true;
                }
                fed = next;
            }
        }
    }

    /** One system's rows: each node's scope, its held and removed moles in it, and each link's moved moles in its donor's. */
    private record Scoped(int[] scope, double[] held, double[][] removed, double[] moved) {}

    /** The interval's arrays the systems are built from, and what the pass books. */
    private record Pass(TagModel model, List<PassiveNetwork.Reservoir> nodes, int n, int carriers, int tagCount, boolean[] fixed, boolean[] junction,
                        double[][][] start, double[][][] held, int[] donor, int[] receiver, int[][] outgoing, double[][][] moved, double[][][][] removed,
                        EnumMap<BoundaryTransfer.Kind, double[][]> added, double[] heldTotal, double[][] removedTotal, double[] movedTotal,
                        double[][][] end, TreeMap<Key, double[][]> booked, boolean[] spent, double[][] spentPassed,
                        ConservativeTransport.Workspace factors, double[][] fills) {
        private static final double[] NONE = new double[0];
        /**
         * Carrier {@code c}'s {@link Rows#filled}: at a junction with a {@code MINT} record that adds {@code c}, the record's moles
         * over those its pipes brought, 0 at the others, where some of them came from outside the junctions that filled with it;
         * null where no junction fills. With nothing arriving the record keeps the default contents ({@link #rhs}).
         */
        double[] filled(int c) {
            var kept = fills[c];
            if (kept == null) fills[c] = kept = fill(c);
            return kept == NONE ? null : kept;
        }
        private double[] fill(int c) {
            var mint = added.get(BoundaryTransfer.Kind.MINT);
            if (mint == null) return NONE;
            var arrived = new double[n]; var fed = new boolean[n]; boolean more = true, any = false;
            for (int l = 0; l < donor.length; l++) arrived[receiver[l]] += moved[ALL][l][c];
            for (int i = 0; i < n; i++) fed[i] = !(mint[i][c] > 0);
            while (more) {
                more = false;
                for (int l = 0; l < donor.length; l++) if (moved[ALL][l][c] > 0 && fed[donor[l]] && !fed[receiver[l]]) { fed[receiver[l]] = true; more = true; }
            }
            var factor = new double[n];
            for (int i = 0; i < n; i++) {
                factor[i] = mint[i][c] > 0 && fed[i] ? mint[i][c] / arrived[i] : 0;
                any |= factor[i] != 0;
            }
            return any ? factor : NONE;
        }

        /** The rows of carrier {@code c} in the scope of {@code tagClass}. */
        Scoped system(int c, TagKind.TagClass tagClass) {
            int links = donor.length;
            // Each node's scope in this system: a donor row reads its own. The water's dissolved and liquid acid-gas tags are
            // ions: they ride the free water (WP6 P3a).
            int[] scope = new int[n];
            int liquidScope = c == model.water() ? FREE : LIQUID;
            for (int i = 0; i < n; i++) scope[i] = switch (tagClass) {
                case BOUND -> ALL;
                case DISSOLVED -> liquidScope;
                case ACID_GAS -> {
                    double s = held[LIQUID][i][c];
                    if (!fixed[i]) { for (int l : outgoing[i]) s += moved[LIQUID][l][c]; for (int k = 0; k < REMOVALS.size(); k++) s += removed[k][LIQUID][i][c]; }
                    yield s > 0 ? liquidScope : GAS;
                }
            };
            double[] heldRow = new double[n]; double[][] removedRow = new double[REMOVALS.size()][n]; double[] movedRow = new double[links];
            for (int i = 0; i < n; i++) {
                heldRow[i] = held[scope[i]][i][c];
                for (int k = 0; k < REMOVALS.size(); k++) removedRow[k][i] = removed[k][scope[i]][i][c];
            }
            for (int l = 0; l < links; l++) movedRow[l] = moved[scope[donor[l]]][l][c];
            return new Scoped(scope, heldRow, removedRow, movedRow);
        }

        /**
         * Tag {@code t}'s right-hand side on carrier {@code c}: its start amounts, what a boundary added at the default
         * contents and what a fixed node supplied (booked as entered), or null when it holds nothing. {@code survive} (null:
         * all) is per pipe the share of what a fixed node supplies through it that reaches the receiver as {@code t}; the
         * rest is handed to {@code converted} with the link.
         */
        double[] rhs(int t, int c, Scoped system, double[] survive) { return rhs(t, c, system, survive, null); }
        double[] rhs(int t, int c, Scoped system, double[] survive, java.util.function.ObjIntConsumer<Double> converted) {
            int links = donor.length;
            var b = new double[n]; boolean holds = false;
            // A debt (an account below 0, WP4d-1) holds as an amount does.
            for (int i = 0; i < n; i++) if (!fixed[i]) { b[i] = start[i][t][c]; holds |= b[i] != 0; }
            double content = model.profileAt(t, c) * model.molarMassAt(c); var filled = filled(c);
            if (content > 0) for (var entry : added.entrySet()) for (int i = 0; i < n; i++) {
                if (entry.getKey() == BoundaryTransfer.Kind.MINT && filled != null && filled[i] != 0) continue;
                double value = content * entry.getValue()[i][c];
                if (!(value > 0)) continue;
                b[i] += value; holds = true;
                book(nodes.get(i).id(), entry.getKey(), 1)[t][c] += value;
            }
            for (int l = 0; l < links; l++) {
                int g = donor[l], j = receiver[l];
                if (!fixed[g] || !(system.moved[l] > 0) || !(system.held[g] > 0) || start[g][t][c] == 0) continue;
                double supplied = start[g][t][c] * (system.moved[l] / system.held[g]);
                if (spent != null && spent[t]) spentPassed[c][l] += supplied;
                book(nodes.get(g).id(), BoundaryTransfer.Kind.EXCHANGE, 1)[t][c] += supplied;
                if (fixed[j]) {
                    // A passage between two fixed nodes converts what it carries too (WP4s: a heat side from a supply to a drain).
                    double kept = survive == null ? supplied : supplied * survive[l];
                    book(nodes.get(j).id(), BoundaryTransfer.Kind.EXCHANGE, -1)[t][c] += kept;
                    if (supplied - kept > 0) converted.accept(supplied - kept, l);
                }
                else if (survive == null || survive[l] == 1) { b[j] += supplied + fill(t, c, j, supplied, filled); holds = true; }
                else {
                    // A passage from a fixed node (D-r2): what it converts reaches the receiver as product, not as the tag.
                    double kept = supplied * survive[l];
                    b[j] += kept + fill(t, c, j, kept, filled); holds = true;
                    converted.accept(supplied - kept, l);
                }
            }
            return holds ? b : null;
        }

        /** What the first fill of junction {@code j} takes of tag {@code t} beside the {@code arrived} kg a fixed node supplied it with carrier {@code c}, booked. */
        private double fill(int t, int c, int j, double arrived, double[] filled) {
            if (filled == null || filled[j] == 0) return 0;
            double kg = arrived * filled[j];
            book(nodes.get(j).id(), BoundaryTransfer.Kind.MINT, 1)[t][c] += kg;
            return kg;
        }

        /** Throws where a first fill is over what the richest of its streams gives ({@link TagTransport#overRichest}). */
        private void bounded(int t, int c, Solved solved, int m) {
            var richest = new double[n]; var arrived = new double[n]; var mint = added.get(BoundaryTransfer.Kind.MINT);
            for (int l = 0; l < donor.length; l++) if (moved[ALL][l][c] > 0) {
                richest[receiver[l]] = Math.max(richest[receiver[l]], solved.passed()[m][l] / moved[ALL][l][c]); arrived[receiver[l]] += solved.passed()[m][l];
            }
            for (int i = 0; i < n; i++) if (overRichest(solved.minted()[m][i], mint[i][c], richest[i], arrived[i]))
                throw new IllegalStateException("Tag transport: the first fill of " + nodes.get(i).id() + " takes " + solved.minted()[m][i] + " kg of " + model.tags().get(t).id() + " with "
                        + mint[i][c] + " mol of carrier " + c + ", of which the richest that arrived held " + richest[i] + " kg/mol");
        }

        /** Books the solved amounts of the system's tag {@code m} (tag {@code t}) on carrier {@code c}. */
        void book(int t, int c, Solved solved, int m) {
            int links = donor.length;
            if (solved.minted() != null && !model.accountAt(t)) bounded(t, c, solved, m);
            for (int i = 0; i < n; i++) {
                if (fixed[i]) continue;
                end[i][t][c] = solved.end()[m][i];
                // A debt's fill is negative; it is turned to the other direction at the end, as its removal is.
                if (solved.minted() != null && solved.minted()[m][i] != 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.MINT, 1)[t][c] += solved.minted()[m][i];
                if (solved.roundoff()[m][i] > 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.FLUSH, 1)[t][c] += solved.roundoff()[m][i];
                // A debt's removal is negative (WP4d-1); it is booked as any and turned to the other direction at the end.
                for (int k = 0; k < REMOVALS.size(); k++) if (solved.left()[m][k][i] != 0) book(nodes.get(i).id(), REMOVALS.get(k), -1)[t][c] += solved.left()[m][k][i];
            }
            for (int l = 0; l < links; l++) if (solved.toFixed()[m][l] != 0) book(nodes.get(receiver[l]).id(), BoundaryTransfer.Kind.EXCHANGE, -1)[t][c] += solved.toFixed()[m][l];
            // T3: what each link carried of a spent tag from a donor that is not fixed, before a passage's own conversion of it.
            if (spent != null && spent[t]) for (int l = 0; l < links; l++) spentPassed[c][l] += solved.passed()[m][l] + (solved.converted() == null ? 0 : solved.converted()[m][l]);
        }

        double[][] book(long nodeId, BoundaryTransfer.Kind kind, int direction) { return TagTransport.book(booked, nodeId, kind, direction, tagCount, carriers); }

        /**
         * Node {@code i}'s speciation exchange (WP4b-2) on its start amounts: each compound of the plan's that {@code moles} moved
         * by {@code dn} moves {@code -dn M} kg of its ion tag; with free water in {@code state} (the vessel's at the interval's
         * start) the tag ends on the water carrier alone, without it it is taken from every carrier in proportion (a share
         * left within 1e-9 of the tag's amount, the law's every ion back, is set to none). Booked as {@code SOLUTE}.
         */
        /**
         * Node {@code i}'s tag become its solid (WP4c, plan 5.5): the transfer's solids name a material of the axis's solid
         * plan; each carrier {@code c} the transfer took {@code dn_c} moles of gives {@code -dn_c M_c} kg of that plan's tag
         * from its start amount. The exchange takes the whole tag unless the carrier gives all it holds, so a remainder within
         * 1e-12 of the carrier's start mass (the roundoff of {@code dn_c M_c} against its moles) or of the amount taken is set
         * to none. Booked as {@code SOLUTE}, -1.
         */
        void solidify(int i, BoundaryTransfer boundary, double[] startMoles) {
            var plan = model.solids();
            var material = boundary.solids().populations().getFirst().material().id();
            var entry = plan == null ? null : plan.ofMaterial(material);
            if (entry == null) throw new IllegalStateException("Tag transport: a SOLUTE transfer at " + nodes.get(i).id() + " gains " + material + ", which no tag of the axis becomes");
            int t = entry.tag(); var moles = boundary.moles(); var s = start[i][t];
            var next = s.clone();
            // T2 (choice 4 (a)): the hydrogen the products took from a carrier follows its mass into the coke, as a share.
            var cracking = model.cracking(); int g = cracking == null ? -1 : cracking.given();
            for (int c = 0; c < carriers; c++) {
                double dn = moles[c];
                if (dn > 0) throw new IllegalStateException("Tag transport: a solid exchange at " + nodes.get(i).id() + " adds carrier " + c);
                if (dn == 0) continue;
                double taken = -dn * model.molarMassAt(c), left = s[c] - taken;
                next[c] = Math.abs(left) <= 1e-12 * Math.max(taken, startMoles[c] * model.molarMassAt(c)) ? 0 : left;
                double d = s[c] - next[c];
                if (d > 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.SOLUTE, -1)[t][c] += d;
                else if (d < 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.SOLUTE, 1)[t][c] -= d;
                if (g >= 0 && start[i][g][c] > 0) {
                    double lost = SoluteExchange.givenToCoke(start[i][g][c], taken, startMoles[c] * model.molarMassAt(c));
                    start[i][g][c] -= lost;
                    if (lost > 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.SOLUTE, -1)[g][c] += lost;
                }
            }
            start[i][t] = next;
        }

        /**
         * Node {@code i}'s cracking part (T2, plan 7.2): the vessel's tags on its start amounts become what
         * {@link com.wormzjl.icheme.science.solute.CrackingPlan#apply} gives on {@code moles}, the vessel's moles as the parts
         * before the cracking part left them, the exchange's own expression: {@code cracked} to 0, {@code hydrogen_given} up, the
         * bound tags on the products, the sulfur of the gas share gone into hydrogen sulfide. Booked as {@code SOLUTE}, +1 where a
         * carrier's amount rose and -1 where it fell.
         */
        void crack(int i, double[] moles) {
            var plan = model.cracking();
            if (plan == null) throw new IllegalStateException("Tag transport: a SOLUTE transfer at " + nodes.get(i).id() + " moves a cut on a model without a cracking plan");
            var applied = plan.apply(moles, start[i], model.molarMass(), model);
            if (applied == null) throw new IllegalStateException("Tag transport: a SOLUTE transfer at " + nodes.get(i).id() + " moves a cut, and its vessel holds nothing to crack");
            for (int t = 0; t < tagCount; t++) for (int c = 0; c < carriers; c++) {
                double d = applied.kg()[t][c] - start[i][t][c];
                if (d > 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.SOLUTE, 1)[t][c] += d;
                else if (d < 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.SOLUTE, -1)[t][c] -= d;
            }
            for (int t = 0; t < tagCount; t++) start[i][t] = applied.kg()[t];
        }

        /**
         * Node {@code i}'s account settlement (WPK-2): each record of the model's account plan gives what the transfer {@code moles}
         * moved of its compound. Where that is the settlement of its start amounts and the compound's start moles {@code startMoles}
         * ({@code SoluteExchange.settles}, the exchange's own expression), the account ends as the exchange set it. A certificate's replay
         * moves its interval's settlement times its span on another start: the account gives that much, a debt where it holds less, which
         * what arrives over the span repays. Booked as {@code SOLUTE}, +1 where a carrier's amount rose and -1 where it fell.
         */
        void account(int i, double[] moles, double[] startMoles) {
            var plan = model.accountPlan();
            var counted = new boolean[carriers];
            if (plan != null) for (var entry : plan.entries()) if (entry.compound() >= 0) counted[entry.compound()] = true;
            for (int c = 0; c < carriers; c++) if (moles[c] != 0 && !counted[c])
                throw new IllegalStateException("Tag transport: a SOLUTE transfer at " + nodes.get(i).id() + " moves compound " + c + ", which no account counts: it settles nothing");
            if (plan == null) return;
            for (var entry : plan.entries()) {
                int k = entry.compound();
                if (k < 0 || moles[k] == 0) continue;
                int t = entry.tag(); var s = start[i][t];
                double sum = 0;
                for (int c = 0; c < carriers; c++) sum += s[c];
                var row = SoluteExchange.settles(entry, startMoles[k], sum, c -> s[c], carriers);
                double[] next;
                if (row != null && row[0] - startMoles[k] == moles[k]) next = Arrays.copyOfRange(row, 1, carriers + 1);
                else {
                    next = new double[carriers];
                    double given = -moles[k] * entry.molarMass(), after = sum + given;
                    if (!(Math.abs(after) <= 1e-9 * Math.max(Math.abs(sum), Math.abs(given)))) {
                        // On the carriers it sat on; an account that held nothing rides on the vessel's mass.
                        double mass = 0;
                        for (int c = 0; c < carriers; c++) mass += startMoles[c] * model.molarMassAt(c);
                        for (int c = 0; c < carriers; c++) next[c] = sum != 0 ? s[c] * (after / sum) : after * (startMoles[c] * model.molarMassAt(c) / mass);
                    }
                }
                for (int c = 0; c < carriers; c++) {
                    double d = next[c] - s[c];
                    if (d > 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.SOLUTE, 1)[t][c] += d;
                    else if (d < 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.SOLUTE, -1)[t][c] -= d;
                }
                start[i][t] = next;
            }
        }

        void exchange(int i, double[] moles, com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics.State state) {
            var plan = model.aqueous();
            if (plan == null) throw new IllegalStateException("Tag transport: an AQUEOUS boundary at " + nodes.get(i).id() + " on a model without a water chemistry");
            int water = model.water(), slot = state.slot(FluidThermodynamics.AQUEOUS);
            boolean wet = slot >= 0 && state.amountsView(slot)[water] > 0;
            var counted = new boolean[carriers];
            for (int m : plan.tagged()) counted[plan.compound(m)] = true;
            for (int c = 0; c < carriers; c++) if (moles[c] != 0 && !counted[c])
                throw new IllegalStateException("Tag transport: an AQUEOUS transfer at " + nodes.get(i).id() + " moves compound " + c + ", whose ions no tag counts: it settles nothing");
            for (int m : plan.tagged()) {
                double dn = moles[plan.compound(m)];
                // With free water the closure puts every ion on it, those of a compound that did not move among them.
                if (dn == 0 && !wet) continue;
                int t = plan.tag(m); var s = start[i][t];
                double sum = 0;
                for (double v : s) sum += v;
                double delta = -dn * plan.molarMass(m), after = sum + delta;
                var next = new double[carriers];
                if (wet) next[water] = after;
                else if (!(Math.abs(after) <= 1e-9 * Math.max(Math.abs(sum), Math.abs(delta)))) {
                    // A debt (sum below 0, WP4d-1) stays on the carriers it sat on, in proportion, as an amount does.
                    if (sum != 0) for (int c = 0; c < carriers; c++) next[c] = s[c] * (after / sum);
                    else next[water] = after;
                }
                for (int c = 0; c < carriers; c++) {
                    double d = next[c] - s[c];
                    if (d > 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.AQUEOUS, 1)[t][c] += d;
                    else if (d < 0) book(nodes.get(i).id(), BoundaryTransfer.Kind.AQUEOUS, -1)[t][c] -= d;
                }
                start[i][t] = next;
            }
        }
    }

    /**
     * A pass's plan resolved on the island (decisions D-r1 to D-r7): per tag its summed rate constant per node and its
     * surviving share per pipe, the records' tag order, the sources the products leave and the ledger of what was used
     * and made. Terms at a fixed node, or at a node or pipe the island does not have, are not read.
     */
    private static final class Planned {
        final Pass pass; final TagPlan plan; final double dt;
        final int[][] used_, made_;
        /** Per record its limit tag (an at-once transfer with a limit, D-r9), -1 for none. */
        final int[] limit_;
        final int[] order;
        /** Per tag: the summed {@code k} per node, the surviving share {@code prod (1 - X)} per pipe; null without a term. */
        final double[][] k, survive;
        /**
         * WP6 P3b, per tag ({@code salt}, {@code hydrolysable_chloride}): the share of what each directed link into a vessel
         * with a salt entry carries on the oil carriers that leaves the oil and lands on the vessel's water; null without one.
         * A receiver that ends the interval without free water takes none.
         */
        final double[][] entry;
        /** Per tag the products' sources, [node][carrier], null where nothing is made; the ledger per tag. */
        final double[][][] sources; final double[] used, made;
        final long[] pipeIds;
        final Map<Long, Integer> index;

        Planned(Pass pass, TagPlan plan, Map<Long, Integer> index, Map<Long, Integer> pipeIndex, double dt) {
            this.pass = pass; this.plan = plan; this.dt = dt; this.index = index;
            var model = pass.model; int tags = model.tagCount();
            var ids = new ArrayList<String>(tags);
            for (var tag : model.tags()) ids.add(tag.id());
            var records = plan.reactions();
            used_ = new int[records.size()][]; made_ = new int[records.size()][]; limit_ = new int[records.size()];
            for (int r = 0; r < records.size(); r++) {
                var record = records.get(r);
                used_[r] = new int[record.uses().size()]; made_[r] = new int[record.makes().size()];
                for (int u = 0; u < used_[r].length; u++) used_[r][u] = tag(ids, record.uses().get(u).tag(), record);
                for (int m = 0; m < made_[r].length; m++) made_[r][m] = tag(ids, record.makes().get(m).tag(), record);
                limit_[r] = record.law() instanceof Reaction.Transfer transfer && transfer.limit().isPresent() ? tag(ids, transfer.limit().get().tag(), record) : -1;
            }
            order = Reaction.order(records, ids);
            k = new double[tags][]; survive = new double[tags][];
            for (long id : plan.nodeIds()) {
                Integer i = index.get(id);
                if (i == null || pass.fixed[i]) continue;
                for (var term : plan.node(id)) {
                    int t = used_[term.reaction()][0];
                    if (k[t] == null) k[t] = new double[pass.n];
                    k[t][i] += term.coefficient();
                }
            }
            pipeIds = new long[pass.donor.length / 2];
            for (var entry : pipeIndex.entrySet()) pipeIds[entry.getValue()] = entry.getKey();
            for (long id : plan.pipeIds()) {
                Integer p = pipeIndex.get(id);
                if (p == null) continue;
                for (var term : plan.pipe(id)) {
                    int t = used_[term.reaction()][0];
                    if (survive[t] == null) { survive[t] = new double[pipeIds.length]; Arrays.fill(survive[t], 1); }
                    survive[t][p] *= 1 - term.coefficient();
                }
            }
            sources = new double[tags][][]; used = new double[tags]; made = new double[tags];
            // WP4d-2: the salt terms whose pipe moved gas in either direction, each such link live.
            var live = new ArrayList<SaltLink>();
            var chemistry = model.aqueous();
            for (long id : plan.saltIds()) {
                Integer p = pipeIndex.get(id);
                if (p == null) continue;
                for (var salt : plan.salts(id)) {
                    int r = salt.reaction(), a = used_[r][0], b = used_[r][1];
                    for (int d = 0; d < 2; d++) {
                        int l = 2 * p + d; double gas = 0;
                        for (int c = 0; c < pass.carriers; c++) gas += pass.moved[GAS][l][c];
                        if (!(gas > 0)) continue;
                        int ea = chemistry == null ? -1 : chemistry.masterOfTag(a), eb = chemistry == null ? -1 : chemistry.masterOfTag(b);
                        live.add(new SaltLink(l, salt, a, b, ea < 0 ? -1 : chemistry.compound(ea), eb < 0 ? -1 : chemistry.compound(eb),
                                model.tags().get(a).molarMass(), model.tags().get(b).molarMass(), gas));
                    }
                }
            }
            // T2: the cracking terms by carrier and node; cracked is then solved alone, after the tags whose mass does not crack.
            var cracking = model.cracking();
            for (long id : plan.crackIds()) {
                Integer i = index.get(id);
                if (i == null || pass.fixed[i]) continue;
                for (var crack : plan.cracks(id)) {
                    if (!(crack.coefficient() > 0)) continue;
                    if (cracking == null) throw new IllegalStateException("Tag transport: a cracking term at node " + id + " on a model without a cracking plan");
                    if (crack.carrier() >= pass.carriers) throw new IllegalStateException("Tag transport: a cracking term at node " + id + " names carrier " + crack.carrier() + ", not on the island's list");
                    if (crackK == null) crackK = new double[pass.carriers][];
                    if (crackK[crack.carrier()] == null) crackK[crack.carrier()] = new double[pass.n];
                    crackK[crack.carrier()][i] += crack.coefficient();
                }
            }
            // T3: the passage shares by carrier and pipe; a pipe's two directions share its X. A paid passage's warm terms are
            // not applied: its plug's cracking is posted as cracked_paid (settlePaid, T3 stage 2).
            for (long id : plan.passageIds()) {
                Integer p = pipeIndex.get(id);
                if (p == null || !plan.paid(id).isEmpty()) continue;
                for (var crack : plan.passages(id)) {
                    if (!(crack.coefficient() > 0)) continue;
                    if (cracking == null) throw new IllegalStateException("Tag transport: a cracking term on pipe " + id + " on a model without a cracking plan");
                    if (crack.carrier() >= pass.carriers) throw new IllegalStateException("Tag transport: a cracking term on pipe " + id + " names carrier " + crack.carrier() + ", not on the island's list");
                    if (passX == null) passX = new double[pass.carriers][];
                    if (passX[crack.carrier()] == null) passX[crack.carrier()] = new double[pipeIds.length];
                    passX[crack.carrier()][p] = crack.coefficient();
                    SolverDiagnostics.count(SolverDiagnostics.crackingPassageTerms);
                }
            }
            crackTag = crackK == null && passX == null ? -1 : cracking.cracked();
            entry = new double[tags][];
            int water = model.water();
            if (!plan.entryIds().isEmpty() && water >= 0) for (int l = 0; l < pass.donor.length; l++) {
                int j = pass.receiver[l];
                if (pass.fixed[j] || !(pass.movedTotal[l] > 0)) continue;
                var e = plan.entry(pass.nodes.get(j).id());
                if (e == null || !freeWater(j)) continue;
                for (var share : new Object[][]{{"salt", e.salt()}, {"hydrolysable_chloride", e.hydrolysable()}}) {
                    int t = ids.indexOf((String) share[0]); double x = (double) share[1];
                    if (t < 0 || !(x > 0)) continue;
                    if (entry[t] == null) entry[t] = new double[pass.donor.length];
                    entry[t][l] = x;
                    SolverDiagnostics.count(SolverDiagnostics.saltEntryTerms);
                }
            }
            if (crackTag >= 0 && (term(crackTag) || used(crackTag))) throw new IllegalStateException("Tag transport: cracked has a term of its own or a record uses it");
            if (!live.isEmpty()) {
                salted = new TreeSet<>();
                for (var s : live) for (int t : new int[]{s.a, s.b}) {
                    if (term(t)) throw new IllegalStateException("Tag transport: account " + ids.get(t) + " has a salt term and a node or pipe term of its own");
                    if (!model.accountAt(t)) throw new IllegalStateException("Tag transport: a salt term uses " + ids.get(t) + ", which is no account");
                    if (!model.carriesAt(t, model.water())) throw new IllegalStateException("Tag transport: a salt term uses " + ids.get(t) + ", which the water does not carry");
                    salted.add(t);
                }
                saltLinks = order(live);
            }
        }

        /**
         * A live salt term on directed link {@code link} (WP4d-2): its term, its two accounts {@code a} and {@code b}, their
         * compounds' indices on the model (-1 where the island does not list one), their molar masses (kg per mole of salt),
         * and the gas moles the link moved.
         */
        private record SaltLink(int link, TagPlan.Salt salt, int a, int b, int compoundA, int compoundB, double massA, double massB, double gas) {}
        /** The account tags of the live salt terms; null when none is live (then nothing of WP4d-2 runs). */
        TreeSet<Integer> salted;
        /** The live salt links in flow order. */
        private List<SaltLink> saltLinks;

        /** Whether tag {@code t} is an account of a live salt term (solved alone, by {@link #settleSalts}). */
        boolean salted(int t) { return salted != null && salted.contains(t); }

        /** Per carrier the summed cracking {@code k} per node (T2), null where the carrier has none; null without any. */
        double[][] crackK;
        /** Per carrier the passage share {@code X} per pipe (T3), null where the carrier has none; null without any. */
        double[][] passX;
        /** The tag cracked's index where the island has a cracking term, else -1 (then nothing of T2 runs in the pass). */
        int crackTag = -1;

        /** Whether tag {@code t} is cracked on an island with a cracking term (solved alone, by {@link #settleCracks}). */
        boolean cracking(int t) { return t == crackTag; }

        /** Whether a record of the plan uses tag {@code t}. */
        private boolean used(int t) {
            for (var u : used_) for (int x : u) if (x == t) return true;
            return false;
        }

        /**
         * Cracked on carrier {@code c}, alone (T2, plan 7.1): per node with a term the self loss {@code k dt N_i} on its row and the
         * source {@code k dt max(0, m_c - S_c)} in its right-hand side, {@code m_c} the carrier's mass the pass holds at the
         * node (its moles over every phase times its molar mass) and {@code S_c} the end amounts of the spent tags; with what
         * the records made of it as sources. At a closed node {@code cracked_end (1 + k dt) = cracked_start + made + k dt (m_c - S_c)}.
         * The self loss is no reaction: no record's {@code react} or {@code make}; the ledger books the net, source less loss,
         * as made (used where it is below 0).
         *
         * <p>T3, a passage with share {@code X} on the carrier: of the {@code cracked} a link carries it converts {@code X}
         * (the rows' conversion, the self term of the passage) and its receiver gains {@code X max(0, m - S)}, {@code m} the
         * carrier's mass the link moved and {@code S} what it carried of the spent tags, so the receiver gets
         * {@code x (1 - X) + X (m - S)}: {@code X} of the carrier's reacting mass, its {@code cracked} included, ends as
         * {@code cracked}. A fixed receiver books it as {@code EXCHANGE}, as a record's product at a fixed node is.</p>
         */
        void settleCracks(int c) {
            var model = pass.model; int n = pass.n, t = crackTag, links = pass.donor.length;
            var system = pass.system(c, model.tags().get(t).tagClass());
            var x = passX == null ? null : passX[c];
            double[] survive = null, conversion = null;
            if (x != null) {
                survive = new double[links]; conversion = new double[links];
                for (int l = 0; l < links; l++) survive[l] = 1 - x[l / 2];
                for (int l = 0; l < links; l++) conversion[l] = x[l / 2];
            }
            double[] lost = {0};
            var b = pass.rhs(t, c, system, survive, (amount, l) -> lost[0] += amount);
            boolean holds = b != null;
            double source = 0;
            if (x != null) {
                double molar = model.molarMassAt(c);
                for (int l = 0; l < links; l++) {
                    double share = x[l / 2], moved = pass.moved[ALL][l][c];
                    if (!(share > 0) || !(moved > 0)) continue;
                    double reacting = moved * molar - pass.spentPassed[c][l];
                    if (!(reacting > 0)) continue;
                    double add = share * reacting; int j = pass.receiver[l];
                    source += add;
                    if (pass.fixed[j]) { pass.book(pass.nodes.get(j).id(), BoundaryTransfer.Kind.EXCHANGE, -1)[t][c] += add; continue; }
                    if (b == null) b = new double[n];
                    b[j] += add; holds = true;
                }
            }
            if (sources[t] != null) {
                if (b == null) b = new double[n];
                for (int i = 0; i < n; i++) if (sources[t][i][c] > 0) { b[i] += sources[t][i][c]; holds = true; }
            }
            var k = crackK == null ? null : crackK[c];
            double[] loss = null;
            if (k != null) {
                var spent = model.cracking().spent(); double molar = model.molarMassAt(c);
                loss = new double[n];
                for (int i = 0; i < n; i++) {
                    if (pass.fixed[i] || !(k[i] > 0)) continue;
                    loss[i] = k[i] * dt * system.held[i];
                    double s = 0;
                    for (int u : spent) s += pass.end[i][u][c];
                    double reacting = pass.held[ALL][i][c] * molar - s;
                    if (!(reacting > 0)) continue;
                    double add = k[i] * dt * reacting;
                    if (b == null) b = new double[n];
                    b[i] += add; source += add; holds = true;
                }
            }
            // No node of the island holds or gains it (a passage between two fixed nodes): what the passage made and converted
            // is booked at the fixed nodes already; the ledger still takes it.
            if (!holds) { double net = source - lost[0]; if (net >= 0) made[t] += net; else used[t] -= net; return; }
            var rows = new Rows(n, pass.fixed, pass.junction, system.held, system.removed, pass.donor, pass.receiver, system.moved, pass.heldTotal, pass.removedTotal,
                    pass.movedTotal, pass.outgoing, loss, conversion, pass.filled(c));
            var solved = solve(rows, new double[][]{b}, "carrier " + c + " (" + model.tags().get(t).id() + ", cracking)", new boolean[]{false}, pass.factors);
            if (solved.factored()) { SolverDiagnostics.count(SolverDiagnostics.tagFactorizations); SolverDiagnostics.count(SolverDiagnostics.tagSolves); }
            pass.book(t, c, solved, 0);
            double self = lost[0];
            if (solved.reacted() != null) for (int i = 0; i < n; i++) self += solved.reacted()[0][i];
            if (solved.converted() != null) for (int l = 0; l < links; l++) self += solved.converted()[0][l];
            double net = source - self;
            if (net >= 0) made[t] += net; else used[t] -= net;
        }

        /**
         * The live links in flow order (WP4d-2): a link {@code s'} is after {@code s} when its donor is {@code s}'s receiver or
         * can be reached from it over links that moved anything, not passing through a fixed node. Again and again the live
         * link with the lowest pipe id (forward before reverse) that is after no other remaining one is taken; where every
         * remaining link is after another (a loop), the lowest. One sweep: in a loop the debt of the later side reaches the
         * earlier one in the following intervals.
         */
        private List<SaltLink> order(List<SaltLink> live) {
            int n = pass.n;
            var reach = new HashMap<Integer, boolean[]>();
            for (var s : live) reach.computeIfAbsent(s.link, l -> {
                var seen = new boolean[n]; int j = pass.receiver[l];
                if (pass.fixed[j]) return seen;
                var queue = new ArrayDeque<Integer>(); seen[j] = true; queue.add(j);
                while (!queue.isEmpty()) {
                    int u = queue.poll();
                    for (int k : pass.outgoing[u]) {
                        int v = pass.receiver[k];
                        if (!(pass.movedTotal[k] > 0) || pass.fixed[v] || seen[v]) continue;
                        seen[v] = true; queue.add(v);
                    }
                }
                return seen;
            });
            Comparator<SaltLink> byId = Comparator.<SaltLink>comparingLong(s -> pipeIds[s.link / 2]).thenComparingInt(s -> s.link % 2).thenComparingInt(s -> s.salt.reaction());
            var remaining = new ArrayList<>(live); remaining.sort(byId);
            var out = new ArrayList<SaltLink>(live.size());
            while (!remaining.isEmpty()) {
                SaltLink pick = null;
                for (var s : remaining) {
                    boolean after = false;
                    for (var o : remaining) if (o.link != s.link && reach.get(o.link)[pass.donor[s.link]]) { after = true; break; }
                    if (!after) { pick = s; break; }
                }
                if (pick == null) pick = remaining.getFirst();
                remaining.remove(pick); out.add(pick);
            }
            return out;
        }

        /**
         * The washes (WP4d-3, plan 7.5): per wash whose pipe the island has, of the free water that passed on the pipe's two
         * links ({@code moved[FREE][l][w] M_w}, kg; WP6 P3a: the water dissolved in the oil dissolves no salt), {@code x = min(offer, solubility water)} kg of salt dissolve, split
         * between the links by their liquid water, the last link with water taking the remainder. Per link and account
         * {@code x_l / M_salt M_t} kg are booked as a {@code DEPOSIT} entered at the pipe and made, landing on the receiver's
         * water as a source (a fixed receiver: delivered there). One {@code saltWashes} count per pipe that washed.
         */
        void settleWashes(Map<Long, Integer> pipeIndex) {
            var model = pass.model; int w = model.water(); double mw = model.molarMassAt(w);
            for (long id : plan.washIds()) {
                Integer p = pipeIndex.get(id);
                if (p == null) continue;
                boolean washed = false;
                for (var wash : plan.washes(id)) {
                    int r = wash.reaction();
                    double[] water = {pass.moved[FREE][2 * p][w] * mw, pass.moved[FREE][2 * p + 1][w] * mw};
                    double total = water[0] + water[1];
                    double x = Math.min(wash.kg(), wash.solubility() * total);
                    if (!(x > 0)) continue;
                    var law = (Reaction.Equilibrium) plan.reactions().get(r).law();
                    int last = water[1] > 0 ? 1 : 0;
                    double first = last == 1 && water[0] > 0 ? x * (water[0] / total) : 0;
                    for (int d = 0; d < 2; d++) {
                        double share = d == last ? x - first : d == 0 ? first : 0;
                        if (!(share > 0)) continue;
                        int l = 2 * p + d, j = pass.receiver[l];
                        for (int u = 0; u < used_[r].length; u++) {
                            int t = used_[r][u];
                            double kg = share / law.saltMolarMass() * pass.model.tags().get(t).molarMass();
                            pass.book(id, BoundaryTransfer.Kind.DEPOSIT, 1)[t][w] += kg;
                            made[t] += kg;
                            if (pass.fixed[j]) { pass.book(pass.nodes.get(j).id(), BoundaryTransfer.Kind.EXCHANGE, -1)[t][w] += kg; continue; }
                            if (sources[t] == null) sources[t] = new double[pass.n][pass.carriers];
                            sources[t][j][w] += kg;
                        }
                    }
                    washed = true;
                }
                if (washed) SolverDiagnostics.count(SolverDiagnostics.saltWashes);
            }
        }

        /**
         * The burns (CK-2): per burn whose pipe the island has, per link of the pipe, of the mass {@code m} that passed on the
         * link (every phase, kg), each account {@code t} gains {@code m kgPerKg[t]} kg (above 0) or loses it (below 0). A gain
         * is booked as a {@code DEPOSIT} entered at the pipe (+1) and lands on the link's receiver as a source; a loss as a
         * {@code DEPOSIT} left (-1) and lands as a debt. Both are spread over the carriers that carry the account in proportion
         * to the mass each moved on that link (an account rides on whatever flows, WPK-2b); a fixed receiver gets them as
         * delivered (more or less). Each tag must be an account. One {@code decokeBurns} count per pipe that burnt.
         */
        /**
         * The paid cracking (T3 stage 2): on each link of a pipe with paid terms, per carrier its plug's kg per kg of the
         * stream times the mass the link moved, at most the carrier's own mass moved, made as {@code cracked_paid} at the
         * link's receiver (its source; a fixed receiver books it as {@code EXCHANGE}). The pipe's reaction heat is the same
         * per kg times the same mass, so the heat paid and the mass it was paid for are one product. The tag is then solved
         * with the other bound tags.
         */
        void settlePaid(Map<Long, Integer> pipeIndex) {
            var model = pass.model; var cracking = model.cracking();
            if (cracking == null || cracking.paid() < 0) throw new IllegalStateException("Tag transport: paid cracking on a model without the tag cracked_paid");
            int t = cracking.paid(); var mw = model.molarMass();
            for (long id : plan.paidIds()) {
                Integer p = pipeIndex.get(id);
                if (p == null) continue;
                for (int d = 0; d < 2; d++) {
                    int l = 2 * p + d, j = pass.receiver[l];
                    double mass = 0;
                    for (int c = 0; c < pass.carriers; c++) mass += pass.moved[ALL][l][c] * mw[c];
                    if (!(mass > 0)) continue;
                    for (var crack : plan.paid(id)) {
                        int c = crack.carrier();
                        if (c >= pass.carriers) throw new IllegalStateException("Tag transport: paid cracking on pipe " + id + " names carrier " + c + ", not on the island's list");
                        double kg = Math.min(crack.coefficient() * mass, pass.moved[ALL][l][c] * mw[c]);
                        if (!(kg > 0)) continue;
                        made[t] += kg;
                        if (pass.fixed[j]) { pass.book(pass.nodes.get(j).id(), BoundaryTransfer.Kind.EXCHANGE, -1)[t][c] += kg; continue; }
                        if (sources[t] == null) sources[t] = new double[pass.n][pass.carriers];
                        sources[t][j][c] += kg;
                    }
                }
            }
        }

        void settleBurns(Map<Long, Integer> pipeIndex) {
            var model = pass.model; var mw = model.molarMass();
            for (long id : plan.burnIds()) {
                Integer p = pipeIndex.get(id);
                if (p == null) continue;
                var burn = plan.burn(id); var tags = burn.tags(); var kgPerKg = burn.kgPerKg();
                for (int t : tags) if (t >= pass.tagCount || !model.accountAt(t)) throw new IllegalStateException("Tag transport: a burn on pipe " + id + " uses tag " + t + ", which is no account");
                boolean burnt = false;
                for (int d = 0; d < 2; d++) {
                    int l = 2 * p + d, j = pass.receiver[l];
                    double mass = 0;
                    var carried = new double[pass.carriers];
                    for (int c = 0; c < pass.carriers; c++) { carried[c] = pass.moved[ALL][l][c] * mw[c]; mass += carried[c]; }
                    if (!(mass > 0)) continue;
                    for (int k = 0; k < tags.length; k++) {
                        int t = tags[k]; double kg = mass * kgPerKg[k];
                        if (kg == 0) continue;
                        double by = 0;
                        for (int c = 0; c < pass.carriers; c++) if (model.carriesAt(t, c)) by += carried[c];
                        if (!(by > 0)) throw new IllegalStateException("Tag transport: a burn on pipe " + id + ": no carrier of " + model.tags().get(t).id() + " moved");
                        for (int c = 0; c < pass.carriers; c++) {
                            if (!model.carriesAt(t, c) || !(carried[c] > 0)) continue;
                            double share = kg * (carried[c] / by);
                            pass.book(id, BoundaryTransfer.Kind.DEPOSIT, share > 0 ? 1 : -1)[t][c] += Math.abs(share);
                            if (share > 0) made[t] += share; else used[t] -= share;
                            // A fixed receiver: delivered (a debt: less delivered, turned over by the pass's last block).
                            if (pass.fixed[j]) { pass.book(pass.nodes.get(j).id(), BoundaryTransfer.Kind.EXCHANGE, -1)[t][c] += share; continue; }
                            if (sources[t] == null) sources[t] = new double[pass.n][pass.carriers];
                            sources[t][j][c] += share;
                        }
                        burnt = true;
                    }
                }
                if (burnt) SolverDiagnostics.count(SolverDiagnostics.decokeBurns);
            }
        }

        /** One account's system on one carrier for the salt (WP4d-2): its rows, its right-hand side and its last solution. */
        private static final class SaltSystem {
            final Scoped system; final Rows rows; final double[] b; Solved solved;
            SaltSystem(Scoped system, Rows rows, double[] b) { this.system = system; this.rows = rows; this.b = b; }
        }

        /**
         * The salt at the dry heat sides (WP4d-2, plan 7.5): each account of a live term solved alone per carrier (its
         * right-hand side built once: it books what the fixed nodes supply), then the live links in flow order. Per link, of
         * the gas it moved {@code n_gas}, each gas's moles {@code n = compound's gas moles + account kg / M} (the account
         * with its sign: a debt an earlier side posted counts), {@code p = P n / n_gas} bar,
         * {@code xi = min((reacted(p_a, p_b, K) / P) n_gas, n_a, n_b)} mol of salt; the two accounts' {@code xi M} kg leave
         * as a {@code DEPOSIT} at the pipe and are posted as a debt on the receiver's water carrier (a fixed receiver: less
         * delivered), whose system is solved again so the next link reads it. Each account booked once, with its last solution.
         */
        void settleSalts() {
            var model = pass.model; int n = pass.n, w = model.water();
            var systems = new TreeMap<Long, SaltSystem>();
            for (int t : salted) for (int c = 0; c < pass.carriers; c++) {
                if (!model.carriesAt(t, c)) continue;
                var system = pass.system(c, model.tags().get(t).tagClass());
                var b = pass.rhs(t, c, system, null);
                boolean holds = b != null;
                if (b == null) b = new double[n];
                if (sources[t] != null) for (int i = 0; i < n; i++) if (sources[t][i][c] != 0) { b[i] += sources[t][i][c]; holds = true; }
                if (!holds && c != w) continue;
                var rows = new Rows(n, pass.fixed, pass.junction, system.held, system.removed, pass.donor, pass.receiver, system.moved, pass.heldTotal, pass.removedTotal,
                        pass.movedTotal, pass.outgoing, null, null, pass.filled(c));
                var s = new SaltSystem(system, rows, b);
                solveSalt(s, t, c);
                systems.put((long) t * pass.carriers + c, s);
            }
            for (var s : saltLinks) {
                int l = s.link; double pressure = s.salt.pressureBar();
                double na = (s.compoundA >= 0 ? pass.moved[GAS][l][s.compoundA] : 0) + passage(systems, s.a, l) / s.massA;
                double nb = (s.compoundB >= 0 ? pass.moved[GAS][l][s.compoundB] : 0) + passage(systems, s.b, l) / s.massB;
                if (!(na > 0) || !(nb > 0)) continue;
                double delta = com.wormzjl.icheme.science.reaction.SaltEquilibrium.reacted(pressure * na / s.gas, pressure * nb / s.gas, s.salt.constant());
                double xi = Math.min(delta / pressure * s.gas, Math.min(na, nb));
                if (!(xi > 0)) continue;
                post(systems.get((long) s.a * pass.carriers + w), s.a, l, xi * s.massA);
                post(systems.get((long) s.b * pass.carriers + w), s.b, l, xi * s.massB);
                SolverDiagnostics.count(SolverDiagnostics.saltPostings);
            }
            for (var e : systems.entrySet()) pass.book((int) (e.getKey() / pass.carriers), (int) (e.getKey() % pass.carriers), e.getValue().solved, 0);
        }

        private void solveSalt(SaltSystem s, int t, int c) {
            s.solved = solve(s.rows, new double[][]{s.b}, "carrier " + c + " (" + pass.model.tags().get(t).id() + ", salt)", new boolean[]{pass.model.accountAt(t)}, pass.factors);
            if (s.solved.factored()) { SolverDiagnostics.count(SolverDiagnostics.tagFactorizations); SolverDiagnostics.count(SolverDiagnostics.tagSolves); }
        }

        /** What link {@code l} carried of account {@code t}, kg over its carriers: a donor's solved share, or what a fixed donor supplies. */
        private double passage(Map<Long, SaltSystem> systems, int t, int l) {
            int g = pass.donor[l]; double kg = 0;
            for (int c = 0; c < pass.carriers; c++) {
                var s = systems.get((long) t * pass.carriers + c);
                if (s == null) continue;
                if (!pass.fixed[g]) kg += s.solved.passed()[0][l];
                else if (s.system.moved[l] > 0 && s.system.held[g] > 0) kg += pass.start[g][t][c] * (s.system.moved[l] / s.system.held[g]);
            }
            return kg;
        }

        /** {@code kg} of account {@code t} into the salt at link {@code l}'s pipe, posted as a debt on its receiver's water. */
        private void post(SaltSystem water, int t, int l, double kg) {
            int w = pass.model.water(), j = pass.receiver[l];
            pass.book(pipeIds[l / 2], BoundaryTransfer.Kind.DEPOSIT, -1)[t][w] += kg;
            used[t] += kg;
            // A debt delivered to a fixed node: less left there (the pass's last block turns the negative booking over).
            if (pass.fixed[j]) { pass.book(pass.nodes.get(j).id(), BoundaryTransfer.Kind.EXCHANGE, -1)[t][w] -= kg; return; }
            water.b[j] -= kg;
            solveSalt(water, t, w);
        }

        private static int tag(List<String> ids, String id, Reaction record) {
            int t = ids.indexOf(id);
            if (t < 0) throw new IllegalStateException("Tag transport: record " + record.id() + " names tag " + id + ", which the model's tag axis does not hold");
            return t;
        }

        /** Whether tag {@code t} has a loss or a conversion on the island. */
        boolean term(int t) { return k[t] != null || survive[t] != null; }
        /** Whether tag {@code t} enters a vessel with a salt entry (WP6 P3b): it is then solved alone, by {@link #solveAlone}. */
        boolean entering(int t) { return entry[t] != null; }
        /** Whether node {@code j}'s end state holds water in an aqueous phase. */
        private boolean freeWater(int j) {
            var state = pass.nodes.get(j).state(); int water = pass.model.water(), aqueous = state.slot(FluidThermodynamics.AQUEOUS);
            return water >= 0 && aqueous >= 0 && state.amountsView(aqueous)[water] > 0;
        }
        /**
         * Of {@code amount} of tag {@code t} on carrier {@code c} that link {@code l} converted (a pipe term's share and a salt
         * entry's together): the entry's part lands on the receiver's water as the same tag, the rest is the records' products.
         */
        private void converted(int t, int c, int l, double amount) {
            double e = entry[t] == null || c == pass.model.water() ? 0 : entry[t][l];
            double s = survive[t] == null ? 1 : survive[t][l / 2], all = 1 - s * (1 - e);
            double landed = e > 0 && all > 0 ? amount * (s * e / all) : 0;
            if (landed > 0) {
                int j = pass.receiver[l], water = pass.model.water();
                if (sources[t] == null) sources[t] = new double[pass.n][pass.carriers];
                sources[t][j][water] += landed;
            }
            if (amount - landed > 0) convert(t, c, l, amount - landed);
        }

        /** Tag {@code t} on carrier {@code c} in its own system: its loss on the nodes, its conversion on the links (D-r1, D-r2, D-r4). */
        void solveAlone(int t, int c) {
            var model = pass.model; int n = pass.n, links = pass.donor.length;
            var tagClass = model.tags().get(t).tagClass();
            var system = pass.system(c, tagClass);
            int links_ = pass.donor.length;
            double[] keep = null;
            boolean enters = entry[t] != null && c != model.water();
            if (survive[t] != null || enters) {
                keep = new double[links_];
                for (int l = 0; l < links_; l++) keep[l] = (survive[t] == null ? 1 : survive[t][l / 2]) * (enters ? 1 - entry[t][l] : 1);
            }
            var b = pass.rhs(t, c, system, keep, (amount, l) -> converted(t, c, l, amount));
            boolean holds = b != null;
            if (sources[t] != null) {
                if (b == null) b = new double[n];
                for (int i = 0; i < n; i++) if (sources[t][i][c] > 0) { b[i] += sources[t][i][c]; holds = true; }
            }
            if (!holds) return;
            double[] loss = null, conversion = null;
            if (k[t] != null) {
                loss = new double[n];
                for (int i = 0; i < n; i++) if (!pass.fixed[i]) loss[i] = k[t][i] * dt * system.held[i];
            }
            if (keep != null) {
                conversion = new double[links];
                for (int l = 0; l < links; l++) conversion[l] = 1 - keep[l];
            }
            var rows = new Rows(n, pass.fixed, pass.junction, system.held, system.removed, pass.donor, pass.receiver, system.moved, pass.heldTotal, pass.removedTotal,
                    pass.movedTotal, pass.outgoing, loss, conversion, pass.filled(c));
            var solved = solve(rows, new double[][]{b}, "carrier " + c + " (" + model.tags().get(t).id() + ", alone)", new boolean[]{model.accountAt(t)}, pass.factors);
            if (solved.factored()) { SolverDiagnostics.count(SolverDiagnostics.tagFactorizations); SolverDiagnostics.count(SolverDiagnostics.tagSolves); }
            pass.book(t, c, solved, 0);
            if (solved.reacted() != null) for (int i = 0; i < n; i++) if (solved.reacted()[0][i] > 0) react(t, c, i, solved.reacted()[0][i]);
            if (solved.converted() != null) for (int l = 0; l < links; l++) if (solved.converted()[0][l] > 0) converted(t, c, l, solved.converted()[0][l]);
        }

        /** {@code amount} of tag {@code t} on carrier {@code c} transformed in node {@code i}: split among its records by their {@code k}. */
        private void react(int t, int c, int i, double amount) {
            long id = pass.nodes.get(i).id(); double sum = k[t][i];
            used[t] += amount;
            for (var term : plan.node(id)) if (used_[term.reaction()][0] == t && term.coefficient() > 0) make(term.reaction(), c, i, amount * (term.coefficient() / sum));
        }

        /**
         * {@code amount} of tag {@code t} on carrier {@code c} converted on link {@code l}: split among the pipe's records by
         * {@code -ln(1 - X)}. A threshold term's deposit part {@code d} (WP4s) leaves for the wall: {@code d} of its share is
         * booked as a {@code DEPOSIT} boundary at the pipe, the rest makes the record's products. As every transformation here,
         * a tag is a share of its carrier's mass (S10): the cut's moles do not change, so the deposit takes no moles with it.
         */
        private void convert(int t, int c, int l, double amount) {
            used[t] += amount;
            long pipe = pipeIds[l / 2];
            var terms = plan.pipe(pipe);
            double sum = 0; int whole = 0;
            for (var term : terms) if (used_[term.reaction()][0] == t) { if (term.coefficient() == 1) whole++; else sum += -com.wormzjl.icheme.science.math.DeterministicMath.log1p(-term.coefficient()); }
            for (var term : terms) {
                if (used_[term.reaction()][0] != t || term.coefficient() == 0) continue;
                double share = whole > 0 ? (term.coefficient() == 1 ? 1.0 / whole : 0) : -com.wormzjl.icheme.science.math.DeterministicMath.log1p(-term.coefficient()) / sum;
                if (!(share > 0)) continue;
                double part = amount * share, deposit = part * term.deposit();
                if (deposit > 0) pass.book(pipe, BoundaryTransfer.Kind.DEPOSIT, -1)[t][c] += deposit;
                if (part - deposit > 0) make(term.reaction(), c, pass.receiver[l], part - deposit);
            }
        }

        /** What record {@code r} makes of {@code amount} kg of its first used tag on carrier {@code c}, at node {@code i}. */
        private void make(int r, int c, int i, double amount) {
            var record = plan.reactions().get(r);
            for (int m = 0; m < made_[r].length; m++) {
                int t = made_[r][m]; var make = record.makes().get(m);
                double value = amount * make.ratio();
                int at = place(t, make.placement(), i, c);
                made[t] += value;
                if (pass.fixed[i]) { pass.book(pass.nodes.get(i).id(), BoundaryTransfer.Kind.EXCHANGE, -1)[t][at] += value; continue; }
                if (sources[t] == null) sources[t] = new double[pass.n][pass.carriers];
                sources[t][i][at] += value;
            }
        }

        /**
         * The carrier a made tag {@code t} lands on at node {@code i} (D-r7): {@code c} for {@code same}; for
         * {@code water_else_lightest_cut} the water where the node holds water in the tag's scope (the gas counts for an
         * acid gas), else the cut with the lowest lower bound that carries the tag and holds liquid (ties: the lower index),
         * else {@code c}.
         */
        private int place(int t, Reaction.Placement placement, int i, int c) {
            if (placement == Reaction.Placement.SAME) return c;
            var model = pass.model; int water = model.water();
            int scope = model.tags().get(t).tagClass() == TagKind.TagClass.DISSOLVED ? LIQUID : ALL;
            if (model.carriesAt(t, water) && pass.held[scope][i][water] > 0) return water;
            int target = -1;
            for (int cc = 0; cc < pass.carriers; cc++) {
                double lower = model.cutLowerKelvinAt(cc);
                if (!model.carriesAt(t, cc) || !(pass.held[LIQUID][i][cc] > 0) || Double.isNaN(lower)) continue;
                if (target < 0 || lower < model.cutLowerKelvinAt(target)) target = cc;
            }
            return target >= 0 ? target : c;
        }

        /**
         * The at-once records on their nodes' end amounts, in each node's listed order (D-r6): of the two used tags the
         * smaller by the record's ratio is used up, the other by the same amount, each carrier in proportion to what it holds;
         * the products by the ratio on the first used tag's carriers (or their placement). A record with one used tag and a
         * limit (D-r9) takes the excess {@code e = max(0, sum used - factor * sum limit tag)} over the node's carriers, from
         * each carrier in proportion to the used tag it holds.
         */
        void settleAtOnce() {
            var end = pass.end;
            for (long id : plan.atOnceIds()) {
                Integer at = index.get(id);
                if (at == null || pass.fixed[at]) continue;
                int i = at;
                for (int r : plan.atOnce(id)) {
                    var record = plan.reactions().get(r);
                    if (limit_[r] >= 0) { settleExcess(r, i); continue; }
                    int u1 = used_[r][0], u2 = used_[r][1]; double ratio = record.uses().get(1).ratio();
                    double a = 0, b = 0;
                    for (int c = 0; c < pass.carriers; c++) { a += end[i][u1][c]; b += end[i][u2][c]; }
                    if (!(a > 0) || !(b > 0)) continue;
                    // WP4d-1: a used account with a debt on a carrier reacts its net amount from its carriers above 0.
                    if (mixed(end[i][u1]) || mixed(end[i][u2])) { settleNet(r, i, u1, u2, a, b, ratio); continue; }
                    // x kg of the first used tag react with x * ratio of the second.
                    boolean first = a * ratio <= b;
                    double x = first ? a : b / ratio;
                    double fa = first ? 1 : x / a, fb = first ? x * ratio / b : 1;
                    for (int c = 0; c < pass.carriers; c++) {
                        double used1 = fa == 1 ? end[i][u1][c] : end[i][u1][c] * fa;
                        double used2 = fb == 1 ? end[i][u2][c] : end[i][u2][c] * fb;
                        end[i][u1][c] -= used1; end[i][u2][c] -= used2;
                        if (fa == 1) end[i][u1][c] = 0;
                        if (fb == 1) end[i][u2][c] = 0;
                        used[u1] += used1; used[u2] += used2;
                        for (int m = 0; m < made_[r].length; m++) {
                            var make = record.makes().get(m); int t = made_[r][m];
                            double value = used1 * make.ratio();
                            end[i][t][place(t, make.placement(), i, c)] += value; made[t] += value;
                        }
                    }
                }
            }
        }

        /** Whether {@code row} holds a value below 0 (a debt on an account carrier). */
        private static boolean mixed(double[] row) { for (double v : row) if (v < 0) return true; return false; }

        /**
         * The at-once record {@code r} at node {@code i} where a used tag is an account with a debt on a carrier (WP4d-1): the
         * nets {@code a} and {@code b} react as without one, but each used tag is taken only from its carriers above 0, in
         * proportion to those amounts, so a debt is carried, never used; the products land as without one.
         */
        private void settleNet(int r, int i, int u1, int u2, double a, double b, double ratio) {
            var end = pass.end; var record = plan.reactions().get(r);
            double x = Math.min(a, b / ratio), y = x * ratio, p1 = 0, p2 = 0;
            for (int c = 0; c < pass.carriers; c++) { p1 += Math.max(0, end[i][u1][c]); p2 += Math.max(0, end[i][u2][c]); }
            for (int c = 0; c < pass.carriers; c++) {
                double used1 = end[i][u1][c] > 0 ? end[i][u1][c] * (x / p1) : 0, used2 = end[i][u2][c] > 0 ? end[i][u2][c] * (y / p2) : 0;
                end[i][u1][c] -= used1; end[i][u2][c] -= used2;
                used[u1] += used1; used[u2] += used2;
                for (int m = 0; m < made_[r].length; m++) {
                    var make = record.makes().get(m); int t = made_[r][m];
                    double value = used1 * make.ratio();
                    end[i][t][place(t, make.placement(), i, c)] += value; made[t] += value;
                }
            }
        }

        /** Record {@code r}'s excess at node {@code i} (D-r9): its one used tag above its limit becomes its products. */
        private void settleExcess(int r, int i) {
            var end = pass.end; var record = plan.reactions().get(r);
            int u = used_[r][0], lim = limit_[r]; double factor = ((Reaction.Transfer) record.law()).limit().orElseThrow().factor();
            double held = 0, limit = 0;
            for (int c = 0; c < pass.carriers; c++) { held += end[i][u][c]; limit += end[i][lim][c]; }
            double e = Reaction.excess(held, limit, factor);
            if (!(e > 0) || !(held > 0)) return;
            boolean all = e >= held; double share = all ? 1 : e / held;
            for (int c = 0; c < pass.carriers; c++) {
                double taken = all ? end[i][u][c] : end[i][u][c] * share;
                end[i][u][c] = all ? 0 : end[i][u][c] - taken;
                used[u] += taken;
                for (int m = 0; m < made_[r].length; m++) {
                    var make = record.makes().get(m); int t = made_[r][m];
                    double value = taken * make.ratio();
                    end[i][t][place(t, make.placement(), i, c)] += value; made[t] += value;
                }
            }
        }
    }

    /** One booked total: a node, a kind, a direction; ordered by the three. */
    private record Key(long nodeId, BoundaryTransfer.Kind kind, int direction) implements Comparable<Key> {
        @Override public int compareTo(Key other) {
            int r = Long.compare(nodeId, other.nodeId);
            if (r == 0) r = kind.compareTo(other.kind);
            return r != 0 ? r : Integer.compare(other.direction, direction);
        }
    }
    private static double[][] book(TreeMap<Key, double[][]> booked, long nodeId, BoundaryTransfer.Kind kind, int direction, int tags, int carriers) {
        return booked.computeIfAbsent(new Key(nodeId, kind, direction), key -> new double[tags][carriers]);
    }
}
