package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.diagnostics.SolverDiagnostics;
import com.wormzjl.icheme.science.fluid.linalg.SparseLuSolver;
import com.wormzjl.icheme.science.fluid.linalg.SparseMatrix;
import com.wormzjl.icheme.science.fluid.network.ConservativeTransport.BoundaryTransfer;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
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

    /** The carrier's moles of every phase, of the liquids (oil and aqueous), of the gas. */
    static final int ALL = 0, LIQUID = 1, GAS = 2;
    /** The removal kinds a boundary can book against a vessel or junction, in this order in {@link Rows#removed}. */
    static final List<BoundaryTransfer.Kind> REMOVALS = List.of(BoundaryTransfer.Kind.EXCHANGE, BoundaryTransfer.Kind.FLUSH,
            BoundaryTransfer.Kind.VENT, BoundaryTransfer.Kind.SPILL, BoundaryTransfer.Kind.ATMOSPHERE);

    // ---------------------------------------------------------------------------------------------------------------
    // The core, on plain arrays.

    /**
     * One (carrier, scope) system: {@code nodes} nodes, {@code fixed} and {@code junction} by node; {@code held[i]} the
     * carrier's moles at the end, {@code removed[k][i]} what boundaries of removal kind {@code k} ({@link #REMOVALS}) took;
     * directed links {@code donor[l] -> receiver[l]} that moved {@code moved[l]}; and the same three over every compound and
     * phase ({@code heldTotal}, {@code removedTotal}, {@code movedTotal}), read only for a junction whose scope holds and
     * moved nothing. Links from a fixed donor are not read: what it supplies is in the caller's right-hand side.
     * {@code outgoing[i]}: the links whose donor is {@code i}, in ascending index ({@link #outgoing}), so the pass is linear
     * in the links.
     */
    record Rows(int nodes, boolean[] fixed, boolean[] junction, double[] held, double[][] removed, int[] donor, int[] receiver,
                double[] moved, double[] heldTotal, double[][] removedTotal, double[] movedTotal, int[][] outgoing) {
        /** The rows with {@code outgoing} derived from {@code donor}. */
        Rows(int nodes, boolean[] fixed, boolean[] junction, double[] held, double[][] removed, int[] donor, int[] receiver,
             double[] moved, double[] heldTotal, double[][] removedTotal, double[] movedTotal) {
            this(nodes, fixed, junction, held, removed, donor, receiver, moved, heldTotal, removedTotal, movedTotal, TagTransport.outgoing(nodes, donor));
        }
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
     */
    record Solved(double[][] end, double[][] toFixed, double[][][] left, double[][] roundoff, boolean factored) {}

    /**
     * Solves {@code (I - G^T) A = b[t]} for every tag {@code t} of the system with one factorization (none where no link joins
     * two non-fixed nodes: then {@code A = b}), and books the end amounts, the deliveries to fixed nodes and the boundary
     * removals. A negative {@code A_i} below {@code -1e-12} of the largest {@code |b|} is a defect
     * ({@link IllegalStateException} naming {@code what}); a smaller one is set to 0 and the amount that creates booked as
     * entered at the node ({@code roundoff}), so the balance stays closed.
     */
    static Solved solve(Rows rows, double[][] b, String what) {
        int n = rows.nodes(), links = rows.donor().length, kinds = rows.removed().length;
        var keep = new double[n]; var share = new double[links]; var lost = new double[kinds][n]; var outgoing = rows.outgoing();
        for (int i = 0; i < n; i++) {
            if (rows.fixed()[i]) continue;
            double s = rows.held()[i];
            for (int l : outgoing[i]) s += rows.moved()[l];
            for (int k = 0; k < kinds; k++) s += rows.removed()[k][i];
            if (s > 0) {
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
        // The matrix by columns: column i holds 1 on its diagonal and -g_ij in row j for each link of outgoing[i] to a
        // non-fixed j, rows ascending, the shares of links to one row added in link order.
        boolean coupled = false;
        for (int i = 0; i < n && !coupled; i++) {
            if (rows.fixed()[i]) continue;
            for (int l : outgoing[i]) if (!rows.fixed()[rows.receiver()[l]] && share[l] != 0) { coupled = true; break; }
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
                if (!rows.fixed()[i]) for (int l : outgoing[i]) if (!rows.fixed()[rows.receiver()[l]] && share[l] != 0) picked[m++] = l;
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
                    double value = -share[picked[a++]];
                    while (a < m && rows.receiver()[picked[a]] == row) value += -share[picked[a++]];
                    at[next] = row; values[next++] = value;
                }
                if (!diagonal) { at[next] = i; values[next++] = 1; }
                offsets[i + 1] = next;
            }
            at = Arrays.copyOf(at, next); values = Arrays.copyOf(values, next);
            try {
                amounts = SparseLuSolver.factor(SparseMatrix.adopting(n, offsets, at, values)).solveMultiple(b, SparseLuSolver.Verification.UNTIL_VERIFIED);
            } catch (SparseLuSolver.SolveFailure failure) {
                throw new IllegalStateException("Tag transport of " + what + " failed: " + failure.getMessage(), failure);
            }
        }
        var end = new double[tags][n]; var toFixed = new double[tags][links]; var left = new double[tags][kinds][n]; var roundoff = new double[tags][n];
        for (int t = 0; t < tags; t++) {
            double largest = 0;
            for (double value : b[t]) largest = Math.max(largest, Math.abs(value));
            var a = amounts[t];
            for (int i = 0; i < n; i++) {
                if (rows.fixed()[i]) { a[i] = 0; continue; }
                if (!(a[i] >= 0)) {
                    if (!(a[i] >= -1e-12 * largest)) throw new IllegalStateException("Tag transport of " + what + ": node " + i + " ends with " + a[i] + " kg, below -1e-12 of " + largest);
                    // The node's bookings at 0 instead of a[i]: what its non-fixed receivers got from it stays in their
                    // amounts, so the stocks gain -a[i] times the share not sent to them; booked as entered here.
                    double inside = 0;
                    for (int l : outgoing[i]) if (!rows.fixed()[rows.receiver()[l]]) inside += share[l];
                    roundoff[t][i] = -a[i] * Math.max(0, 1 - inside);
                    a[i] = 0;
                }
            }
            for (int i = 0; i < n; i++) {
                if (rows.fixed()[i]) continue;
                end[t][i] = a[i] * keep[i];
                for (int k = 0; k < kinds; k++) left[t][k][i] = a[i] * lost[k][i];
            }
            for (int l = 0; l < links; l++) {
                int i = rows.donor()[l], j = rows.receiver()[l];
                if (!rows.fixed()[i] && rows.fixed()[j]) toFixed[t][l] = a[i] * share[l];
            }
        }
        return new Solved(end, toFixed, left, roundoff, coupled && tags > 0);
    }

    /**
     * Stranding in one vessel (plan 5.4, decision D-e): each {@link TagKind.TagClass#DISSOLVED} tag stranded
     * {@link TagKind.Stranded#HEAVIEST_CUT} or {@link TagKind.Stranded#WATER} on a carrier {@code c} with an amount above 0
     * and no liquid moles {@code liquid[c]} moves to its target: the compound with the largest
     * {@link TagModel#cutLowerKelvinAt} (ties: the higher index) among those that carry the tag and hold liquid, or the water
     * where it carries the tag and holds liquid. Without a target it stays. {@code tags[t][c]} is changed in place.
     */
    static void strand(TagModel model, double[][] tags, double[] liquid) {
        int water = model.water();
        for (int t = 0; t < model.tagCount(); t++) {
            var kind = model.tags().get(t);
            if (kind.tagClass() != TagKind.TagClass.DISSOLVED || kind.stranded() == TagKind.Stranded.STAY) continue;
            int target = -1;
            if (kind.stranded() == TagKind.Stranded.WATER) target = model.carriesAt(t, water) && liquid[water] > 0 ? water : -1;
            else for (int c = 0; c < liquid.length; c++) {
                double lower = model.cutLowerKelvinAt(c);
                if (!model.carriesAt(t, c) || !(liquid[c] > 0) || Double.isNaN(lower)) continue;
                if (target < 0 || lower >= model.cutLowerKelvinAt(target)) target = c;
            }
            if (target < 0) continue;
            for (int c = 0; c < liquid.length; c++) {
                if (c == target || !(tags[t][c] > 0) || liquid[c] != 0) continue;
                tags[t][target] += tags[t][c]; tags[t][c] = 0;
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------------
    // The adapter.

    /**
     * The interval's result with its tags moved: each non-fixed node's inventory {@code withTags} its end amounts, and
     * {@code tagBoundaries} what entered and left. The start amounts are read from {@code initial} by node id (D-c), a
     * {@code null} stock at its defaults. Returns {@code result} itself, after one loop over the nodes, when no node of
     * {@code initial} holds tags.
     */
    public static PassiveIntervalSolver.Result apply(TagModel model, PassiveNetwork initial, PassiveIntervalSolver.Result result) {
        boolean any = false;
        for (var node : initial.reservoirs()) if (node.inventory().tags() != null) { any = true; break; }
        if (!any) return result;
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
        var start = new double[n][][]; var held = new double[3][n][carriers];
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
        var moved = new double[3][links][carriers];
        for (var transfer : result.pipeTransfers()) {
            var p = pipeIndex.get(transfer.pipeId());
            if (p == null) throw new IllegalStateException("Tag transport: pipe " + transfer.pipeId() + " moved fluid but is not in the graph");
            for (int direction = 0; direction < 2; direction++) {
                var rows = (direction == 0 ? transfer.forward() : transfer.reverse()).phaseMoles();
                int l = 2 * p + direction;
                for (int c = 0; c < carriers; c++) {
                    moved[LIQUID][l][c] = rows[0][c] + rows[1][c]; moved[GAS][l][c] = rows[2][c];
                    moved[ALL][l][c] = rows[0][c] + rows[1][c] + rows[2][c];
                }
            }
        }
        // Boundaries at vessels and junctions: removed [kind][scope][node][carrier], added [node][carrier] by kind.
        var scheduled = new HashMap<Long, Integer>();
        for (var transfer : graph.scheduledTransfers()) {
            if (index.containsKey(transfer.id())) throw new IllegalStateException("Tag transport: scheduled transfer " + transfer.id() + " has a node's id");
            scheduled.put(transfer.id(), transfer.node());
        }
        var removed = new double[REMOVALS.size()][3][n][carriers];
        var added = new EnumMap<BoundaryTransfer.Kind, double[][]>(BoundaryTransfer.Kind.class);
        for (var boundary : result.boundaries()) {
            var kind = boundary.kind();
            if (kind == BoundaryTransfer.Kind.HEAT || kind == BoundaryTransfer.Kind.SHAFT) continue;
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
                    case VENT, ATMOSPHERE -> { removed[k][ALL][i][c] += out; removed[k][GAS][i][c] += out; }
                    case SPILL -> { removed[k][ALL][i][c] += out; removed[k][LIQUID][i][c] += out; }
                    case FLUSH -> { removed[k][ALL][i][c] += out; removed[k][LIQUID][i][c] += out; removed[k][GAS][i][c] += out; }
                    case EXCHANGE -> {
                        double all = held[ALL][i][c];
                        removed[k][ALL][i][c] += out;
                        removed[k][LIQUID][i][c] += all > 0 ? out * (held[LIQUID][i][c] / all) : out;
                        removed[k][GAS][i][c] += all > 0 ? out * (held[GAS][i][c] / all) : out;
                    }
                    default -> throw new IllegalStateException("Tag transport: unexpected boundary kind " + kind);
                }
            }
        }
        // The totals over every compound and phase, for a junction whose scope holds and moved nothing.
        var heldTotal = new double[n]; var movedTotal = new double[links]; var removedTotal = new double[REMOVALS.size()][n];
        for (int i = 0; i < n; i++) for (int c = 0; c < carriers; c++) {
            heldTotal[i] += held[ALL][i][c];
            for (int k = 0; k < REMOVALS.size(); k++) removedTotal[k][i] += removed[k][ALL][i][c];
        }
        for (int l = 0; l < links; l++) for (int c = 0; c < carriers; c++) movedTotal[l] += moved[ALL][l][c];

        var end = new double[n][tagCount][carriers];
        var booked = new TreeMap<Key, double[][]>();
        // The kinds of system: BOUND every phase, DISSOLVED the liquids, ACID_GAS row by row the liquids where held, else the gas.
        var classes = TagKind.TagClass.values();
        for (int c = 0; c < carriers; c++) {
            for (var tagClass : classes) {
                var members = new ArrayList<Integer>();
                for (int t = 0; t < tagCount; t++) if (model.tags().get(t).tagClass() == tagClass) members.add(t);
                if (members.isEmpty()) continue;
                // Each node's scope in this system: a donor row reads its own.
                int[] scope = new int[n];
                for (int i = 0; i < n; i++) scope[i] = switch (tagClass) {
                    case BOUND -> ALL;
                    case DISSOLVED -> LIQUID;
                    case ACID_GAS -> {
                        double s = held[LIQUID][i][c];
                        if (!fixed[i]) { for (int l : outgoing[i]) s += moved[LIQUID][l][c]; for (int k = 0; k < REMOVALS.size(); k++) s += removed[k][LIQUID][i][c]; }
                        yield s > 0 ? LIQUID : GAS;
                    }
                };
                double[] heldRow = new double[n]; double[][] removedRow = new double[REMOVALS.size()][n]; double[] movedRow = new double[links];
                for (int i = 0; i < n; i++) {
                    heldRow[i] = held[scope[i]][i][c];
                    for (int k = 0; k < REMOVALS.size(); k++) removedRow[k][i] = removed[k][scope[i]][i][c];
                }
                for (int l = 0; l < links; l++) movedRow[l] = moved[scope[donor[l]]][l][c];
                // Right-hand sides: the start amount, what a boundary added at the default contents, what a fixed node supplied.
                var rhs = new ArrayList<double[]>(); var tags = new ArrayList<Integer>();
                for (int t : members) {
                    var b = new double[n]; boolean holds = false;
                    for (int i = 0; i < n; i++) if (!fixed[i]) { b[i] = start[i][t][c]; holds |= b[i] > 0; }
                    double content = model.profileAt(t, c) * model.molarMassAt(c);
                    if (content > 0) for (var entry : added.entrySet()) for (int i = 0; i < n; i++) {
                        double value = content * entry.getValue()[i][c];
                        if (!(value > 0)) continue;
                        b[i] += value; holds = true;
                        book(booked, nodes.get(i).id(), entry.getKey(), 1, tagCount, carriers)[t][c] += value;
                    }
                    for (int l = 0; l < links; l++) {
                        int g = donor[l], j = receiver[l];
                        if (!fixed[g] || !(movedRow[l] > 0) || !(heldRow[g] > 0) || !(start[g][t][c] > 0)) continue;
                        double supplied = start[g][t][c] * (movedRow[l] / heldRow[g]);
                        book(booked, nodes.get(g).id(), BoundaryTransfer.Kind.EXCHANGE, 1, tagCount, carriers)[t][c] += supplied;
                        if (fixed[j]) book(booked, nodes.get(j).id(), BoundaryTransfer.Kind.EXCHANGE, -1, tagCount, carriers)[t][c] += supplied;
                        else { b[j] += supplied; holds = true; }
                    }
                    if (holds) { rhs.add(b); tags.add(t); }
                }
                if (tags.isEmpty()) continue;
                var rows = new Rows(n, fixed, junction, heldRow, removedRow, donor, receiver, movedRow, heldTotal, removedTotal, movedTotal, outgoing);
                var solved = solve(rows, rhs.toArray(double[][]::new), "carrier " + c + " (" + model.tags().get(tags.getFirst()).id() + ", " + TagKind.jsonName(tagClass) + ")");
                if (solved.factored()) { SolverDiagnostics.count(SolverDiagnostics.tagFactorizations); SolverDiagnostics.count(SolverDiagnostics.tagSolves, tags.size()); }
                for (int m = 0; m < tags.size(); m++) {
                    int t = tags.get(m);
                    for (int i = 0; i < n; i++) {
                        if (fixed[i]) continue;
                        end[i][t][c] = solved.end()[m][i];
                        if (solved.roundoff()[m][i] > 0) book(booked, nodes.get(i).id(), BoundaryTransfer.Kind.FLUSH, 1, tagCount, carriers)[t][c] += solved.roundoff()[m][i];
                        for (int k = 0; k < REMOVALS.size(); k++) if (solved.left()[m][k][i] > 0) book(booked, nodes.get(i).id(), REMOVALS.get(k), -1, tagCount, carriers)[t][c] += solved.left()[m][k][i];
                    }
                    for (int l = 0; l < links; l++) if (solved.toFixed()[m][l] > 0) book(booked, nodes.get(receiver[l]).id(), BoundaryTransfer.Kind.EXCHANGE, -1, tagCount, carriers)[t][c] += solved.toFixed()[m][l];
                }
            }
        }
        var rebuilt = new ArrayList<PassiveNetwork.Reservoir>(n);
        for (int i = 0; i < n; i++) {
            var node = nodes.get(i);
            if (fixed[i]) { rebuilt.add(node); continue; }
            if (node.kind() == PassiveNetwork.NodeKind.RESERVOIR) strand(model, end[i], held[LIQUID][i]);
            rebuilt.add(new PassiveNetwork.Reservoir(node.id(), node.elevation(), node.state(), node.kind(), node.inventory().withTags(TagSet.of(end[i], carriers))));
        }
        var boundaries = new ArrayList<Boundary>(booked.size());
        for (var entry : booked.entrySet()) {
            var kg = TagSet.of(entry.getValue(), carriers);
            if (!kg.zero()) boundaries.add(new Boundary(entry.getKey().nodeId(), entry.getKey().kind(), kg, entry.getKey().direction()));
        }
        return new PassiveIntervalSolver.Result(new PassiveNetwork(rebuilt, graph.pipes(), graph.scheduledTransfers()), result.advancedSeconds(), result.averageMassFlows(),
                result.acceptedSubsteps(), result.rejectedSubsteps(), result.pumpWorkJoule(), result.boundaries(), result.rejectionReasons(), result.endpointModes(),
                result.endpointHeads(), result.endpointFlows(), result.pipeTransfers(), result.observations(), result.towers(), boundaries);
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
