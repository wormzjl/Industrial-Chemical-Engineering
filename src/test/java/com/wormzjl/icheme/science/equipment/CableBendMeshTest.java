package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.*;

/**
 * The drawn cable across block faces (batch 2026-12-07 cable routing, cross-face bends): the cells of a laid run, each
 * meshed with the bends its neighbours allow, join into one tube. Its body edges close everywhere but at the run's two
 * ends and inside ball corners; no edge is drawn twice; every body vertex sits on the tube about the drawn centre line,
 * whose bends take the rule's radii; a crossed face has no collar.
 */
class CableBendMeshTest {
    private static final double OD = .125, R = OD / 2;
    private static final int SIDES = PipeSizes.sides(OD);
    private static final double CORNER = R / Math.cos(Math.PI / SIDES), FLAT = R * Math.cos(Math.PI / SIDES);

    private static int pack(int u, int v) {
        return (u & 31) | (v & 31) << 5;
    }

    private static int step(int packed) {
        int value = packed & 31;
        return value >= 16 ? value - 32 : value;
    }

    private record Cell(int[] at, ConduitGeometry.Key key, SubBlockRoute.Bends bends) {}

    private static List<Cell> lay(int[] in, int[] out, int first, int last) {
        var between = SubBlockRoute.solve(in, out, first, last, OD);
        int n = in.length;
        var keys = new HashMap<List<Integer>, ConduitGeometry.Key>();
        var at = new int[n][];
        int[] p = new int[3];
        for (int i = 0; i < n; i++) {
            at[i] = p.clone();
            var key = new ConduitGeometry.Key(0, 0, CableMedium.POWER);
            int pin = i == 0 ? first : between[i - 1], pout = i == n - 1 ? last : between[i];
            if (in[i] >= 0) key = key.connect(in[i], step(pin), step(pin >> 5));
            if (out[i] >= 0) key = key.connect(out[i], step(pout), step(pout >> 5));
            keys.put(List.of(p[0], p[1], p[2]), key);
            if (out[i] >= 0) for (int k = 0; k < 3; k++) p[k] += LineGeometry.STEPS[out[i]][k];
        }
        var cells = new ArrayList<Cell>();
        for (int i = 0; i < n; i++) {
            int[] here = at[i];
            var key = keys.get(List.of(here[0], here[1], here[2]));
            var b = SubBlockRoute.bends(key, (dx, dy, dz) -> keys.get(List.of(here[0] + dx, here[1] + dy, here[2] + dz)));
            assertNotNull(b);
            cells.add(new Cell(here, key, b));
        }
        return cells;
    }

    private static long q(double v) {
        return Math.round(v * (1 << 20));
    }

    private static List<Long> vertex(double[] positions, int v, int[] at) {
        return List.of(q(positions[3 * v] + at[0]), q(positions[3 * v + 1] + at[1]), q(positions[3 * v + 2] + at[2]));
    }

    /** The plane of a cell's face, as (axis, coordinate) in run coordinates. */
    private static double[] plane(int[] at, int face) {
        int axis = face < 2 ? 1 : face < 4 ? 2 : 0;
        return new double[] {axis, at[axis] + (face % 2 == 1 ? 1 : 0)};
    }

    /** The centre line pieces one cell draws, in run coordinates: straights as {0, a, b}, bends as {1, centre, axis, radial, R}, corners as {2, p}. */
    private static List<double[][]> pieces(Cell cell) {
        var c = cell.bends().chain();
        var points = c.points();
        int legs = points.size() - 1;
        var out = new ArrayList<double[][]>();
        var off = new double[] {cell.at()[0], cell.at()[1], cell.at()[2]};
        var tangent = new double[legs + 1];
        var radius = new double[legs + 1];
        for (int k = 1; k < legs; k++) {
            radius[k] = cell.bends().radii()[k - 1] / 128.0;
            tangent[k] = radius[k] < 1.05 * R ? 0 : radius[k];
        }
        for (int k = 0; k < legs; k++) {
            var a = add(points.get(k), off);
            var b = add(points.get(k + 1), off);
            var d = unit(sub(b, a));
            double length = Math.sqrt(dot(sub(b, a), sub(b, a)));
            double from = k == 0 ? cell.bends().reachA() / 128.0 : tangent[k], to = length - (k == legs - 1 ? cell.bends().reachB() / 128.0 : tangent[k + 1]);
            if (to > from) out.add(new double[][] {{0}, add(a, scale(d, from)), add(a, scale(d, to))});
            if (k == legs - 1) break;
            var w = unit(sub(add(points.get(k + 2), off), b));
            if (tangent[k + 1] == 0) {
                out.add(new double[][] {{2}, b});
                continue;
            }
            double bend = radius[k + 1];
            var centre = add(sub(b, scale(d, bend)), scale(w, bend));
            out.add(new double[][] {{1}, centre, d, w, {bend}});
        }
        return out;
    }

    /** Distance from {@code p} to the tube axis of {@code piece}; infinite where p lies off its span. */
    private static double distance(double[] p, double[][] piece) {
        switch ((int) piece[0][0]) {
            case 0 -> {
                var a = piece[1];
                var ab = sub(piece[2], a);
                double t = Math.max(0, Math.min(1, dot(sub(p, a), ab) / dot(ab, ab)));
                var e = sub(p, add(a, scale(ab, t)));
                return Math.sqrt(dot(e, e));
            }
            case 1 -> {
                // A quarter turn: from the tangent point centre - R w on the leg in to centre + R u on the leg out.
                var centre = piece[1];
                var u = piece[2];
                var w = piece[3];
                double bend = piece[4][0];
                var rel = sub(p, centre);
                double x = dot(rel, scale(w, -1)), y = dot(rel, u);
                if (x < -1e-9 || y < -1e-9) return Double.POSITIVE_INFINITY;
                var n = cross(u, w);
                double h = dot(rel, n), ring = Math.sqrt(x * x + y * y) - bend;
                return Math.sqrt(ring * ring + h * h);
            }
            default -> {
                var e = sub(p, piece[1]);
                return Math.sqrt(dot(e, e));
            }
        }
    }

    private static void check(int[] in, int[] out, int first, int last) {
        var cells = lay(in, out, first, last);
        var centre = new ArrayList<double[][]>();
        var balls = new ArrayList<double[]>();
        for (var cell : cells) {
            var pieces = pieces(cell);
            centre.addAll(pieces);
            for (var piece : pieces) if (piece[0][0] == 2) balls.add(piece[1]);
            for (int r : cell.bends().radii()) assertTrue(r <= 24, "a bend radius is at most 1.5 OD");
        }
        // Each cell's body vertices in run coordinates.
        var bodies = new ArrayList<List<double[]>>();
        var faceUses = new HashSet<List<Long>>();
        for (var cell : cells) {
            var body = body(cell, centre, !balls.isEmpty(), faceUses);
            bendRings(cell, body);
            bodies.add(body);
            marked(cell, centre);
        }
        // Every seam between two cells: where one cell's bend reaches through the face, the tube changes hands there, else at
        // the face. Both cells carry the same full section ring at that station (no gap), and neither tube runs past it
        // along the shared leg (no double surface).
        for (int i = 0; i + 1 < cells.size(); i++) {
            int f = out[i];
            var here = cells.get(i);
            var face = here.key().point(f);
            var n = new double[] {LineGeometry.STEPS[f][0], LineGeometry.STEPS[f][1], LineGeometry.STEPS[f][2]};
            double depth = (overhang(here.bends(), f) - overhang(cells.get(i + 1).bends(), f ^ 1)) / 128.0;
            var seam = add(add(face, new double[] {here.at()[0], here.at()[1], here.at()[2]}), scale(n, depth));
            var rings = new ArrayList<Set<List<Long>>>();
            for (int side = 0; side < 2; side++) {
                var ring = new HashSet<List<Long>>();
                for (var p : bodies.get(i + side)) {
                    var rel = sub(p, seam);
                    double along = dot(rel, n), radial = Math.sqrt(Math.max(0, dot(rel, rel) - along * along));
                    if (Math.abs(along) < 1e-7 && Math.abs(radial - R) < 1e-7) ring.add(List.of(q(p[0]), q(p[1]), q(p[2])));
                    // Past the seam on the other cell's side, on the shared leg's tube.
                    boolean past = side == 0 ? along > 1e-7 : along < -1e-7;
                    if (past && Math.abs(along) < .25 && radial < R + 1e-6)
                        fail("a tube runs past its seam (a double surface) at " + Arrays.toString(p) + " in run " + Arrays.toString(in) + "/" + Arrays.toString(out) + " from " + first);
                }
                rings.add(ring);
            }
            int seamAt = i;
            assertEquals(SIDES, rings.get(0).size(), () -> "a full section ring ends the tube at seam " + seamAt + " in run " + Arrays.toString(in) + "/" + Arrays.toString(out) + " from " + first);
            assertEquals(rings.get(0), rings.get(1), () -> "the two cells' tubes meet ring to ring at seam " + seamAt + " (no gap) in run " + Arrays.toString(in) + "/" + Arrays.toString(out) + " from " + first);
        }
    }

    /** How far a cell's own bend reaches out through its face {@code face}, in 1/128 m. */
    private static int overhang(SubBlockRoute.Bends b, int face) {
        var r = b.radii();
        var legs = b.chain().legs();
        if (r.length == 0) return 0;
        return Math.max(0, face == b.chain().a() ? r[0] - legs[0] : r[r.length - 1] - legs[legs.length - 1]);
    }

    /**
     * A cell's body vertices in run coordinates, each on the tube about the centre line; no collar or disc on a crossed
     * face; no polygon drawn twice ({@code faceUses} spans the run).
     */
    private static List<double[]> body(Cell cell, List<double[][]> centre, boolean balls, Set<List<Long>> faceUses) {
        var b = cell.bends();
        var body = new ArrayList<double[]>();
        for (var polygon : ConduitGeometry.polygons(cell.key(), false, b)) {
            var pos = polygon.positions();
            int count = pos.length / 3;
            if (polygon.material() == Mesh.Material.FLANGE || polygon.material() == Mesh.Material.OPENING) {
                // No collar on a crossed face, from either cell.
                for (int face : new int[] {b.chain().a(), b.chain().b()}) {
                    boolean crossed = face == b.chain().a() ? b.crossedA() : b.crossedB();
                    if (!crossed) continue;
                    // A collar or disc of this face: in its plane band and round its joint point.
                    var pl = plane(new int[] {0, 0, 0}, face);
                    var joint = cell.key().point(face);
                    boolean on = true;
                    for (int v = 0; v < count && on; v++) {
                        var rel = sub(new double[] {pos[3 * v], pos[3 * v + 1], pos[3 * v + 2]}, joint);
                        on = Math.abs(pos[3 * v + (int) pl[0]] - pl[1]) < .025 && Math.sqrt(dot(rel, rel)) < .7 * OD;
                    }
                    assertFalse(on, "a crossed face carries no collar or disc");
                }
                continue;
            }
            if (polygon.material() != Mesh.Material.PIPE) continue;
            var vs = new ArrayList<List<Long>>();
            for (int v = 0; v < count; v++) {
                vs.add(vertex(pos, v, cell.at()));
                var p = new double[] {pos[3 * v] + cell.at()[0], pos[3 * v + 1] + cell.at()[1], pos[3 * v + 2] + cell.at()[2]};
                body.add(p);
                double d = Double.POSITIVE_INFINITY;
                for (var piece : centre) d = Math.min(d, distance(p, piece));
                double least = d;
                // A coarse bound: texture tiles and block faces cut facets and leave points on them, inside the tube by up to a
                // facet's depth, or outside it on a bend's inner side, where a chord between two rings stands off by
                // (bend - r)(1 - cos(half a segment)), at most 3.0 mm. The bend radius itself is proved by bendRings.
                boolean ok = d > .85 * R && d < R + 3.5e-3 || balls && d < CORNER + 1e-6;
                assertTrue(ok, () -> "a body vertex lies off the tube: " + Arrays.toString(p) + " at " + least);
            }
            var sorted = new ArrayList<>(vs);
            sorted.sort(Comparator.comparing(Object::toString));
            assertTrue(faceUses.add(sorted.stream().flatMap(List::stream).toList()), "no polygon is drawn twice");
        }
        return body;
    }

    /** The full section ring of {@code body} at station {@code s} square to {@code n}, quantized. */
    private static Set<List<Long>> ring(List<double[]> body, double[] s, double[] n) {
        var ring = new HashSet<List<Long>>();
        for (var p : body) {
            var rel = sub(p, s);
            double along = dot(rel, n), radial = Math.sqrt(Math.max(0, dot(rel, rel) - along * along));
            if (Math.abs(along) < 1e-7 && Math.abs(radial - R) < 1e-7) ring.add(List.of(q(p[0]), q(p[1]), q(p[2])));
        }
        return ring;
    }

    /**
     * Each bend that is not a ball corner is drawn with the rule's radius: the tube carries a full section ring at both its
     * tangent points, the corner less the radius along the leg in and plus it along the leg out (to 1e-7 m).
     */
    private static void bendRings(Cell cell, List<double[]> body) {
        var points = cell.bends().chain().points();
        var off = new double[] {cell.at()[0], cell.at()[1], cell.at()[2]};
        for (int k = 1; k + 1 < points.size(); k++) {
            double radius = cell.bends().radii()[k - 1] / 128.0;
            if (radius < 1.05 * R) continue;
            var corner = add(points.get(k), off);
            var u = unit(sub(points.get(k), points.get(k - 1)));
            var w = unit(sub(points.get(k + 1), points.get(k)));
            int bend = k;
            assertEquals(SIDES, ring(body, sub(corner, scale(u, radius)), u).size(), () -> "bend " + bend + " starts at its radius " + radius + " in " + cell.key());
            assertEquals(SIDES, ring(body, add(corner, scale(w, radius)), w).size(), () -> "bend " + bend + " ends at its radius " + radius + " in " + cell.key());
        }
    }

    /** A marked cell's band lies on its own tube, just outside it. */
    private static void marked(Cell cell, List<double[][]> centre) {
        for (var polygon : ConduitGeometry.polygons(cell.key(), true, cell.bends())) {
            if (polygon.material() != Mesh.Material.GUARD) continue;
            var pos = polygon.positions();
            for (int v = 0; v < pos.length; v += 3) {
                var p = new double[] {pos[v] + cell.at()[0], pos[v + 1] + cell.at()[1], pos[v + 2] + cell.at()[2]};
                double d = Double.POSITIVE_INFINITY;
                for (var piece : centre) d = Math.min(d, distance(p, piece));
                double least = d;
                assertTrue(d > .85 * R && d < CORNER + 2e-3, () -> "a marker band vertex lies off the tube: " + Arrays.toString(p) + " at " + least);
            }
        }
    }

    /**
     * Every cell drawn alone (no cable beside it), both media: every relative position of its two points through opposite
     * faces, every second step of them through a turn: legs on axes, each bend at the rule's radius, the body on the tube.
     */
    @Test
    void everyCellDrawnAloneTakesTheRulesRadius() {
        for (var medium : CableMedium.values()) {
            int drawn = 0;
            for (int du = 0; du <= 28; du++)
                for (int dv = 0; dv <= 28; dv++) drawn += alone(new ConduitGeometry.Key(0, 0, medium).connect(4, -14, -14).connect(5, -14 + du, -14 + dv));
            for (int toward = -14; toward <= 14; toward += 2)
                for (int along = -14; along <= 14; along += 2)
                    for (int across = 0; across <= 28; across += 2)
                        drawn += alone(new ConduitGeometry.Key(0, 0, medium).connect(4, toward, -14).connect(1, -14 + across, along));
            assertTrue(drawn > 3000, "cells drawn by the rule: " + drawn);
        }
    }

    private static int alone(ConduitGeometry.Key key) {
        var b = SubBlockRoute.bends(key, SubBlockRoute.Around.NONE);
        if (b == null || b.chain().pa() == 0 && b.chain().pb() == 0) return 0;
        assertTrue(b.unreached());
        var cell = new Cell(new int[3], key, b);
        var pieces = pieces(cell);
        boolean balls = pieces.stream().anyMatch(piece -> piece[0][0] == 2);
        var body = body(cell, pieces, balls, new HashSet<>());
        bendRings(cell, body);
        return 1;
    }

    @Test
    void theGlandRunsCloseIntoOneTube() {
        for (int gland : new int[] {pack(-11, -10), pack(-14, -10), pack(14, -10)}) {
            check(new int[] {3, 1, 4}, new int[] {0, 5, 5}, gland, 0);
            check(new int[] {3, 1, 1}, new int[] {0, 0, 5}, gland, 0);
            check(new int[] {3, 1, 3}, new int[] {0, 2, 2}, gland, 0);
            check(new int[] {3, 1, 3, 3}, new int[] {0, 2, 2, -1}, gland, 0);
            check(new int[] {3, 0}, new int[] {1, 1}, gland, 0);
            check(new int[] {3, 0, 0}, new int[] {1, 1, -1}, gland, 0);
            check(new int[] {3, 5}, new int[] {4, 4}, gland, 0);
            check(new int[] {3, 5, 5}, new int[] {4, 4, -1}, gland, 0);
            check(new int[] {3, 3}, new int[] {2, 2}, gland, 0);
            check(new int[] {3, 3, 3}, new int[] {2, 2, -1}, gland, 0);
        }
    }

    @Test
    void everyGridRunClosesIntoOneTube() {
        int[] grid = {-14, -11, -6, 0, 5, 10, 14};
        for (int u : grid)
            for (int v : grid)
                for (int a = 0; a < 6; a++) {
                    if (a == 3) continue;
                    for (int b = 0; b < 6; b++) {
                        if (b == (a ^ 1)) continue;
                        check(new int[] {3, a ^ 1, b ^ 1}, new int[] {a, b, b}, pack(u, v), 0);
                        check(new int[] {3, a ^ 1, b ^ 1, b ^ 1}, new int[] {a, b, b, -1}, pack(u, v), 0);
                    }
                }
    }

    /** A centred elbow keeps today's fitted mesh: no neighbour reaches in, so the rule hands it nothing to draw. */
    @Test
    void aCentredElbowKeepsItsFittedMesh() {
        var key = new ConduitGeometry.Key(0, 0, CableMedium.POWER).connect(3, 0, 0).connect(0, 0, 0);
        var b = SubBlockRoute.bends(key, SubBlockRoute.Around.NONE);
        assertTrue(b.unreached());
        assertEquals(ConduitGeometry.polygons(key, false, (SubBlockRoute.Bends) null).size(), ConduitGeometry.polygons(key, false, b).size());
        var fitted = ConduitGeometry.polygons(key, false, (SubBlockRoute.Bends) null);
        var ruled = ConduitGeometry.polygons(key, false, b);
        for (int i = 0; i < fitted.size(); i++) assertArrayEquals(fitted.get(i).positions(), ruled.get(i).positions());
    }

    private static double[] add(double[] a, double[] b) {
        return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
    }

    private static double[] sub(double[] a, double[] b) {
        return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
    }

    private static double[] scale(double[] a, double s) {
        return new double[] {a[0] * s, a[1] * s, a[2] * s};
    }

    private static double dot(double[] a, double[] b) {
        return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] unit(double[] a) {
        return scale(a, 1 / Math.sqrt(dot(a, a)));
    }
}
