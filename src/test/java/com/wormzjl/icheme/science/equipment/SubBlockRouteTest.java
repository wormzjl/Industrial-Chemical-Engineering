package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SubBlockRouteTest {
    private static final double OD = .125;
    /** The air cooler's FE gland: 11 steps west and 10 below centre on the south face of the cable's first block. */
    private static final int GLAND = pack(-11, -10);

    private static int pack(int u, int v) {
        return (u & 31) | (v & 31) << 5;
    }

    /** The solved points, the run's bend radii in route order (m) and the furthest any bend reaches through a face (1/128 m). */
    private record Run(int[] between, double[] radii, int reach) {}

    /** A run as the layout writes it, drawn by the cross-face rule: each cell's bends with the cells beside it. */
    static Run run(int[] in, int[] out, int first, int last) {
        var between = SubBlockRoute.solve(in, out, first, last, OD);
        int n = in.length;
        var keys = new java.util.HashMap<java.util.List<Integer>, ConduitGeometry.Key>();
        var at = new int[n][];
        int[] p = new int[3];
        for (int i = 0; i < n; i++) {
            at[i] = p.clone();
            var key = new ConduitGeometry.Key(0, 0, CableMedium.POWER);
            int pin = i == 0 ? first : between[i - 1], pout = i == n - 1 ? last : between[i];
            if (in[i] >= 0) key = key.connect(in[i], step(pin), step(pin >> 5));
            if (out[i] >= 0) key = key.connect(out[i], step(pout), step(pout >> 5));
            keys.put(java.util.List.of(p[0], p[1], p[2]), key);
            if (out[i] >= 0) for (int k = 0; k < 3; k++) p[k] += LineGeometry.STEPS[out[i]][k];
        }
        var radii = new java.util.ArrayList<Double>();
        int reach = 0;
        var all = new SubBlockRoute.Bends[n];
        for (int i = 0; i < n; i++) {
            int[] here = at[i];
            var b = SubBlockRoute.bends(keys.get(java.util.List.of(here[0], here[1], here[2])),
                    (dx, dy, dz) -> keys.get(java.util.List.of(here[0] + dx, here[1] + dy, here[2] + dz)));
            assertNotNull(b);
            all[i] = b;
            for (int k = 1; k < b.chain().points().size(); k++) {
                int moved = 0;
                for (int axis = 0; axis < 3; axis++) if (Math.abs(b.chain().points().get(k)[axis] - b.chain().points().get(k - 1)[axis]) > 1e-12) moved++;
                assertEquals(1, moved, "every leg lies on one axis");
            }
            boolean forward = in[i] >= 0 ? b.chain().a() == in[i] : b.chain().b() == out[i];
            var r = b.radii();
            for (int k = 0; k < r.length; k++) radii.add(r[forward ? k : r.length - 1 - k] / 128.0);
            reach = Math.max(reach, Math.max(b.reachA(), b.reachB()));
        }
        // Seams: through every joined face, the reach one cell sees is the overhang of the other's bend, never both.
        for (int i = 0; i + 1 < n; i++) {
            int f = out[i];
            assertEquals(overhang(all[i], f), reachThrough(all[i + 1], f ^ 1));
            assertEquals(overhang(all[i + 1], f ^ 1), reachThrough(all[i], f));
            assertFalse(overhang(all[i], f) > 0 && overhang(all[i + 1], f ^ 1) > 0);
        }
        return new Run(between, radii.stream().mapToDouble(Double::doubleValue).toArray(), reach);
    }

    /** How far a cell's own bend reaches out through its face {@code face}. */
    static int overhang(SubBlockRoute.Bends b, int face) {
        var r = b.radii();
        var legs = b.chain().legs();
        if (r.length == 0) return 0;
        return Math.max(0, face == b.chain().a() ? r[0] - legs[0] : r[r.length - 1] - legs[legs.length - 1]);
    }

    static int reachThrough(SubBlockRoute.Bends b, int face) {
        return face == b.chain().a() ? b.reachA() : face == b.chain().b() ? b.reachB() : 0;
    }

    /** Every gland point of a grid, every way out and next turn, the far end fixed and free: seams close, legs on axes. */
    @Test
    void everyRunsSeamsClose() {
        int[] grid = {-14, -11, -6, 0, 5, 10, 14};
        for (int u : grid)
            for (int v : grid)
                for (int a = 0; a < 6; a++) {
                    if (a == 3) continue;
                    for (int b = 0; b < 6; b++) {
                        if (b == (a ^ 1)) continue;
                        run(new int[] {3, a ^ 1, b ^ 1}, new int[] {a, b, b}, pack(u, v), 0);
                        run(new int[] {3, a ^ 1, b ^ 1, b ^ 1}, new int[] {a, b, b, -1}, pack(u, v), 0);
                    }
                }
    }

    private static int step(int packed) {
        int value = packed & 31;
        return value >= 16 ? value - 32 : value;
    }

    private static void assertOnAxes(SubBlockRoute.Curve c) {
        var p = c.points();
        assertTrue(p.size() >= 2);
        for (int k = 1; k < p.size(); k++) {
            int moved = 0;
            for (int axis = 0; axis < 3; axis++) if (Math.abs(p.get(k)[axis] - p.get(k - 1)[axis]) > 1e-12) moved++;
            assertEquals(1, moved, "every leg lies on one axis");
        }
        assertEquals(p.size() - 2, c.bends());
    }

    private static void expect(int first, int[] in, int[] out, int[] between, double... radii) {
        var r = run(in, out, first, 0);
        assertArrayEquals(between, r.between());
        assertArrayEquals(radii, r.radii(), 1e-12);
    }

    @Test
    void theAirCoolersGlandRunsAsThePlanMeasuredThem() {
        // Down, then east to the supply: the drop keeps the gland's 11 steps west, the second turn takes them.
        expect(GLAND, new int[] {3, 1, 4}, new int[] {0, 5, 5}, new int[] {672, 0}, .1875, .1875);
        // Down two, then east: the offset is kept through the straight block.
        expect(GLAND, new int[] {3, 1, 1}, new int[] {0, 0, 5}, new int[] {672, 672}, .1875, .1875);
        // Down, then north to a centred far end: one square jog more; the last bend borrows room across the face.
        expect(GLAND, new int[] {3, 1, 3}, new int[] {0, 2, 2}, new int[] {0, 0}, .171875, .171875, .1875);
        // The same with the far end open: the line stays on the gland's line.
        expect(GLAND, new int[] {3, 1, 3, 3}, new int[] {0, 2, 2, -1}, new int[] {672, 21, 21}, .1875, .1875);
        // Up, to the near side, straight ahead: centred far end, then an open far end.
        expect(GLAND, new int[] {3, 0}, new int[] {1, 1}, new int[] {0}, .171875, .171875);
        expect(GLAND, new int[] {3, 0, 0}, new int[] {1, 1, -1}, new int[] {672, 672}, .1875);
        expect(GLAND, new int[] {3, 5}, new int[] {4, 4}, new int[] {0}, .15625, .15625);
        expect(GLAND, new int[] {3, 5, 5}, new int[] {4, 4, -1}, new int[] {22, 22}, .1875);
        assertEquals(4, run(new int[] {3, 5, 5}, new int[] {4, 4, -1}, GLAND, 0).reach(), "the bend reaches 1/32 m through the west face");
        // The cell's key draws its chain from its lowest face (north), so the tied jogs come in that order.
        expect(GLAND, new int[] {3, 3}, new int[] {2, 2}, new int[] {0}, .171875, .15625, .15625);
        expect(GLAND, new int[] {3, 3, 3}, new int[] {2, 2, -1}, new int[] {GLAND, GLAND});
        // The glands 14 steps to either side.
        int west = pack(-14, -10), east = pack(14, -10);
        expect(west, new int[] {3, 5, 5}, new int[] {4, 4, -1}, new int[] {22, 22}, .1875);
        assertEquals(16, run(new int[] {3, 5, 5}, new int[] {4, 4, -1}, west, 0).reach(), "the bend reaches 4/32 m through the west face");
        expect(west, new int[] {3, 1, 4}, new int[] {0, 5, 5}, new int[] {576, 0}, .1875, .1875);
        expect(east, new int[] {3, 1, 4}, new int[] {0, 5, 5}, new int[] {448, 0}, .1875, .1875);
        expect(east, new int[] {3, 1, 1}, new int[] {0, 0, 5}, new int[] {96, 96}, .171875, .171875, .1875);
    }

    /** A block's chain is the same whether or not its end legs limit the radius, for every relative position. */
    @Test
    void theChainDoesNotDependOnWhetherItsEndLegsLimitTheRadius() {
        int positions = 0;
        for (int du = 0; du <= 28; du++)
            for (int dv = 0; dv <= 28; dv++) {
                double[] a = {0, .5, .5}, u = {1, 0, 0}, b = {1, .5 + du / 32.0, .5 + dv / 32.0};
                assertSameChain(limited(a, u, b, u, true), limited(a, u, b, u, false));
                assertSameEnds(a, u, b, u);
                positions++;
            }
        for (int toward = -14; toward <= 14; toward++)
            for (int along = -14; along <= 14; along++)
                for (int across = 0; across <= 28; across++) {
                    double[] a = {0, .5 + toward / 32.0, .5}, u = {1, 0, 0}, b = {.5 + along / 32.0, 1, .5 + across / 32.0}, w = {0, 1, 0};
                    assertSameChain(limited(a, u, b, w, true), limited(a, u, b, w, false));
                    assertSameEnds(a, u, b, w);
                    positions++;
                }
        assertEquals(25_230, positions);
    }

    /**
     * The chain from either face of a pair costs the same and has the same leg at each face, so what a cell lends across a
     * face does not depend on which of its faces is the lower.
     */
    private static void assertSameEnds(double[] a, double[] u, double[] b, double[] w) {
        double[] nu = {-u[0], -u[1], -u[2]}, nw = {-w[0], -w[1], -w[2]};
        var p = SubBlockRoute.connect(a, u, b, w, OD);
        var q = SubBlockRoute.connect(b, nw, a, nu, OD);
        assertEquals(p == null, q == null);
        if (p == null) return;
        assertEquals(cost(p), cost(q));
        var pp = p.points();
        var qp = q.points();
        assertEquals(distance(pp.get(0), pp.get(1)), distance(qp.get(qp.size() - 1), qp.get(qp.size() - 2)), 1e-12, "the leg at the first face");
        assertEquals(distance(pp.get(pp.size() - 1), pp.get(pp.size() - 2)), distance(qp.get(0), qp.get(1)), 1e-12, "the leg at the second face");
    }

    /** A chain's cost by the router's own law (its legs, bends and radius), in 1e-6 units. */
    private static long cost(SubBlockRoute.Curve c) {
        double r0 = SubBlockRoute.standard(OD), rmin = SubBlockRoute.least(OD), total = 0;
        for (int k = 1; k < c.points().size(); k++) total += distance(c.points().get(k), c.points().get(k - 1));
        int bends = c.bends();
        double run = total - bends * (2 - Math.PI / 2) * c.radius();
        double cost = SubBlockRoute.METRE * run + SubBlockRoute.BEND * bends
                + (bends == 0 ? 0 : SubBlockRoute.TIGHT * (r0 / Math.max(c.radius(), rmin) - 1) + (c.mitre() ? SubBlockRoute.MITRE : 0));
        return Math.round(cost * SubBlockRoute.UNIT);
    }

    private static double distance(double[] p, double[] q) {
        return Math.sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2]));
    }

    /**
     * The router's chain with its end legs limiting the radius (the run's end blocks' tables) or not (a middle block's),
     * read from its private search, which the product reaches only through those tables' costs.
     */
    private static SubBlockRoute.Curve limited(double[] a, double[] u, double[] b, double[] w, boolean ends) {
        try {
            var best = SubBlockRoute.class.getDeclaredMethod("best", double[].class, double[].class, double[].class, double[].class,
                    double.class, boolean.class, boolean.class);
            best.setAccessible(true);
            var found = best.invoke(null, a, u, b, w, OD, ends, ends);
            if (found == null) return null;
            var curve = found.getClass().getDeclaredMethod("curve");
            curve.setAccessible(true);
            return (SubBlockRoute.Curve) curve.invoke(found);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void assertSameChain(SubBlockRoute.Curve p, SubBlockRoute.Curve q) {
        assertEquals(p == null, q == null);
        if (p == null) return;
        assertEquals(p.points().size(), q.points().size());
        for (int k = 0; k < p.points().size(); k++) assertArrayEquals(p.points().get(k), q.points().get(k), 1e-12);
    }

    @Test
    void everyPairOfPointsOfABlockHasAnAxisChain() {
        // Every pair's chain depends only on the pair's relative position: cover each one, through opposite faces and a turn.
        for (int du = 0; du <= 28; du++)
            for (int dv = 0; dv <= 28; dv++)
                assertOnAxes(SubBlockRoute.cell(4, pack(-14, -14), 5, pack(-14 + du, -14 + dv), OD));
        // Through the west face (u is y, v is z), out of the top (u is z, v is x).
        for (int toward = -14; toward <= 14; toward++)
            for (int along = -14; along <= 14; along++)
                for (int across = 0; across <= 28; across++)
                    assertOnAxes(SubBlockRoute.cell(4, pack(toward, -14), 1, pack(-14 + across, along), OD));
    }

    @Test
    void aRunSolvedFromItsOtherEndGivesTheSamePointsReversed() {
        int[] grid = {-14, -11, -6, 0, 5, 10, 14};
        int face = 3;
        for (int u : grid)
            for (int v : grid)
                for (int a = 0; a < 6; a++) {
                    if (a == face) continue;
                    for (int b = 0; b < 6; b++) {
                        if (b == (a ^ 1)) continue;
                        int first = pack(u, v);
                        var forward = SubBlockRoute.solve(new int[] {face, a ^ 1, b ^ 1}, new int[] {a, b, b}, first, 0, OD);
                        var back = SubBlockRoute.solve(new int[] {b, b, a}, new int[] {b ^ 1, a ^ 1, face}, 0, first, OD);
                        assertArrayEquals(new int[] {forward[1], forward[0]}, back, u + " " + v + " " + a + " " + b);
                    }
                }
    }

    @Test
    void aRunWithCentredEndsStaysCentred() {
        int[][][] runs = {
            {{3, 1, 4}, {0, 5, 5}}, {{3, 3, 3}, {2, 2, 2}}, {{-1, 1, 4}, {0, 5, -1}}, {{4, 4, 0, 2}, {5, 1, 3, 3}}, {{-1, 3}, {2, -1}},
        };
        for (var r : runs) {
            var between = SubBlockRoute.solve(r[0], r[1], 0, 0, OD);
            for (int p : between) assertEquals(0, p);
        }
    }

    /** Every point a face can save, through each face of a straight cell and a turn: the search never fails; -15 and 15 have a chain. */
    @Test
    void edgePointsNeverFailTheSearch() {
        for (int s : new int[] {-16, -15, 15})
            for (int[] uv : new int[][] {{s, 0}, {0, s}, {s, s}})
                for (int in = 0; in < 6; in++)
                    for (int out = 0; out < 6; out++) {
                        if (out == in) continue;
                        int p = pack(uv[0], uv[1]);
                        // The edge point fixed at the run's first joint, then at its last.
                        assertEquals(1, SubBlockRoute.solve(new int[] {in, out ^ 1}, new int[] {out, out}, p, 0, OD).length);
                        assertEquals(1, SubBlockRoute.solve(new int[] {out, out}, new int[] {out ^ 1, in}, 0, p, OD).length);
                        var c = SubBlockRoute.cell(in, p, out, 0, OD);
                        if (s != -16) {
                            assertNotNull(c, s + " on face " + in + " to " + out);
                            assertOnAxes(c);
                        } else if (c != null) assertOnAxes(c);
                    }
    }

    @Test
    void aLongRunStaysUnderItsLookupBound() {
        int n = 128;
        var in = new int[n];
        var out = new int[n];
        java.util.Arrays.fill(in, 3);
        java.util.Arrays.fill(out, 2);
        var lookups = new long[1];
        var between = SubBlockRoute.solve(in, out, pack(14, 14), 0, OD, lookups);
        assertEquals(n - 1, between.length);
        assertTrue(lookups[0] > 0 && lookups[0] < (long) n * 50_625, "lookups " + lookups[0]);
    }
}
