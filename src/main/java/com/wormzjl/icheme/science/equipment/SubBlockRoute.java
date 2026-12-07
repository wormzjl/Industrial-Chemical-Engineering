package com.wormzjl.icheme.science.equipment;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLongArray;

/**
 * A line's centre line inside its blocks: straight legs along x, y or z and quarter bends of one radius per block. A block's
 * part runs between the points where the line crosses two of its faces, square to each face. {@link #connect} solves one
 * block's part by trying every chain of at most four legs; {@link #solve} chooses the face points of a run of blocks by
 * least total cost, exactly. Costs are whole numbers of 1e-6, so client and server agree bit for bit.
 */
public final class SubBlockRoute {
    /** A block's part of a centre line: its corner points (ends included), its bend radius, its bends, whether no bend fits. */
    public record Curve(List<double[]> points, double radius, int bends, boolean mitre) {
        public Curve {
            points = List.copyOf(points);
        }
    }

    /** Costs, in 1e-6: a metre of line, a bend, a bend at half the standard radius (more), a corner no bend fits, an off-centre joint. */
    static final double METRE = 1, BEND = 1.5, TIGHT = .5, MITRE = 1.5;

    static final long UNIT = 1_000_000, OFF_CENTRE = 50_000;
    /** The face lattice the search uses: steps of 1/32 m, at most this many from the centre. */
    static final int REACH = 14, SIDE = 2 * REACH + 1, STATES = SIDE * SIDE;

    private SubBlockRoute() {}

    /** The standard bend radius, 1.5 outside diameters (a long-radius elbow). */
    static double standard(double outside) {
        return 1.5 * outside;
    }

    /** Under this radius no bend fits and the corner is a ball: {@code LineGeometry}'s threshold. */
    static double least(double outside) {
        return 1.05 * outside / 2;
    }

    private record Best(Curve curve, long cost) {}

    /**
     * The cheapest centre line from {@code a}, travelling along {@code u}, to {@code b}, travelling along {@code w}: every
     * chain of at most four legs, the first along {@code u}, the last along {@code w}, neighbours on different axes, none
     * against the displacement; an axis two legs share is split evenly. One radius serves the block's bends: 1.5 outside
     * diameters, or what its first and last legs and half of each inner leg leave. Ties go to the chain met first. Null
     * where no axis chain exists (a point on the block's edge, in the plane of the face the other end lies on).
     */
    public static Curve connect(double[] a, double[] u, double[] b, double[] w, double outside) {
        var best = best(a, u, b, w, outside);
        return best == null ? null : best.curve();
    }

    /** A block's cost where no axis chain exists: 100 m, so the search takes it only where its end is fixed there. */
    static final long NO_CHAIN = 100 * UNIT;

    private static Best best(double[] a, double[] u, double[] b, double[] w, double outside) {
        double r0 = standard(outside), rmin = least(outside);
        int first = direction(u), last = direction(w);
        double[] delta = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        Best best = null;
        var chain = new int[4];
        chain[0] = first;
        for (int legs = 1; legs <= 4; legs++) {
            int middle = legs - 2, combos = 1;
            for (int k = 0; k < middle; k++) combos *= 6;
            if (legs == 1 && first != last) continue;
            for (int code = 0; code < combos; code++) {
                int rest = code;
                for (int k = 1; k <= middle; k++, rest /= 6) chain[k] = rest % 6;
                if (legs > 1) chain[legs - 1] = last;
                boolean valid = true;
                var share = new int[3];
                for (int k = 0; k < legs && valid; k++) {
                    int axis = chain[k] >> 1, sign = (chain[k] & 1) == 1 ? 1 : -1;
                    if (k > 0 && axis == chain[k - 1] >> 1) valid = false;
                    if (sign * delta[axis] < 1e-9) valid = false;
                    share[axis]++;
                }
                for (int axis = 0; axis < 3 && valid; axis++)
                    if (share[axis] == 0 && Math.abs(delta[axis]) > 1e-9) valid = false;
                if (!valid) continue;
                var length = new double[legs];
                var points = new ArrayList<double[]>(legs + 1);
                points.add(a.clone());
                double[] at = a.clone();
                double total = 0, radius = r0;
                for (int k = 0; k < legs; k++) {
                    int axis = chain[k] >> 1;
                    length[k] = Math.abs(delta[axis]) / share[axis];
                    total += length[k];
                    at = at.clone();
                    at[axis] += Math.signum(delta[axis]) * length[k];
                    points.add(k == legs - 1 ? b.clone() : at);
                }
                int bends = legs - 1;
                if (bends > 0) {
                    radius = Math.min(radius, Math.min(length[0], length[legs - 1]));
                    for (int k = 1; k < legs - 1; k++) radius = Math.min(radius, length[k] / 2);
                    radius = Math.max(radius, 0);
                }
                boolean mitre = bends > 0 && radius < rmin;
                double run = total - bends * (2 - Math.PI / 2) * radius;
                double cost = METRE * run + BEND * bends
                        + (bends == 0 ? 0 : TIGHT * (r0 / Math.max(radius, rmin) - 1) + (mitre ? MITRE : 0));
                long whole = Math.round(cost * UNIT);
                if (best == null || whole < best.cost())
                    best = new Best(new Curve(points, radius, bends, mitre), whole);
            }
        }
        return best;
    }

    private static int direction(double[] v) {
        for (int axis = 0; axis < 3; axis++) if (Math.abs(v[axis]) > .5) return axis << 1 | (v[axis] > 0 ? 1 : 0);
        throw new IllegalArgumentException("A face pose travels along an axis");
    }

    static int axis(int face) {
        return face < 2 ? 1 : face < 4 ? 2 : 0;
    }

    private static int sign(int face) {
        return (face & 1) == 1 ? 1 : -1;
    }

    private static int signed(int value) {
        value &= 31;
        return value >= 16 ? value - 32 : value;
    }

    /** A packed point's steps along the three world axes on {@code face} (0 along the face's own axis). */
    static int[] steps(int face, int packed) {
        int a = axis(face);
        var out = new int[3];
        out[(a + 1) % 3] = signed(packed);
        out[(a + 2) % 3] = signed(packed >> 5);
        return out;
    }

    static double[] point(int face, int packed) {
        int a = axis(face);
        var s = steps(face, packed);
        var p = new double[] {.5 + s[0] / 32.0, .5 + s[1] / 32.0, .5 + s[2] / 32.0};
        p[a] = face & 1;
        return p;
    }

    private static double[] normal(int face, int direction) {
        var n = new double[3];
        n[axis(face)] = sign(face) * direction;
        return n;
    }

    /**
     * The part of a line in one block, in through face {@code in} at {@code pin}, out through {@code out} at {@code pout};
     * null where no axis chain exists.
     */
    public static Curve cell(int in, int pin, int out, int pout, double outside) {
        return connect(point(in, pin), normal(in, -1), point(out, pout), normal(out, 1), outside);
    }

    // ---- cost tables, by the relative geometry and the outside diameter only ----------------------------------------

    private static final int SPAN = 2 * REACH + 1;
    private static final long UNSET = Long.MIN_VALUE;

    /** One diameter's connector costs, filled entry by entry on first use; any thread may read and fill them. */
    private static final class Tables {
        final double outside;
        final AtomicLongArray straight = unset(SPAN * SPAN), turn = unset(SIDE * SIDE * SPAN);

        Tables(double outside) {
            this.outside = outside;
        }

        private static AtomicLongArray unset(int size) {
            var array = new AtomicLongArray(size);
            for (int k = 0; k < size; k++) array.set(k, UNSET);
            return array;
        }
    }

    private static final Map<Long, Tables> TABLES = new ConcurrentHashMap<>();

    private static Tables tables(double outside) {
        return TABLES.computeIfAbsent(Double.doubleToLongBits(outside), k -> new Tables(outside));
    }

    private static long straight(double outside, int du, int dv) {
        return costOf(best(new double[] {0, .5, .5}, new double[] {1, 0, 0},
                new double[] {1, .5 + du / 32.0, .5 + dv / 32.0}, new double[] {1, 0, 0}, outside));
    }

    private static long turn(double outside, int toward, int along, int across) {
        return costOf(best(new double[] {0, .5 + toward / 32.0, .5}, new double[] {1, 0, 0},
                new double[] {.5 + along / 32.0, 1, .5 + across / 32.0}, new double[] {0, 1, 0}, outside));
    }

    private static long costOf(Best best) {
        return best == null ? NO_CHAIN : best.cost();
    }

    /** A block's cost between two face points; the same in every block the same relative geometry occurs in. */
    static long cost(Tables t, int in, int pin, int out, int pout) {
        int[] i = steps(in, pin), o = steps(out, pout);
        int a = axis(in);
        if (out == (in ^ 1)) {
            int du = Math.abs(o[(a + 1) % 3] - i[(a + 1) % 3]), dv = Math.abs(o[(a + 2) % 3] - i[(a + 2) % 3]);
            if (du >= SPAN || dv >= SPAN) return straight(t.outside, du, dv);
            int index = du * SPAN + dv;
            long value = t.straight.get(index);
            if (value == UNSET) t.straight.set(index, value = straight(t.outside, du, dv));
            return value;
        }
        int b = axis(out), c = 3 - a - b;
        // Toward the leaving face, along the travel in, and across the turn's plane.
        int toward = i[b] * sign(out), along = o[a] * -sign(in), across = Math.abs(o[c] - i[c]);
        if (Math.abs(toward) > REACH || Math.abs(along) > REACH || across >= SPAN) return turn(t.outside, toward, along, across);
        int index = ((toward + REACH) * SIDE + along + REACH) * SPAN + across;
        long value = t.turn.get(index);
        if (value == UNSET) t.turn.set(index, value = turn(t.outside, toward, along, across));
        return value;
    }

    /**
     * The points of the faces between the consecutive blocks of a run, by least total cost. {@code in[i]} is block i's face
     * toward the block before it ({@code in[0]} the fixed first joint's face, or -1 where the run starts open); {@code
     * out[i]} the face toward the next block ({@code out[n-1]} the fixed last joint's face, or -1). {@code first} and
     * {@code last} are the packed points on those fixed faces. Element i of the result is the packed point on the face
     * between block i and block i+1; 0 is the centre. A face point lies between the centre and the run's two end points,
     * axis by axis, so an offset is kept or reduced, never created. An open end costs one metre whatever its point, so the
     * line stays on its own line. Ties go to the point nearer the centre.
     */
    public static int[] solve(int[] in, int[] out, int first, int last, double outside) {
        return solve(in, out, first, last, outside, null);
    }

    /** As {@link #solve(int[], int[], int, int, double)}, adding the number of cost lookups to {@code lookups[0]}. */
    static int[] solve(int[] in, int[] out, int first, int last, double outside, long[] lookups) {
        int n = in.length;
        if (out.length != n) throw new IllegalArgumentException("Unequal run faces");
        if (n < 2) return new int[0];
        var t = tables(outside);
        long count = 0;
        var low = new int[3];
        var high = new int[3];
        for (int e = 0; e < 2; e++) {
            int face = e == 0 ? in[0] : out[n - 1];
            if (face < 0) continue;
            var s = steps(face, e == 0 ? first : last);
            for (int k = 0; k < 3; k++) {
                low[k] = Math.min(low[k], s[k]);
                high[k] = Math.max(high[k], s[k]);
            }
        }
        var allowed = new int[n - 1][];
        for (int i = 0; i < n - 1; i++) {
            var list = new int[STATES];
            int size = 0;
            for (int q = 0; q < STATES; q++) {
                var s = steps(out[i], ORDER[q]);
                boolean inside = true;
                for (int k = 0; k < 3; k++) inside &= s[k] >= low[k] && s[k] <= high[k];
                if (inside) list[size++] = q;
            }
            allowed[i] = java.util.Arrays.copyOf(list, size);
        }
        // togo[i][q]: least cost of blocks i+1 .. n-1 when the face between i and i+1 is at ORDER[q].
        var togo = new long[n - 1][STATES];
        var next = new int[n - 1][STATES];
        for (int i = n - 2; i >= 0; i--) {
            int cellIn = in[i + 1], cellOut = out[i + 1];
            for (int q : allowed[i]) {
                int pin = ORDER[q];
                long off = pin == 0 ? 0 : OFF_CENTRE;
                if (i == n - 2) {
                    // The last block: to its fixed joint, or straight on to an open end.
                    if (cellOut < 0) togo[i][q] = off + UNIT;
                    else {
                        count++;
                        togo[i][q] = off + cost(t, cellIn, pin, cellOut, last);
                    }
                    continue;
                }
                long bestCost = Long.MAX_VALUE;
                int bestNext = 0;
                for (int r : allowed[i + 1]) {
                    count++;
                    long value = cost(t, cellIn, pin, cellOut, ORDER[r]) + togo[i + 1][r];
                    if (value < bestCost) {
                        bestCost = value;
                        bestNext = r;
                    }
                }
                togo[i][q] = off + bestCost;
                next[i][q] = bestNext;
            }
        }
        // The first block: from its fixed joint, or straight from an open start.
        long bestCost = Long.MAX_VALUE;
        int at = 0;
        for (int q : allowed[0]) {
            long head;
            if (in[0] < 0) head = UNIT;
            else {
                count++;
                head = cost(t, in[0], first, out[0], ORDER[q]);
            }
            long value = head + togo[0][q];
            if (value < bestCost) {
                bestCost = value;
                at = q;
            }
        }
        if (lookups != null) lookups[0] += count;
        var between = new int[n - 1];
        for (int i = 0; i < n - 1; i++) {
            between[i] = ORDER[at];
            at = next[i][at];
        }
        return between;
    }

    /** Lattice index to a packed point, nearest the centre first (index 0 is the centre), so ties go toward it. */
    private static final int[] ORDER = order();

    private static int[] order() {
        var all = new ArrayList<int[]>();
        for (int u = -REACH; u <= REACH; u++) for (int v = -REACH; v <= REACH; v++) all.add(new int[] {u, v});
        all.sort((p, q) -> p[0] * p[0] + p[1] * p[1] != q[0] * q[0] + q[1] * q[1]
                ? Integer.compare(p[0] * p[0] + p[1] * p[1], q[0] * q[0] + q[1] * q[1])
                : p[0] != q[0] ? Integer.compare(p[0], q[0]) : Integer.compare(p[1], q[1]));
        var out = new int[all.size()];
        for (int k = 0; k < out.length; k++) out[k] = (all.get(k)[0] & 31) | (all.get(k)[1] & 31) << 5;
        return out;
    }
}
