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

    /** The solved points, the run's bends and its least bend radius (0 where it has none). */
    private record Run(int[] between, int bends, double least) {}

    private static Run run(int[] in, int[] out, int first, int last) {
        var between = SubBlockRoute.solve(in, out, first, last, OD);
        int bends = 0;
        double least = 0;
        for (int i = 0; i < in.length; i++) {
            if (in[i] < 0 || out[i] < 0) continue;
            var c = SubBlockRoute.cell(in[i], i == 0 ? first : between[i - 1], out[i], i == in.length - 1 ? last : between[i], OD);
            assertOnAxes(c);
            bends += c.bends();
            if (c.bends() > 0) least = least == 0 ? c.radius() : Math.min(least, c.radius());
        }
        return new Run(between, bends, least);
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

    private static void expect(int[] in, int[] out, int[] between, int bends, double least) {
        var r = run(in, out, GLAND, 0);
        assertArrayEquals(between, r.between());
        assertEquals(bends, r.bends());
        if (least > 0) assertEquals(least, r.least(), 1e-12);
    }

    @Test
    void theAirCoolersGlandRunsAsThePlanMeasuredThem() {
        // Down, then east to the supply: the drop keeps the gland's 11 steps west, the second turn takes them.
        expect(new int[] {3, 1, 4}, new int[] {0, 5, 5}, new int[] {672, 0}, 2, .1875);
        // Down two, then east: the offset is kept through the straight block.
        expect(new int[] {3, 1, 1}, new int[] {0, 0, 5}, new int[] {672, 672}, 2, .1875);
        // Down, then north to a centred far end: one square jog more.
        expect(new int[] {3, 1, 3}, new int[] {0, 2, 2}, new int[] {0, 0}, 3, .171875);
        // The same with the far end open: the line stays on the gland's line.
        expect(new int[] {3, 1, 3, 3}, new int[] {0, 2, 2, -1}, new int[] {672, 21, 21}, 2, .1875);
        // Up, to the near side, straight ahead: centred far end, then an open far end.
        expect(new int[] {3, 0}, new int[] {1, 1}, new int[] {0}, 2, .171875);
        expect(new int[] {3, 0, 0}, new int[] {1, 1, -1}, new int[] {672, 672}, 1, 0);
        expect(new int[] {3, 5}, new int[] {4, 4}, new int[] {0}, 2, .15625);
        expect(new int[] {3, 5, 5}, new int[] {4, 4, -1}, new int[] {22, 22}, 1, 0);
        expect(new int[] {3, 3}, new int[] {2, 2}, new int[] {0}, 3, .15625);
        expect(new int[] {3, 3, 3}, new int[] {2, 2, -1}, new int[] {GLAND, GLAND}, 0, 0);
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
