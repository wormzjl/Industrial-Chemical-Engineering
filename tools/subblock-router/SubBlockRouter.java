package com.wormzjl.icheme.science.equipment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Prototype of the sub-block line router (plan: documentation/2026-12-07-cable-routing/SUBBLOCK_ROUTER_PLAN.md). Not mod
 * code. A line's centre line is straights along x, y or z and quarter bends of one radius. A block's part of it runs between the points
 * where it crosses two of the block's faces, square to each face. {@link #connect} solves that part; {@link #solve} chooses
 * the face points of a run of blocks by least cost, exactly.
 */
public final class SubBlockRouter {
    /**
     * Costs. One metre of line is 1 (PipeRoute.STEP). A bend is 1.5 (PipeRoute.ELBOW). A bend at half the standard radius
     * costs TIGHT more. A corner no bend fits costs MITRE more. An off-centre joint costs OFF_CENTRE, so ties go to the
     * centre.
     */
    static final double METRE = 1, BEND = 1.5, TIGHT = .5, MITRE = 1.5, OFF_CENTRE = .05;
    /** The face lattice: steps of 1/32 m, at most this many from the centre. */
    static final int REACH = 14, SIDE = 2 * REACH + 1;
    /** A block's part of a centre line: its corner points (ends included), its bend radius, its bends' total angle in degrees, its length, its cost. */
    public record Curve(List<double[]> points, double radius, double degrees, double length, double cost, boolean mitre) {}

    /** The standard and the least bend radius of a line of outside diameter {@code od}: 1.5 diameters, and LineGeometry's ball-corner threshold. */
    static double standard(double od) {
        return DIAMETERS * od;
    }

    /** The standard bend radius in diameters: 1.5, a long-radius butt-weld elbow (ASME B16.9); -Dbend=4.3 tries a 5 in conduit elbow (24 in radius). */
    static final double DIAMETERS = Double.parseDouble(System.getProperty("bend", "1.5"));

    static double least(double od) {
        return 1.05 * od / 2;
    }

    /**
     * The cheapest centre line from {@code a}, travelling along {@code u}, to {@code b}, travelling along {@code w}. Every
     * straight lies along x, y or z (owner, 2026-12-07) and every bend is a quarter turn, so the line is a chain of at most
     * four legs; every chain of leg directions is tried, none is picked from a list of shapes. An axis two legs share is
     * split evenly between them. One radius serves the block's bends: the standard, or what its shortest leg leaves.
     * {@code ta} and {@code tb} are the straight lengths the end fittings need.
     */
    public static Curve connect(double[] a, double[] u, double[] b, double[] w, double od, double ta, double tb) {
        double r0 = standard(od), rmin = least(od);
        int first = direction(u), last = direction(w);
        double[] delta = {b[0] - a[0], b[1] - a[1], b[2] - a[2]};
        Curve best = null;
        double bestKey = Double.MAX_VALUE;
        var chain = new int[4];
        chain[0] = first;
        int order = 0;
        for (int legs = 1; legs <= 4; legs++) {
            int middle = legs - 2, combos = 1;
            for (int k = 0; k < middle; k++) combos *= 6;
            if (legs == 1 && first != last) continue;
            for (int code = 0; code < combos; code++, order++) {
                int rest = code;
                for (int k = 1; k <= middle; k++, rest /= 6) chain[k] = rest % 6;
                if (legs > 1) chain[legs - 1] = last;
                boolean valid = true;
                var share = new int[3];
                for (int k = 0; k < legs && valid; k++) {
                    int axis = chain[k] >> 1, sign = (chain[k] & 1) == 1 ? 1 : -1;
                    if (k > 0 && chain[k] >> 1 == chain[k - 1] >> 1) valid = false;
                    if (sign * delta[axis] < 1e-9) valid = false;
                    share[axis]++;
                }
                for (int axis = 0; axis < 3 && valid; axis++) if (share[axis] == 0 && Math.abs(delta[axis]) > 1e-9) valid = false;
                if (!valid) continue;
                var length = new double[legs];
                var points = new ArrayList<double[]>();
                points.add(a);
                double[] at = a.clone();
                double total = 0, radius = r0;
                for (int k = 0; k < legs; k++) {
                    int axis = chain[k] >> 1;
                    length[k] = Math.abs(delta[axis]) / share[axis];
                    total += length[k];
                    at = at.clone();
                    at[axis] += Math.signum(delta[axis]) * length[k];
                    points.add(k == legs - 1 ? b : at);
                }
                int bends = legs - 1;
                if (bends > 0) {
                    radius = Math.min(radius, Math.min(length[0] - ta, length[legs - 1] - tb));
                    for (int k = 1; k < legs - 1; k++) radius = Math.min(radius, length[k] / 2);
                    radius = Math.max(radius, 0);
                }
                boolean mitre = bends > 0 && radius < rmin;
                double run = total - bends * (2 - Math.PI / 2) * radius;
                double cost = METRE * run + BEND * bends + (bends == 0 ? 0 : TIGHT * (r0 / Math.max(radius, rmin) - 1) + (mitre ? MITRE : 0));
                double key = cost + 1e-9 * order;
                if (key < bestKey - 1e-12) {
                    bestKey = key;
                    best = new Curve(points, radius, 90.0 * bends, run, cost, mitre);
                }
            }
        }
        return best;
    }

    private static int direction(double[] v) {
        for (int axis = 0; axis < 3; axis++) if (Math.abs(v[axis]) > .5) return axis << 1 | (v[axis] > 0 ? 1 : 0);
        throw new IllegalArgumentException("A face pose travels along an axis");
    }

    private static double angle(double[] a, double[] b) {
        double dot = a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
        double[] c = {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
        return Math.atan2(Math.sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2]), dot);
    }

    static int axis(int face) {
        return face < 2 ? 1 : face < 4 ? 2 : 0;
    }

    static int sign(int face) {
        return (face & 1) == 1 ? 1 : -1;
    }

    static int signed(int value) {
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

    static int pack(int face, int[] steps) {
        int a = axis(face);
        return (steps[(a + 1) % 3] & 31) | (steps[(a + 2) % 3] & 31) << 5;
    }

    static double[] point(int face, int packed) {
        int a = axis(face);
        var s = steps(face, packed);
        var p = new double[] {.5 + s[0] / 32.0, .5 + s[1] / 32.0, .5 + s[2] / 32.0};
        p[a] = face & 1;
        return p;
    }

    static double[] normal(int face, int direction) {
        var n = new double[3];
        n[axis(face)] = sign(face) * direction;
        return n;
    }

    /** The part of a line in one block, in from {@code in} at {@code pin}, out of {@code out} at {@code pout}. */
    public static Curve cell(int in, int pin, int out, int pout, double od, double ta, double tb) {
        return connect(point(in, pin), normal(in, -1), point(out, pout), normal(out, 1), od, ta, tb);
    }

    // ---- cost tables, by the relative geometry only ------------------------------------------------------------------

    private final double od;
    private final double[][] straight = new double[2 * REACH + 1][2 * REACH + 1];
    private final double[][][] turn = new double[SIDE][SIDE][2 * REACH + 1];
    public long connects, lookups;
    /** Whether a face's candidates are only the points between the centre and the run's two end points, axis by axis (-Dbox=false: every lattice point). */
    public boolean box = !"false".equals(System.getProperty("box"));

    public SubBlockRouter(double od) {
        this.od = od;
        for (var row : straight) Arrays.fill(row, Double.NaN);
        for (var plane : turn) for (var row : plane) Arrays.fill(row, Double.NaN);
    }

    /** The cost of a block's part between two face points; the same for every block the same relative geometry occurs in. */
    public double cost(int in, int pin, int out, int pout) {
        lookups++;
        int[] i = steps(in, pin), o = steps(out, pout);
        int a = axis(in);
        if (out == (in ^ 1)) {
            int du = Math.abs(o[(a + 1) % 3] - i[(a + 1) % 3]), dv = Math.abs(o[(a + 2) % 3] - i[(a + 2) % 3]);
            if (Double.isNaN(straight[du][dv])) {
                connects++;
                straight[du][dv] = connect(new double[] {0, .5, .5}, new double[] {1, 0, 0},
                        new double[] {1, .5 + du / 32.0, .5 + dv / 32.0}, new double[] {1, 0, 0}, od, 0, 0).cost();
            }
            return straight[du][dv];
        }
        int b = axis(out), c = 3 - a - b;
        // Toward the leaving face, along the travel in, and across the turn's plane.
        int toward = i[b] * sign(out), along = o[a] * -sign(in), across = Math.abs(o[c] - i[c]);
        if (Double.isNaN(turn[toward + REACH][along + REACH][across])) {
            connects++;
            turn[toward + REACH][along + REACH][across] = connect(new double[] {0, .5 + toward / 32.0, .5}, new double[] {1, 0, 0},
                    new double[] {.5 + along / 32.0, 1, .5 + across / 32.0}, new double[] {0, 1, 0}, od, 0, 0).cost();
        }
        return turn[toward + REACH][along + REACH][across];
    }

    /**
     * The points of the faces between the consecutive blocks of a run, by least total cost (dynamic programming over every
     * lattice point of every face). {@code in}, {@code out}, {@code first}, {@code last} as ConduitGeometry.carried. Ties go to
     * the lower cost-to-go first met in lattice order, from the run's last block back, so the answer is one function of the run.
     */
    public int[] solve(int[] in, int[] out, int first, int last) {
        int n = in.length;
        if (n < 2) return new int[0];
        int states = SIDE * SIDE;
        // The world steps the run's points may take, axis by axis: between the centre and the two end points.
        var low = new int[3];
        var high = new int[3];
        if (box) {
            for (int e = 0; e < 2; e++) {
                int face = e == 0 ? in[0] : out[n - 1];
                if (face < 0) continue;
                var s = steps(face, e == 0 ? first : last);
                for (int k = 0; k < 3; k++) {
                    low[k] = Math.min(low[k], s[k]);
                    high[k] = Math.max(high[k], s[k]);
                }
            }
        } else {
            Arrays.fill(low, -REACH);
            Arrays.fill(high, REACH);
        }
        var allowed = new int[n - 1][];
        for (int i = 0; i < n - 1; i++) {
            var list = new ArrayList<Integer>();
            for (int q = 0; q < states; q++) {
                var s = steps(out[i], ORDER[q]);
                boolean inside = true;
                for (int k = 0; k < 3; k++) inside &= s[k] >= low[k] && s[k] <= high[k];
                if (inside) list.add(q);
            }
            allowed[i] = list.stream().mapToInt(Integer::intValue).toArray();
        }
        // togo[i][q]: least cost of blocks i+1 .. n-1 when the face between i and i+1 is at q.
        var togo = new double[n - 1][states];
        var next = new int[n - 1][states];
        for (int i = n - 2; i >= 0; i--) {
            int cellIn = in[i + 1], cellOut = out[i + 1];
            for (int q : allowed[i]) {
                int pin = packed(cellIn, q);
                double off = pin == 0 ? 0 : OFF_CENTRE;
                if (i == n - 2) {
                    // The last block: to its fixed joint, or straight on to an open end.
                    togo[i][q] = off + (cellOut < 0 ? METRE : cost(cellIn, pin, cellOut, last));
                    continue;
                }
                double bestCost = Double.MAX_VALUE;
                int bestNext = 0;
                for (int r : allowed[i + 1]) {
                    double value = cost(cellIn, pin, cellOut, packed(cellOut, r)) + togo[i + 1][r];
                    if (value < bestCost - 1e-9) {
                        bestCost = value;
                        bestNext = r;
                    }
                }
                togo[i][q] = off + bestCost;
                next[i][q] = bestNext;
            }
        }
        // The first block: from its fixed joint, or straight from an open start.
        double bestCost = Double.MAX_VALUE;
        int at = 0;
        for (int q : allowed[0]) {
            double head = in[0] < 0 ? METRE : cost(in[0], first, out[0], packed(out[0], q));
            double value = head + togo[0][q];
            if (value < bestCost - 1e-9) {
                bestCost = value;
                at = q;
            }
        }
        total = bestCost;
        var between = new int[n - 1];
        for (int i = 0; i < n - 1; i++) {
            between[i] = packed(out[i], at);
            at = next[i][at];
        }
        return between;
    }

    public double total;

    /** Lattice index to a packed point; index 0 is the centre, so ties go to it first. */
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

    private static int packed(int face, int index) {
        return ORDER[index];
    }

    /** The total cost of a run with given points between its blocks (to compare another rule's points on the same scale). */
    public double evaluate(int[] in, int[] out, int first, int last, int[] between) {
        double sum = 0;
        for (int i = 0; i < in.length; i++) {
            int pin = i == 0 ? first : between[i - 1], pout = i == in.length - 1 ? last : between[i];
            boolean openIn = in[i] < 0, openOut = out[i] < 0;
            sum += openIn || openOut ? METRE : cost(in[i], pin, out[i], pout);
            if (i > 0 && pin != 0) sum += OFF_CENTRE;
        }
        return sum;
    }
}
