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

    /** As {@link #connect}, with the first and last legs limiting the radius or not (the search's tables). */
    static Curve connect(double[] a, double[] u, double[] b, double[] w, double outside, boolean firstLimits, boolean lastLimits) {
        var best = best(a, u, b, w, outside, firstLimits, lastLimits);
        return best == null ? null : best.curve();
    }

    /** A block's cost where no axis chain exists: 100 m, so the search takes it only where its end is fixed there. */
    static final long NO_CHAIN = 100 * UNIT;

    /** The cost of {@link #connect}'s chain (1e-6 units), or -1 where there is none; for tests. */
    static long cost(double[] a, double[] u, double[] b, double[] w, double outside) {
        var best = best(a, u, b, w, outside);
        return best == null ? -1 : best.cost();
    }

    private static Best best(double[] a, double[] u, double[] b, double[] w, double outside) {
        return best(a, u, b, w, outside, true, true);
    }

    /**
     * As {@link #best(double[], double[], double[], double[], double)}; {@code first} and {@code last} say whether the
     * first and last legs limit the bend radius (a leg that ends at a face another cable continues through does not:
     * its bend may reach across the face).
     */
    private static Best best(double[] a, double[] u, double[] b, double[] w, double outside, boolean firstLimits, boolean lastLimits) {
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
                    if (firstLimits) radius = Math.min(radius, length[0]);
                    if (lastLimits) radius = Math.min(radius, length[legs - 1]);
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

    // ---- bends across block faces: what a cable cell draws, from its key and the cable cells beside it -----------------

    /** A cable cell's chain: in through face {@code a} at {@code pa}, out through {@code b} at {@code pb}; legs in 1/128 m. */
    public record Chain(int a, int b, int pa, int pb, List<double[]> points, int[] legs) {
        public Chain {
            points = List.copyOf(points);
            legs = legs.clone();
        }

        /** The number of bends. */
        public int bends() {
            return legs.length - 1;
        }
    }

    /**
     * The chain a cable cell's key draws (its lowest joint face first), or null: no joint, a junction of three or more, or
     * no axis chain. A one-joint cell runs straight on to its opposite face at its joint's point.
     */
    public static Chain chain(int joints, long offsets, double outside) {
        int count = Integer.bitCount(joints);
        if (count < 1 || count > 2) return null;
        int a = Integer.numberOfTrailingZeros(joints), b = count == 2 ? Integer.numberOfTrailingZeros(joints & ~(1 << a)) : a ^ 1;
        int pa = (int) (offsets >> 10 * a) & 1023, pb = count == 2 ? (int) (offsets >> 10 * b) & 1023 : pa;
        var curve = cell(a, pa, b, pb, outside);
        if (curve == null) return null;
        var points = curve.points();
        var legs = new int[points.size() - 1];
        for (int k = 0; k < legs.length; k++) {
            double d = 0;
            for (int axis = 0; axis < 3; axis++) d += Math.abs(points.get(k + 1)[axis] - points.get(k)[axis]);
            legs[k] = (int) Math.round(d * 128);
        }
        return new Chain(a, b, pa, pb, points, legs);
    }

    /** The cable cells beside a cell: the key at offset ({@code dx}, {@code dy}, {@code dz}) blocks, or null where none is. */
    @FunctionalInterface
    public interface Around {
        ConduitGeometry.Key at(int dx, int dy, int dz);

        Around NONE = (dx, dy, dz) -> null;
    }

    /**
     * What a cell beyond a joined face lends a bend that reaches across it: {@code room}, the length of its leg from the
     * shared face to its first bend (a block where it has none), and whether that leg ends in a bend. Lengths in 1/128 m.
     */
    public record Lend(int room, boolean bend) {
        public static final Lend NONE = new Lend(0, false);
    }

    /**
     * What a cable cell draws: per bend its radius in 1/128 m (a ball corner under {@link #least}), and per end face (its
     * chain's {@code a} and {@code b}) how far the neighbour's bend reaches in through it and whether the face is crossed
     * (a bend crosses or reaches through it: neither cell draws a collar there).
     */
    public record Bends(Chain chain, int[] radii, int reachA, int reachB, boolean crossedA, boolean crossedB) {
        public Bends {
            radii = radii.clone();
        }

        /** Whether nothing reaches in: a cell whose points are all centred then keeps its fitted mesh. */
        public boolean unreached() {
            return reachA == 0 && reachB == 0;
        }

        /**
         * The values a cell's model depends on beyond its key, packed for comparison: each bend's radius, both reaches,
         * both crossings.
         */
        public long code() {
            long code = 0;
            for (int k = 0; k < radii.length; k++) code |= (long) (radii[k] & 255) << 8 * k;
            return code | (long) (reachA & 255) << 32 | (long) (reachB & 255) << 40 | (crossedA ? 1L << 48 : 0) | (crossedB ? 1L << 49 : 0);
        }
    }

    /** The bends a packed {@link Bends#code} names for {@code key}; null where the key draws no chain. */
    public static Bends decode(ConduitGeometry.Key key, long code) {
        var c = chain(key.joints(), key.offsets(), key.medium().outside());
        if (c == null) return null;
        var radii = new int[c.bends()];
        for (int k = 0; k < radii.length; k++) radii[k] = (int) (code >> 8 * k) & 255;
        return new Bends(c, radii, (int) (code >> 32) & 255, (int) (code >> 40) & 255, (code >> 48 & 1) != 0, (code >> 49 & 1) != 0);
    }

    /** The standard bend radius in 1/128 m. */
    static int standardSteps(double outside) {
        return (int) Math.round(standard(outside) * 128);
    }

    /**
     * What {@code n} lends across its face {@code face} to a cable meeting it there at {@code point}: nothing where it is
     * no cable of that medium, has no joint there at that point, is a junction, or has no chain.
     */
    static Lend lend(ConduitGeometry.Key n, int face, int point, CableMedium medium) {
        if (n == null || n.medium() != medium || (n.joints() & 1 << face) == 0) return Lend.NONE;
        if (((int) (n.offsets() >> 10 * face) & 1023) != point) return Lend.NONE;
        var c = chain(n.joints(), n.offsets(), medium.outside());
        if (c == null) return Lend.NONE;
        if (c.bends() == 0) return new Lend(128, false);
        return new Lend(face == c.a() ? c.legs()[0] : c.legs()[c.legs().length - 1], true);
    }

    /** Each bend's radius: the standard, or what the legs beside it leave; an end leg merges with the room lent beyond its face. */
    static int[] radii(Chain c, Lend atA, Lend atB, double outside) {
        int bends = c.bends(), last = c.legs().length - 1;
        var radii = new int[bends];
        for (int k = 1; k <= bends; k++) radii[k - 1] = Math.min(standardSteps(outside), Math.min(capacity(c, k - 1, atA, atB), capacity(c, k, atA, atB)));
        return radii;
    }

    private static int capacity(Chain c, int leg, Lend atA, Lend atB) {
        int length = c.legs()[leg], last = c.legs().length - 1;
        if (leg == 0) return (length + atA.room()) / (atA.bend() ? 2 : 1);
        if (leg == last) return (length + atB.room()) / (atB.bend() ? 2 : 1);
        return length / 2;
    }

    private static int[] stepOf(int face) {
        return LineGeometry.STEPS[face];
    }

    /**
     * The bends a cable cell draws: its own chain, each bend's radius with the room the cells beyond its faces lend, and
     * how far their bends reach in. Null where the key draws no chain (no joint, a junction, a point on the block's edge).
     */
    public static Bends bends(ConduitGeometry.Key self, Around around) {
        double outside = self.medium().outside();
        var c = chain(self.joints(), self.offsets(), outside);
        if (c == null) return null;
        var lends = new Lend[2];
        var reach = new int[2];
        for (int end = 0; end < 2; end++) {
            int face = end == 0 ? c.a() : c.b(), point = end == 0 ? c.pa() : c.pb();
            if ((self.joints() & 1 << face) == 0) {
                lends[end] = Lend.NONE;
                continue;
            }
            var s = stepOf(face);
            var n = around.at(s[0], s[1], s[2]);
            lends[end] = lend(n, face ^ 1, point, self.medium());
            if (!lends[end].bend()) continue;
            // The neighbour's bend at the end of the shared leg, by the same rule: this cell lends to it, and so does its far neighbour.
            var nc = chain(n.joints(), n.offsets(), outside);
            int near = face ^ 1, far = near == nc.a() ? nc.b() : nc.a(), farPoint = near == nc.a() ? nc.pb() : nc.pa();
            Lend fromSelf = lend(self, face, point, self.medium()), fromFar = Lend.NONE;
            if ((n.joints() & 1 << far) != 0) {
                var f = stepOf(far);
                fromFar = lend(around.at(s[0] + f[0], s[1] + f[1], s[2] + f[2]), far ^ 1, farPoint, self.medium());
            }
            var nr = near == nc.a() ? radii(nc, fromSelf, fromFar, outside) : radii(nc, fromFar, fromSelf, outside);
            int adjacent = near == nc.a() ? nr[0] : nr[nr.length - 1];
            reach[end] = Math.max(0, adjacent - lends[end].room());
        }
        var radii = radii(c, lends[0], lends[1], outside);
        int last = c.legs().length - 1;
        boolean overA = radii.length > 0 && radii[0] > c.legs()[0], overB = radii.length > 0 && radii[radii.length - 1] > c.legs()[last];
        return new Bends(c, radii, reach[0], reach[1], reach[0] > 0 || overA, reach[1] > 0 || overB);
    }

    // ---- cost tables, by the relative geometry and the outside diameter only ----------------------------------------

    private static final int SPAN = 2 * REACH + 1;
    private static final long UNSET = Long.MIN_VALUE;

    /**
     * One diameter's connector costs for one place in a run, filled entry by entry on first use; any thread may read and
     * fill them. {@code first} and {@code last}: whether the block's first and last legs limit its bend radius.
     */
    private static final class Tables {
        final double outside;
        final boolean first, last;
        final AtomicLongArray straight = unset(SPAN * SPAN), turn = unset(SIDE * SIDE * SPAN);

        Tables(double outside, boolean first, boolean last) {
            this.outside = outside;
            this.first = first;
            this.last = last;
        }

        private static AtomicLongArray unset(int size) {
            var array = new AtomicLongArray(size);
            for (int k = 0; k < size; k++) array.set(k, UNSET);
            return array;
        }
    }

    /** Per diameter: the run's first block (its first leg ends at the fixed joint), a middle block, the last block. */
    private static final Map<Long, Tables[]> TABLES = new ConcurrentHashMap<>();

    private static Tables[] tables(double outside) {
        return TABLES.computeIfAbsent(Double.doubleToLongBits(outside), k -> new Tables[] {
            new Tables(outside, true, false), new Tables(outside, false, false), new Tables(outside, false, true)});
    }

    private static long straight(Tables t, int du, int dv) {
        return costOf(best(new double[] {0, .5, .5}, new double[] {1, 0, 0},
                new double[] {1, .5 + du / 32.0, .5 + dv / 32.0}, new double[] {1, 0, 0}, t.outside, t.first, t.last));
    }

    private static long turn(Tables t, int toward, int along, int across) {
        return costOf(best(new double[] {0, .5 + toward / 32.0, .5}, new double[] {1, 0, 0},
                new double[] {.5 + along / 32.0, 1, .5 + across / 32.0}, new double[] {0, 1, 0}, t.outside, t.first, t.last));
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
            if (du >= SPAN || dv >= SPAN) return straight(t, du, dv);
            int index = du * SPAN + dv;
            long value = t.straight.get(index);
            if (value == UNSET) t.straight.set(index, value = straight(t, du, dv));
            return value;
        }
        int b = axis(out), c = 3 - a - b;
        // Toward the leaving face, along the travel in, and across the turn's plane.
        int toward = i[b] * sign(out), along = o[a] * -sign(in), across = Math.abs(o[c] - i[c]);
        if (Math.abs(toward) > REACH || Math.abs(along) > REACH || across >= SPAN) return turn(t, toward, along, across);
        int index = ((toward + REACH) * SIDE + along + REACH) * SPAN + across;
        long value = t.turn.get(index);
        if (value == UNSET) t.turn.set(index, value = turn(t, toward, along, across));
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
        // A bend may reach across a face into the next block, so only the run's fixed ends limit an end leg's radius.
        var t = tables(outside);
        Tables firstBlock = t[0], middle = t[1], lastBlock = t[2];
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
                        togo[i][q] = off + cost(lastBlock, cellIn, pin, cellOut, last);
                    }
                    continue;
                }
                long bestCost = Long.MAX_VALUE;
                int bestNext = 0;
                for (int r : allowed[i + 1]) {
                    count++;
                    long value = cost(middle, cellIn, pin, cellOut, ORDER[r]) + togo[i + 1][r];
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
                head = cost(firstBlock, in[0], first, out[0], ORDER[q]);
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
