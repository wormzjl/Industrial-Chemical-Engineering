package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.LineGeometry.Key;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LineGeometryTest {
    private static final int DOWN = 0, UP = 1, NORTH = 2, SOUTH = 3, WEST = 4, EAST = 5;
    private static final double[] SIZES = {1 / 16.0, .15, .4, PipeSizes.MAX_OUTSIDE, PipeSizes.MAX_LINE_OUTSIDE};

    @Test
    void rackExitKeepsThePortionOfItsOffsetSweepInTheNextCell() {
        int code = PipeSizes.code(.8);
        long faces = (long) code << (7 * WEST) | (long) code << (7 * EAST);
        var transition = new Key(Kind.PIPE, EAST, 3 << WEST, code, faces, 0, false, Key.offsets(EAST, 0, -5));
        for (var detail : RenderDetail.values()) {
            assertTrue(LineGeometry.polygons(transition, detail).stream().anyMatch(polygon -> {
                double[] xyz = polygon.positions();
                for (double v : xyz)
                    if (v < -.01 || v > 1.01) return true;
                return false;
            }), "the offset sweep keeps its part beyond the owning cell");
            assertTrue(LineGeometry.connectionPolygons(transition, detail).stream().anyMatch(polygon -> {
                double[] xyz = polygon.positions();
                for (int i = 2; i < xyz.length; i += 3)
                    if (xyz[i] < -.05) return true;
                return false;
            }));
        }
    }

    @Test
    void anOffCentreTurnUsesOneOffsetWhenFullDiameterBendsFit() {
        int code = PipeSizes.code(CableMedium.OUTSIDE);
        var key = new Key(Kind.PIPE, SOUTH, 1 << WEST | 1 << SOUTH, code, 0, 0, false, Key.offsets(WEST, -6, 0));
        var bends = new java.util.HashSet<String>();
        for (var facet : LineGeometry.mesh(key).facets())
            if (facet.shading() instanceof Mesh.Torus bend) {
                assertTrue(bend.bend() >= CableMedium.OUTSIDE);
                bends.add(java.util.Arrays.toString(bend.centre()));
            }
        assertEquals(3, bends.size(), "one turn and the two ends of one offset");
        var inlet = LineGeometry.point(key, WEST);
        assertEquals(.5 - 6 * LineGeometry.OFFSET, inlet[1]);
        assertEquals(1, LineGeometry.point(key, SOUTH)[2]);
    }

    @Test
    void inlineMoverDischargeRimEndsInsideTheUpperScroll() {
        for (boolean compressor : new boolean[]{false, true}) for (int facing : new int[]{NORTH, EAST}) {
            var frame = new Mesh.Frame(new double[]{.5, .5, .5}, new double[]{0, 1, 0}, LineGeometry.step(facing));
            for (int code = PipeSizes.code(PipeSizes.MIN_OUTSIDE); code <= PipeSizes.code(PipeSizes.MAX_LINE_OUTSIDE); code++) {
                double od = PipeSizes.outsideOf(code);
                double radius = Math.max(compressor ? .15 : .12, (compressor ? .78 : .72) * od + .04);
                boolean boundary = InlineMoverGeometry.boundaryJoints(code);
                double thickness = PipeSizes.flangeThickness(od);
                double flange = boundary ? .5 : Math.min(.16 + .40 * od, .5 - 2 * thickness - .015);
                double root = flange - thickness - (boundary ? .04 : 0);
                double axial = Math.min(boundary ? root - .02 : .25, .96 * radius);
                double low = Math.max(-.39, -Math.max(1.10 * radius, .65 * od));
                double lid = Math.max(.57 * radius, .53 * od);
                var mesh = new Mesh();
                InlineMoverGeometry.flowPassage(mesh, frame, root, axial, radius, low, od, false, 20);
                var facets = mesh.facets();
                for (var facet : facets.subList(facets.size() - 40, facets.size())) for (var vertex : facet.positions()) {
                    var delta = Mesh.sub(vertex, frame.origin());
                    // The scroll's top section narrows to 98% of the starting ellipse before the lid.
                    double along = Mesh.dot(delta, frame.ref()) / (.98 * axial);
                    double side = Mesh.dot(delta, frame.side()) / (.98 * .83 * radius);
                    assertTrue(along * along + side * side < .97 && delta[1] > .05 * radius && delta[1] < lid - .02,
                            "The end of the cast passage must stay under the scroll surface at outside diameter " + od);
                }
            }
        }
    }

    @Test
    void junctionPreviewKeepsTheHostSizeFlangesAndOtherFacePoints() {
        var before = key(Kind.PIPE, EAST, .4, new int[]{WEST, EAST}, .15, 1 << EAST, true);
        before = new Key(before.kind(), before.facing(), before.connections(), before.outside(), before.faces(),
                before.flanged(), before.spool(), Key.offsets(WEST, 3, -2));
        var tee = before.withConnection(NORTH, PipeSizes.code(.0625), -4, 5);
        assertEquals(before.outside(), tee.outside());
        assertEquals(before.face(WEST), tee.face(WEST));
        assertEquals(before.face(EAST), tee.face(EAST));
        assertEquals(before.flanged(), tee.flanged());
        assertEquals(3, tee.offset(WEST, 0));
        assertEquals(-2, tee.offset(WEST, 1));
        assertEquals(-4, tee.offset(NORTH, 0));
        assertEquals(5, tee.offset(NORTH, 1));
        assertEquals(PipeSizes.code(.0625), tee.face(NORTH));
        assertEquals(3, Integer.bitCount(tee.connections()));
        assertFalse(LineGeometry.polygons(tee).isEmpty());
    }

    @Test
    void supportShoeReachesFromThePostToTheHorizontalArmAtBothDetailLevels() {
        for (var detail : RenderDetail.values()) {
            for (double size : SIZES) {
                var elbow = key(Kind.PIPE, EAST, size, new int[]{UP, EAST}, 0, 0, false);
                var shoe = LineGeometry.supportShoe(elbow, detail);
                assertTrue(shoe.stream().allMatch(polygon -> polygon.material() == Material.STEELWORK && !polygon.pipework()));
                assertTrue(shoe.stream().anyMatch(polygon -> polygon.positions()[1] == 0));
                double underside = .5 - PipeSizes.outsideOf(elbow.outside()) / 2;
                assertTrue(shoe.stream().anyMatch(polygon -> {
                    var positions = polygon.positions();
                    for (int vertex = 0; vertex < positions.length; vertex += 3)
                        if (positions[vertex] > .9 && positions[vertex + 1] > underside) return true;
                    return false;
                }));
            }
            var downcomer = key(Kind.PIPE, EAST, .15, new int[]{DOWN, EAST}, 0, 0, false);
            assertTrue(LineGeometry.supportShoe(downcomer, detail).isEmpty());
        }
    }

    @Test
    void pairedStationPedestalReachesFromGradeIntoThePipe() {
        for (var detail : RenderDetail.values()) {
            var key = key(Kind.PIPE, EAST, PipeSizes.MIN_OUTSIDE, new int[]{WEST, EAST}, 0, 0, false);
            var pedestal = LineGeometry.exchangerStationFoot(key, detail);
            assertTrue(pedestal.stream().allMatch(p -> p.material() == Material.STEELWORK && !p.pipework()));
            var heights = pedestal.stream().flatMapToDouble(p -> java.util.stream.IntStream.range(0, p.size())
                    .mapToDouble(vertex -> p.positions()[3 * vertex + 1])).summaryStatistics();
            assertEquals(0, heights.getMin());
            assertTrue(heights.getMax() > .5 - PipeSizes.MIN_OUTSIDE / 2);
            assertTrue(heights.getMax() <= .5);
        }
    }

    @Test
    void exchangerPostHasAContinuousShaftAndMeetsThePipeShoe() {
        for (var detail : RenderDetail.values()) {
            var shaft = LineGeometry.exchangerStationPost(false, detail);
            var base = LineGeometry.exchangerStationPost(true, detail);
            assertEquals(4, shaft.size(), "A stacked shaft has no horizontal faces between its blocks");
            assertTrue(base.stream().anyMatch(p -> p.positions()[0] == .5 - LineGeometry.EXCHANGER_BASE_HALF_WIDTH));
            for (double size : SIZES) {
                var run = key(Kind.PIPE, EAST, size, new int[]{EAST, WEST}, 0, 0, false);
                var shoe = LineGeometry.exchangerStationShoe(run, detail);
                assertTrue(shoe.stream().allMatch(p -> p.material() == Material.STEELWORK && !p.pipework()));
                double top = shoe.stream().flatMapToDouble(p -> java.util.stream.IntStream.range(0, p.size())
                        .mapToDouble(vertex -> p.positions()[3 * vertex + 1])).max().orElseThrow();
                assertTrue(top > .5 - PipeSizes.outsideOf(run.outside()) / 2);
                assertTrue(shoe.stream().anyMatch(p -> p.positions()[1] == 0
                        && p.positions()[0] == .5 - LineGeometry.EXCHANGER_POST_HALF_WIDTH));
            }
        }
    }

    /**
     * Lines above a nozzle's largest (batch 2026-11-28-engine-equipment-tweaks, owner 2026-11-28): up to 0.8 m every pipe
     * keeps its drawn size and flange; above it the outside is the bore, to 0.95 m, and the flange is 1.25 OD + 85 mm uncut.
     */
    @Test
    void aLineAboveANozzlesLargestDrawsItsBoreAndAnUncutFlange() {
        for (int mm = 1; mm <= 800; mm++) {
            double bore = mm / 1000.0;
            assertEquals(Math.max(PipeSizes.MIN_OUTSIDE, Math.min(.8, 1.1 * bore)), PipeSizes.outside(bore), 1e-15, "unchanged at " + bore);
            double od = PipeSizes.outside(bore);
            assertEquals(PipeSizes.flange(od), PipeSizes.lineFlange(od), 1e-15, "a nozzle's flange at " + od);
        }
        assertEquals(.85, PipeSizes.outside(.85), 1e-15);
        assertEquals(.95, PipeSizes.outside(.95), 1e-15);
        assertEquals(.95, PipeSizes.outside(1.2), 1e-15, "at most the largest line");
        assertEquals(1, PipeSizes.lineFlange(.8), 1e-15, "0.8 m keeps its cut flange");
        assertEquals(1.2725, PipeSizes.lineFlange(.95), 1e-12);
        assertEquals(61, PipeSizes.code(PipeSizes.outside(PipeSizes.MAX_LINE_BORE)));
        assertFalse(LineGeometry.beyond(key(Kind.PIPE, EAST, PipeSizes.MAX_OUTSIDE, new int[]{WEST, EAST}, 0, 1 << EAST, true)));
        assertTrue(LineGeometry.beyond(key(Kind.PIPE, EAST, .4, new int[]{WEST, EAST}, .9, 0, false)), "a reducer to a larger line met");
    }

    /**
     * A spool pair on a 0.95 m line: its flange reaches 14 cm past the block's four side faces and nothing passes the two
     * faces the run goes through, where the next pipe draws its own.
     */
    @Test
    void aLargeLinesSpoolFlangeReachesPastItsBlockButNotAlongItsRun() {
        for (var detail : RenderDetail.values()) {
            var key = key(Kind.PIPE, EAST, PipeSizes.MAX_LINE_OUTSIDE, new int[]{WEST, EAST}, 0, 0, true);
            double least = Double.MAX_VALUE, most = -Double.MAX_VALUE;
            for (var polygon : LineGeometry.polygons(key, detail)) {
                var p = polygon.positions();
                for (int v = 0; v < p.length; v += 3) {
                    assertTrue(p[v] > -1e-9 && p[v] < 1 + 1e-9, "along the run at " + p[v]);
                    least = Math.min(least, Math.min(p[v + 1], p[v + 2]));
                    most = Math.max(most, Math.max(p[v + 1], p[v + 2]));
                }
            }
            double reach = PipeSizes.lineFlange(PipeSizes.MAX_LINE_OUTSIDE) / 2;
            assertEquals(.5 - reach, least, .01, "the flange below and beside");
            assertEquals(.5 + reach, most, .01, "the flange above and beside");
            var cut = key(Kind.PIPE, EAST, PipeSizes.MAX_OUTSIDE, new int[]{WEST, EAST}, 0, 0, true);
            for (var polygon : LineGeometry.polygons(cut, detail))
                for (double v : polygon.positions()) assertTrue(v > -1e-9 && v < 1 + 1e-9, "a 0.8 m spool stays in its block");
        }
    }

    /**
     * An elbow on a line past a nozzle's largest turns in the ball, and an arm stepping down to a 0.8 m line keeps its
     * whole reducer (0.3 m at these sizes): the pipe's own rim stands where the end's fittings start. Flanged, the reducer,
     * flange and hub need 0.51 m, so the reducer starts at the block's centre, as a straight run's arm does.
     */
    @Test
    void aLargeElbowKeepsItsReducersWholeLength() {
        for (int code = PipeSizes.code(PipeSizes.MAX_OUTSIDE) + 1; code <= PipeSizes.code(PipeSizes.MAX_LINE_OUTSIDE); code++)
            for (boolean flanged : new boolean[]{false, true}) {
                double od = PipeSizes.outsideOf(code);
                var key = key(Kind.PIPE, EAST, od, new int[]{NORTH, EAST}, PipeSizes.MAX_OUTSIDE, flanged ? 1 << NORTH | 1 << EAST : 0, false);
                double start = 1 - Math.min(.5, LineGeometry.end(key, EAST, od).tail());
                assertEquals(LineGeometry.reducerLength(od), LineGeometry.end(key, EAST, od).reducer(), 1e-12);
                int rim = 0;
                for (var polygon : LineGeometry.polygons(key)) {
                    var p = polygon.positions();
                    for (int v = 0; v < p.length; v += 3)
                        if (Math.abs(p[v] - start) < 1e-6 && Math.abs(Math.hypot(p[v + 1] - .5, p[v + 2] - .5) - od / 2) < 1e-3) rim++;
                }
                assertTrue(rim >= 3, "code " + code + (flanged ? " flanged" : " welded") + ": the reducer starts " + (1 - start) + " m in");
            }
    }

    /** A pipe valve on a 0.95 m line stands past the block; on a 0.8 m line its casting stays inside it, as before. */
    @Test
    void aPipeValveOnALargeLinePassesItsBlock() {
        for (double od : new double[]{PipeSizes.MAX_OUTSIDE, PipeSizes.MAX_LINE_OUTSIDE}) {
            var key = key(Kind.PIPE, EAST, od, new int[]{WEST, EAST}, 0, 0, false);
            // The pressure valve's positioner already stands out beside a 0.8 m line; only the castings are compared there.
            var valves = od > PipeSizes.MAX_OUTSIDE ? List.of(ValveGeometry.check(key, true), ValveGeometry.shutoff(key, true, true), ValveGeometry.pressure(key, true))
                    : List.of(ValveGeometry.check(key, true), ValveGeometry.shutoff(key, true, true));
            for (var polygons : valves) {
                double least = Double.MAX_VALUE;
                for (var polygon : polygons) for (int v = 2; v < polygon.positions().length; v += 3) least = Math.min(least, polygon.positions()[v]);
                if (od > PipeSizes.MAX_OUTSIDE) assertTrue(least < -.05, "past the block at " + od + ": " + least);
                else assertTrue(least > -1e-9, "inside the block at " + od + ": " + least);
            }
        }
    }

    /** A key whose connected faces meet lines of {@code met} outside (0: own size), flanged where {@code flanged} says. */
    private static Key key(Kind kind, int facing, double own, int[] faces, double met, int flanged, boolean spool) {
        int connections = 0;
        long codes = 0;
        for (int face : faces) {
            connections |= 1 << face;
            codes |= (long) PipeSizes.code(met > 0 ? met : own) << 7 * face;
        }
        return new Key(kind, facing, connections, PipeSizes.code(own), codes, flanged, spool);
    }

    private static List<Key> keys() {
        var keys = new ArrayList<Key>();
        int[][] arms = {{}, {EAST}, {WEST, EAST}, {DOWN, UP}, {NORTH, EAST}, {UP, SOUTH}, {WEST, EAST, UP}, {WEST, EAST, NORTH, SOUTH}, {UP, EAST, SOUTH}};
        for (double od : SIZES)
            for (int[] faces : arms)
                for (int flanged : new int[]{0, 1 << EAST | 1 << UP}) {
                    keys.add(key(Kind.PIPE, NORTH, od, faces, 0, flanged, false));
                    keys.add(key(Kind.PIPE, NORTH, od, faces, od / 2, flanged, false));
                }
        for (double od : SIZES) keys.add(key(Kind.PIPE, EAST, od, new int[]{WEST, EAST}, 0, 0, true));
        for (var kind : Kind.values()) {
            // A heat side is a unit's passage (batch 2026-10-27-heat-exchanger-design), never a line block.
            // A pump or compressor is an in-line mover on a pipe (InlineMoverGeometry); no block draws one alone.
            // A turbine is a machine's cell (batch 2026-11-03-rotating-machinery, W3, A37), never a line block.
            // A steam ejector is a unit's cell too (batch 2026-11-10-steam-ejector-flow), never a line block.
            if (kind == Kind.PIPE || kind == Kind.HEAT_SIDE || kind == Kind.PUMP || kind == Kind.COMPRESSOR || kind == Kind.TURBINE || kind == Kind.EJECTOR) continue;
            for (int facing : new int[]{NORTH, EAST, UP})
                for (double od : SIZES) {
                    int a = facing & ~1;
                    boolean inline = kind == Kind.VALVE || kind == Kind.FILTER;
                    int[] faces = inline ? new int[]{a, a + 1} : new int[]{UP, a, a + 1};
                    int flanged = 0;
                    for (int face : faces) flanged |= 1 << face;
                    keys.add(key(kind, facing, od, faces, 0, flanged, false));
                    keys.add(key(kind, facing, od, new int[0], 0, 0, false));
                }
            keys.add(Key.item(kind));
        }
        keys.add(Key.item(Kind.PIPE));
        return keys;
    }

    @Test
    void everyPieceFitsItsDrawingEnvelopeAndFacesOutwards() {
        for (var key : keys()) {
            var polygons = LineGeometry.polygons(key);
            assertFalse(polygons.isEmpty(), key.toString());
            for (var polygon : polygons) {
                assertTrue(polygon.size() >= 3);
                for(int i=0;i<polygon.positions().length;i++) {
                    double v=polygon.positions()[i],lo=0,hi=1;
                    // Only the pressure actuator's stem direction may overhang its host cell.
                    if(key.kind()==Kind.VALVE) {
                        // The reviewed full diaphragm/yoke reaches 1.7 m from the pipe axis at maximum bore.
                        if(key.facing()<2&&i%3==2)lo=-1.2;
                        else if(key.facing()>=2&&i%3==1)hi=2.2;
                    }
                    // The basket strainer's pot and cover stand past the block by its size law: the pot's bottom and
                    // drain plug at most 4 OD + 1 cm under the axis, the cover and its dome at most the pot's top
                    // (0.95 OD, or the flange's rim + 15 mm) + 0.5 OD + 10 cm over it; the tee strainer's cover and
                    // davit at most 1.9 OD + 20 cm over it.
                    if(key.kind()==Kind.FILTER) {
                        double od=PipeSizes.outsideOf(key.outside()),top=Math.max(.95*od,PipeSizes.lineFlange(od)/2+.015);
                        lo=Math.min(0,.5-(4*od+.01));hi=Math.max(1,.5+Math.max(top+.5*od+.1,1.9*od+.2));
                    }
                    // A line past a nozzle's largest keeps its flanges and castings past the block, and the castings
                    // carry their actuators that much further out (owner 2026-11-28).
                    if(LineGeometry.beyond(key)){lo-=.2;hi+=.2;}
                    assertTrue(v>=lo&&v<=hi,key+" position "+v);
                }
                for (double v : polygon.uvs()) assertTrue(v >= 0 && v <= 1, key + " uv " + v);
                double[] face = newell(polygon), smooth = new double[3];
                for (int i = 0; i < polygon.size(); i++)
                    for (int c = 0; c < 3; c++) smooth[c] += polygon.normals()[3 * i + c];
                assertTrue(face[0] * smooth[0] + face[1] * smooth[1] + face[2] * smooth[2] > 0, key + " winding " + polygon.material());
            }
        }
    }

    @Test
    void runsElbowsReducersAndFlangesAreWatertightBetweenTheirFaces() {
        // Every edge is shared by two facets, except the rims left open on a face plane where the next block continues.
        for (double od : SIZES)
            for (int[] faces : new int[][]{{WEST, EAST}, {DOWN, UP}, {NORTH, EAST}, {UP, SOUTH}, {DOWN, WEST}})
                for (double met : new double[]{0, od / 2})
                    for (int flanged : new int[]{0, 1 << faces[0]})
                        for (boolean spool : new boolean[]{false, true}) {
                            if (spool && (faces[0] ^ 1) != faces[1]) continue;
                            var key = key(Kind.PIPE, NORTH, od, faces, met, flanged, spool);
                            assertWatertight(key);
                        }
    }

    @Test
    void wideNozzleElbowsHaveATangentSurfaceAndKeepTheirMatingFaces() {
        for (var detail : RenderDetail.values())
            for (int horizontal : new int[]{NORTH, SOUTH, WEST, EAST})
                for (double bore : new double[]{.61, .72, PipeSizes.MAX_BORE}) {
                    var key = key(Kind.PIPE, horizontal, PipeSizes.outside(bore), new int[]{DOWN, horizontal}, 0, 1 << DOWN, false);
                    var mesh = LineGeometry.mesh(key, detail);
                    assertTrue(mesh.facets().stream().anyMatch(f -> f.shading() instanceof Mesh.Torus));
                    assertFalse(mesh.facets().stream().anyMatch(f -> f.shading() instanceof Mesh.Sphere));
                    double outside = PipeSizes.outsideOf(key.outside());
                    var flange = mesh.facets().stream().filter(f -> f.material() == Material.FLANGE).toList();
                    assertTrue(flange.stream().flatMap(f -> f.positions().stream()).anyMatch(p ->
                            Math.abs(p[1]) < 1e-8 && Math.abs(Math.hypot(p[0] - .5, p[2] - .5) - PipeSizes.flange(outside) / 2) < 1e-7));
                    assertWatertight(key, detail);
                }
    }

    /** Every edge is shared by two facets, except the rims left open on a face plane where the next block continues. */
    private static void assertWatertight(Key key) {
        assertWatertight(key, RenderDetail.NORMAL);
    }

    private static void assertWatertight(Key key, RenderDetail detail) {
        var edges = new HashMap<String, Integer>();
        var ends = new HashMap<String, double[][]>();
        for (var facet : LineGeometry.mesh(key, detail).facets()) {
            // Low-detail bolt heads are single relief faces laid on top of the closed flange.
            if (detail == RenderDetail.LOW && facet.material() == Material.BOLT_FACE) continue;
            var p = facet.positions();
            for (int i = 0; i < p.size(); i++) {
                double[] a = p.get(i), b = p.get((i + 1) % p.size());
                String ka = round(a), kb = round(b), edge = ka.compareTo(kb) < 0 ? ka + "|" + kb : kb + "|" + ka;
                edges.merge(edge, 1, Integer::sum);
                ends.put(edge, new double[][]{a, b});
            }
        }
        for (var entry : edges.entrySet()) {
            if (entry.getValue() == 2) continue;
            assertEquals(1, entry.getValue(), key + " edge used " + entry.getValue() + " times");
            double[][] e = ends.get(entry.getKey());
            assertTrue(onFacePlane(e[0]) && onFacePlane(e[1]), key + " open edge off the face planes at " + round(e[0]));
        }
    }

    /** The line sizes the transition keys use: each rack width's largest line, the largest resting four-position line, and the largest lowered one. */
    private static final int[] LANE_CODES = {11, 23, 35, 36, 47};

    /**
     * Every point off its face's centre where a lane of size {@code code} meets rack face {@code face}, as packed offsets:
     * over every facing and shape a rack cell takes, every option, and every pair of arms the cell takes alone.
     */
    private static java.util.TreeSet<Integer> lanePoints(int face, int code) {
        var out = new java.util.TreeSet<Integer>();
        double outside = PipeSizes.outsideOf(code);
        for (int facing = 2; facing < 6; facing++)
            for (int corner = RackGeometry.STRAIGHT; corner <= RackGeometry.TEE; corner++) {
                var rack = new RackGeometry.Rack(facing, corner);
                for (int option = 0; option < RackGeometry.OPTIONS; option++)
                    for (int a = 0; a < 6; a++) {
                        int arms = 1 << face | 1 << a;
                        if (a == face) continue;
                        int width = RackGeometry.width(outside);
                        if (!RackGeometry.takes(option, width)) continue;
                        var lane = new RackGeometry.Lane(option, width, arms, arms, code);
                        if (!RackGeometry.fits(rack, List.of(), lane)) continue;
                        int point = RackGeometry.point(rack, option, width, outside, face);
                        if (point != 0) out.add(point);
                    }
            }
        return out;
    }

    /**
     * Transition pipes (batch 2026-10-26-pipe-laying-system, plan 6; RACK_LAYERS_PLAN I2): beside every point off its
     * face's centre where a lane meets a rack face, at each lane size and the smallest line, on to the opposite face,
     * round to each adjacent one, or a dead end; between that point and every point a lane of its size meets in a second
     * rack, opposite and above; and from a flanged off-centre point, as an off-centre nozzle's would be.
     */
    private static List<Key> transitions() {
        var keys = new ArrayList<Key>();
        int small = PipeSizes.code(PipeSizes.MIN_OUTSIDE);
        for (int lane : LANE_CODES) {
            // The pipe's west face meets a rack to its west, through that rack's east face.
            for (int at : lanePoints(EAST, lane)) {
                var step = RackGeometry.steps(at);
                for (int own : new int[]{lane, small})
                    for (int b : new int[]{-1, EAST, UP, DOWN, NORTH, SOUTH}) {
                        long faces = (long) lane << 7 * WEST | (b < 0 ? 0 : (long) own << 7 * b);
                        keys.add(new Key(Kind.PIPE, EAST, 1 << WEST | (b < 0 ? 0 : 1 << b), own, faces, 0, false, Key.offsets(WEST, step[0], step[1])));
                    }
                for (int b : new int[]{EAST, UP})
                    for (int there : lanePoints(b ^ 1, lane)) {
                        var other = RackGeometry.steps(there);
                        keys.add(new Key(Kind.PIPE, EAST, 1 << WEST | 1 << b, lane, (long) lane << 7 * WEST | (long) lane << 7 * b, 0, false,
                                Key.offsets(WEST, step[0], step[1]) | Key.offsets(b, other[0], other[1])));
                    }
            }
        }
        for (double od : new double[]{.1, .2})
            for (int b : new int[]{EAST, UP, NORTH}) {
                int code = PipeSizes.code(od);
                keys.add(new Key(Kind.PIPE, EAST, 1 << WEST | 1 << b, code, (long) code << 7 * WEST | (long) code << 7 * b, 1 << WEST, false, Key.offsets(WEST, 6, -3)));
            }
        return keys;
    }

    @Test
    void anEquipmentValveUsesTheInlineShouldersAroundTheEquipmentPipe() {
        double outside = .25;
        var key = key(Kind.VALVE, EAST, outside, new int[]{WEST, EAST}, 0, 0, false);
        double halfLength = ValveGeometry.pressureBodySize(outside)[1];
        for (var detail : RenderDetail.values()) {
            var mesh = new Mesh(detail);
            ValveGeometry.pressureOnPipe(mesh, key, Material.DESALTER_WATER_IN);
            assertEquals(1, mesh.facets().stream().filter(facet -> facet.material() == Material.DESALTER_WATER_IN).count());
            for (double side : new double[]{.5 - halfLength, .5 + halfLength}) {
                assertTrue(mesh.facets().stream().anyMatch(facet -> facet.material() == Material.FLANGE
                        && facet.positions().size() > 4
                        && facet.positions().stream().allMatch(p -> Math.abs(p[0] - side) < 1e-9)),
                        "The standard casting shoulder must close around a reduced equipment pipe");
            }
            assertTrue(ValveGeometry.pressure(key, true, detail).stream().anyMatch(p -> p.material() == Material.OPENING),
                    "A valve used as a slide-over fitting retains its bore");
        }
    }

    @Test
    void anOffsetRackExitUsesTangentBendsWhenTheDirectPathFits() {
        int code = 14; // 0.21875 m OD, west rack rim 11/32 m below the centered south rim.
        var key = new Key(Kind.PIPE, SOUTH, 1 << WEST | 1 << SOUTH, code,
                (long) code << 7 * WEST | (long) code << 7 * SOUTH, 0, false, Key.offsets(WEST, -11, 0));
        for (var detail : RenderDetail.values()) {
            var facets = LineGeometry.mesh(key, detail).facets();
            assertTrue(facets.stream().anyMatch(facet -> facet.shading() instanceof Mesh.Torus));
            assertFalse(facets.stream().anyMatch(facet -> facet.shading() instanceof Mesh.Sphere));
            assertWatertight(key, detail);
        }
    }

    @Test
    void transitionPipesStayInTheirBlockAndAreWatertight() {
        var keys = transitions();
        assertEquals(289, keys.size());
        for (var key : keys) {
            assertTrue(LineGeometry.transition(key), key.toString());
            var bounds = LineGeometry.mesh(key).bounds();
            for (int c = 0; c < 3; c++) assertTrue(bounds[c] > -1e-9 && bounds[c + 3] < 1 + 1e-9, key + " leaves its block: " + java.util.Arrays.toString(bounds));
            assertWatertight(key);
        }
        assertFalse(LineGeometry.transition(key(Kind.PIPE, EAST, .2, new int[]{WEST, EAST}, 0, 0, false)), "a centred pipe");
    }

    /**
     * Where a transition pipe meets a lane, or a centred pipe, its open rim is the other line's, vertex for vertex: the
     * facets carried round its bends arrive where the lane's and the pipe's own lie.
     */
    @Test
    void transitionRimsAreTheRimsOfTheLinesTheyMeet() {
        for (var key : transitions()) {
            double own = PipeSizes.outsideOf(key.outside());
            int sides = PipeSizes.sides(own);
            for (int face = 0; face < 6; face++) {
                if (!key.connected(face) || key.flanged(face)) continue;
                double met = PipeSizes.outsideOf(key.face(face));
                if (key.centred(face)) met = Math.min(own, met);
                var frame = new Mesh.Frame(LineGeometry.point(key, face), LineGeometry.step(face), LineGeometry.ref(face));
                var expected = new java.util.TreeSet<String>();
                for (int i = 0; i < sides; i++) expected.add(round(frame.at(2 * Math.PI * i / sides, met / 2, 0)));
                int axis = LineGeometry.axis(face);
                double plane = face & 1;
                var rim = new java.util.TreeSet<String>();
                for (var facet : LineGeometry.mesh(key).facets())
                    for (var p : facet.positions()) if (Math.abs(p[axis] - plane) < 1e-9) rim.add(round(p));
                assertEquals(expected, rim, key + " face " + face);
            }
        }
    }

    @Test
    void aViewerOutsideTheBlockSeesOnlyOuterFaces() {
        // The first polygon a sight line from outside meets must face the viewer; a back face there is a hole in game,
        // where back faces are culled (an open flange, an open body end, a missing base). Sight lines entering through a
        // connected face are skipped: the next block covers that face.
        var random = new java.util.Random(7);
        var holes = new ArrayList<String>();
        for (var key : keys()) {
            var polygons = LineGeometry.polygons(key);
            for (int ray = 0; ray < 200; ray++) {
                double[] target = {.02 + .96 * random.nextDouble(), .02 + .96 * random.nextDouble(), .02 + .96 * random.nextDouble()};
                double[] dir = {random.nextGaussian(), random.nextGaussian(), random.nextGaussian()};
                double length = Math.sqrt(dir[0] * dir[0] + dir[1] * dir[1] + dir[2] * dir[2]);
                for (int c = 0; c < 3; c++) dir[c] /= length;
                double[] origin = {target[0] - 3 * dir[0], target[1] - 3 * dir[1], target[2] - 3 * dir[2]};
                if (key.connected(entryFace(origin, dir))) continue;
                double front = Double.POSITIVE_INFINITY, back = Double.POSITIVE_INFINITY;
                Material behind = null;
                for (var polygon : polygons) {
                    double t = hit(polygon, origin, dir);
                    if (Double.isNaN(t)) continue;
                    var n = newell(polygon);
                    if (n[0] * dir[0] + n[1] * dir[1] + n[2] * dir[2] < 0) front = Math.min(front, t);
                    else if (t < back) {
                        back = t;
                        behind = polygon.material();
                    }
                }
                if (back < front - 1e-7) {
                    holes.add(key.kind() + " facing " + key.facing() + " outside " + key.outside() + " connections " + key.connections() + " towards " + round(target) + " (" + behind + ")");
                    break;
                }
            }
        }
        assertTrue(holes.isEmpty(), holes.size() + " keys show a back face from outside: " + String.join("; ", holes));
    }

    @Test
    void aReducerNarrowsTheLargerPipeToTheSmallerAtTheFace() {
        // A 0.4 m pipe meeting a 0.15 m one: the large block ends at 0.15 m on the shared face, the small one is straight.
        var large = key(Kind.PIPE, EAST, .4, new int[]{WEST, EAST}, .15, 0, false);
        var small = key(Kind.PIPE, EAST, .15, new int[]{WEST, EAST}, .4, 0, false);
        double narrow = PipeSizes.outsideOf(PipeSizes.code(.15)) / 2, wide = PipeSizes.outsideOf(PipeSizes.code(.4)) / 2;
        assertEquals(narrow, rimRadius(large, 0, 1, Material.PIPE), 1e-9);
        assertEquals(narrow, rimRadius(small, 0, 0, Material.PIPE), 1e-9);
        // The large pipe meets the 0.15 m line at both ends here (both faces carry it), so it narrows at both.
        assertEquals(narrow, rimRadius(large, 0, 0, Material.PIPE), 1e-9);
        var meetsLarge = key(Kind.PIPE, EAST, .4, new int[]{WEST, EAST}, 0, 0, false);
        assertEquals(wide, rimRadius(meetsLarge, 0, 0, Material.PIPE), 1e-9);
    }

    @Test void sightGlassNecksAreEnclosedWithoutClosingTheViewingBore(){
        var random=new java.util.Random(61);var holes=new ArrayList<String>();
        for(double bore:new double[]{.05,.21,.5,1})for(int face:new int[]{UP,NORTH,EAST})for(var axis:SightGlassGeometry.Axis.values()){
            if(axis.ordinal()==LineGeometry.axis(face))continue;
            var key=key(Kind.PIPE,face,PipeSizes.outside(bore),new int[]{face,face^1},0,0,false);
            var metal=SightGlassGeometry.build(new SightGlassGeometry.Key(key,axis),false).metal();
            double[] eye={.5,.5,.5},through=new double[3];eye[axis.ordinal()]+=2;through[axis.ordinal()]=-1;
            for(var p:metal)assertTrue(Double.isNaN(hit(p,eye,through)),"the clear centreline must not intersect metal");
            for(int ray=0;ray<80;ray++){
                double[] target={random.nextDouble(),random.nextDouble(),random.nextDouble()},dir={random.nextGaussian(),random.nextGaussian(),random.nextGaussian()};
                double length=Math.sqrt(dir[0]*dir[0]+dir[1]*dir[1]+dir[2]*dir[2]);for(int c=0;c<3;c++)dir[c]/=length;
                double[] origin={target[0]-3*dir[0],target[1]-3*dir[1],target[2]-3*dir[2]};if(key.connected(entryFace(origin,dir)))continue;
                double front=Double.POSITIVE_INFINITY,back=Double.POSITIVE_INFINITY;
                for(var p:metal){double t=hit(p,origin,dir);if(Double.isNaN(t))continue;var n=newell(p);if(n[0]*dir[0]+n[1]*dir[1]+n[2]*dir[2]<0)front=Math.min(front,t);else back=Math.min(back,t);}
                if(back<front-1e-7){holes.add("bore="+bore+" facing="+face+" window="+axis);break;}
            }
        }
        assertEquals(List.of(),holes,"the outside must not expose an uncapped neck or clipped housing face");
    }

    @Test
    void flangePairsMatchAcrossTheJoint() {
        // A pipe flanged to a strainer on its east face and the strainer's west nozzle draw flanges of one size on the shared plane.
        for (double od : new double[]{1 / 16.0, .15, .4}) {
            var pipe = key(Kind.PIPE, EAST, od, new int[]{WEST, EAST}, 0, 1 << EAST, false);
            var strainer = key(Kind.FILTER, EAST, .05, new int[]{WEST, EAST}, od, 1 << WEST | 1 << EAST, false);
            double expected = PipeSizes.flange(PipeSizes.outsideOf(PipeSizes.code(od))) / 2;
            assertEquals(expected, rimRadius(pipe, 0, 1, Material.FLANGE), 1e-9, "pipe " + od);
            assertEquals(expected, rimRadius(strainer, 0, 0, Material.FLANGE), 1e-9, "strainer " + od);
        }
        // One bolted joint a side (owner 2026-12-01): a small strainer bolts to spools whose arms weld to the line at the
        // block faces, so with its faces unflanged no flange stands on the face plane; from about 0.27 m the body's
        // flanges are the faces' joints.
        assertTrue(LineGeometry.strainerSpools(PipeSizes.code(.15)) && !LineGeometry.strainerSpools(PipeSizes.code(.3)));
        var welded = key(Kind.FILTER, EAST, .15, new int[]{WEST, EAST}, 0, 0, false);
        assertEquals(0, rimRadius(welded, 0, 0, Material.FLANGE), 1e-9);
        assertEquals(PipeSizes.outsideOf(PipeSizes.code(.15)) / 2, rimRadius(welded, 0, 0, Material.PIPE), 1e-9);
    }

    @Test
    void sourceAndSinkHaveSixEqualCoversAndNoPlacementFacing() {
        for (var kind : new Kind[]{Kind.GENERATOR, Kind.VOID}) {
            var material = kind == Kind.GENERATOR ? Material.FEED : Material.DRAIN;
            var original = LineGeometry.polygons(Key.item(kind));
            var covers = original.stream().filter(p -> p.material() == material).toList();
            assertEquals(6, covers.size());
            double coverDistance = Double.NaN;
            for (int face = 0; face < 6; face++) {
                int axis = LineGeometry.axis(face), sign = (face & 1) == 0 ? -1 : 1;
                var cover = covers.stream().filter(p -> sign * p.normals()[axis] > .99).findFirst().orElseThrow();
                var centre = centroid(List.of(cover), material);
                for (int k = 0; k < 3; k++) if (k != axis) assertEquals(.5, centre[k], 1e-9);
                double distance = Math.abs(centre[axis] - .5);
                if (Double.isNaN(coverDistance)) coverDistance = distance;
                assertEquals(coverDistance, distance, 1e-9, "top and bottom equal the side covers");
            }
            for (int facing = 0; facing < 6; facing++) {
                var rotated = LineGeometry.polygons(key(kind, facing, .15, new int[0], 0, 0, false));
                assertEquals(original.size(), rotated.size());
                for (int i = 0; i < original.size(); i++) {
                    assertArrayEquals(original.get(i).positions(), rotated.get(i).positions());
                    assertArrayEquals(original.get(i).uvs(), rotated.get(i).uvs());
                }
            }
        }
    }

    @Test
    void sourceAndSinkFlangesMatchThePipeOnEveryFace() {
        for (var kind : new Kind[]{Kind.GENERATOR, Kind.VOID})
            for (int face = 0; face < 6; face++) for (double bore : new double[]{.001, .05, .25, .6, .8}) {
                double outside = PipeSizes.outside(bore);
                var device = key(kind, NORTH, .1, new int[]{face}, outside, 1 << face, false);
                var pipe = key(Kind.PIPE, face, outside, new int[]{face ^ 1}, outside, 1 << (face ^ 1), false);
                int axis = LineGeometry.axis(face), plane = face & 1;
                assertEquals(rimRadius(pipe, axis, 1 - plane, Material.FLANGE),
                        rimRadius(device, axis, plane, Material.FLANGE), 1e-9, device.toString());
            }
    }

    @Test
    void devicesStandAsPhotographed() {
        // A control valve's actuator above a horizontal line and beside a vertical one; a basket strainer's pot under
        // the line's axis, the outlet's web (the rising passage) deeper than the inlet's fillet.
        assertTrue(centroid(LineGeometry.polygons(key(Kind.VALVE, EAST, .1, new int[0], 0, 0, false)), Material.ACTUATOR)[1] > .7);
        var vertical = centroid(LineGeometry.polygons(key(Kind.VALVE, UP, .1, new int[0], 0, 0, false)), Material.ACTUATOR);
        assertTrue(vertical[2] < .3 && Math.abs(vertical[1] - .5) < .1, List.of(vertical[0], vertical[1], vertical[2]).toString());
        var strainer = LineGeometry.polygons(key(Kind.FILTER, EAST, .15, new int[0], 0, 0, false));
        double od = PipeSizes.outsideOf(PipeSizes.code(.15));
        var pot = centroid(strainer, Material.STRAINER_POT);
        assertTrue(pot[1] < .5 - od && Math.abs(pot[0] - .5) < .01 && Math.abs(pot[2] - .5) < .01, List.of(pot[0], pot[1], pot[2]).toString());
        // The necks between the flanges' backs and the pot's wall: the pot's radius from its band, the flanges' face from
        // the body's farthest point along the run (east, x), less one flange thickness.
        double wall = 0, end = 0;
        for (var polygon : strainer)
            for (int i = 0; i < polygon.size(); i++) {
                double x = polygon.positions()[3 * i] - .5, z = polygon.positions()[3 * i + 2] - .5;
                if (polygon.material() == Material.STRAINER_POT) wall = Math.max(wall, Math.hypot(x, z));
                if (polygon.material() == Material.STRAINER_BODY) end = Math.max(end, Math.abs(x));
            }
        double back = end - PipeSizes.flangeThickness(od), inlet = 1, outlet = 1;
        for (var polygon : strainer) {
            if (polygon.material() != Material.STRAINER_BODY) continue;
            for (int i = 0; i < polygon.size(); i++) {
                double x = polygon.positions()[3 * i] - .5, y = polygon.positions()[3 * i + 1];
                if (Math.abs(x) <= wall + .003 || Math.abs(x) >= back - 1e-6) continue;
                if (x > 0) outlet = Math.min(outlet, y);
                else inlet = Math.min(inlet, y);
            }
        }
        assertTrue(inlet < .5 - .55 * od && outlet < inlet - .2 * od, "inlet " + inlet + ", outlet " + outlet);
        // From about 0.35 m a tee strainer: no pot under the line, the branch's cover over it (owner 2026-12-01).
        var tee = LineGeometry.polygons(key(Kind.FILTER, EAST, .5, new int[0], 0, 0, false));
        double big = PipeSizes.outsideOf(PipeSizes.code(.5)), high = 0;
        assertTrue(tee.stream().noneMatch(p -> p.material() == Material.STRAINER_POT), "a tee strainer has no pot");
        for (var polygon : tee)
            if (polygon.material() == Material.STRAINER_BODY)
                for (int i = 0; i < polygon.size(); i++) high = Math.max(high, polygon.positions()[3 * i + 1]);
        assertTrue(high > .5 + 1.2 * big, "the tee strainer's cover over the line: " + high);
    }

    /** Largest distance from the line's centre of {@code material} vertices on the plane {@code axis} = {@code plane}. */
    private static double rimRadius(Key key, int axis, double plane, Material material) {
        double best = 0;
        for (var polygon : LineGeometry.polygons(key)) {
            if (polygon.material() != material) continue;
            for (int i = 0; i < polygon.size(); i++) {
                double[] p = {polygon.positions()[3 * i], polygon.positions()[3 * i + 1], polygon.positions()[3 * i + 2]};
                if (Math.abs(p[axis] - plane) > 1e-9) continue;
                double d = 0;
                for (int c = 0; c < 3; c++) if (c != axis) d += (p[c] - .5) * (p[c] - .5);
                best = Math.max(best, Math.sqrt(d));
            }
        }
        return best;
    }

    private static double[] centroid(List<Mesh.Polygon> polygons, Material material) {
        var c = new double[3];
        int n = 0;
        for (var polygon : polygons) {
            if (polygon.material() != material) continue;
            for (int i = 0; i < polygon.size(); i++, n++)
                for (int a = 0; a < 3; a++) c[a] += polygon.positions()[3 * i + a];
        }
        assertTrue(n > 0, material + " drawn");
        for (int a = 0; a < 3; a++) c[a] /= n;
        return c;
    }

    /** The face (in {@link LineGeometry#STEPS} order) through which a line from outside enters the unit cell. */
    private static int entryFace(double[] origin, double[] dir) {
        int face = -1;
        double enter = Double.NEGATIVE_INFINITY;
        int[][] faces = {{4, 5}, {0, 1}, {2, 3}};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(dir[a]) < 1e-12) continue;
            double t = ((dir[a] > 0 ? 0 : 1) - origin[a]) / dir[a];
            if (t > enter) {
                enter = t;
                face = faces[a][dir[a] > 0 ? 0 : 1];
            }
        }
        return face;
    }

    /** Distance along the line to the convex polygon, or NaN where it misses. */
    private static double hit(Mesh.Polygon polygon, double[] o, double[] d) {
        double[] p = polygon.positions(), n = newell(polygon);
        double along = n[0] * d[0] + n[1] * d[1] + n[2] * d[2];
        if (Math.abs(along) < 1e-12) return Double.NaN;
        double t = (n[0] * (p[0] - o[0]) + n[1] * (p[1] - o[1]) + n[2] * (p[2] - o[2])) / along;
        double[] q = {o[0] + t * d[0], o[1] + t * d[1], o[2] + t * d[2]};
        int m = polygon.size();
        for (int i = 0; i < m; i++) {
            int j = (i + 1) % m;
            double[] e = {p[3 * j] - p[3 * i], p[3 * j + 1] - p[3 * i + 1], p[3 * j + 2] - p[3 * i + 2]};
            double[] w = {q[0] - p[3 * i], q[1] - p[3 * i + 1], q[2] - p[3 * i + 2]};
            double[] c = {e[1] * w[2] - e[2] * w[1], e[2] * w[0] - e[0] * w[2], e[0] * w[1] - e[1] * w[0]};
            if (c[0] * n[0] + c[1] * n[1] + c[2] * n[2] < -1e-12) return Double.NaN;
        }
        return t;
    }

    private static boolean onFacePlane(double[] p) {
        for (double v : p) if (Math.abs(v) < 1e-9 || Math.abs(v - 1) < 1e-9) return true;
        return false;
    }

    /** A vertex to 1e-7, the grid shifted by a third so that no dyadic coordinate (a texel multiple) falls on a rounding edge. */
    private static String round(double[] p) {
        return Math.round(p[0] * 1e7 + 1 / 3.0) + "," + Math.round(p[1] * 1e7 + 1 / 3.0) + "," + Math.round(p[2] * 1e7 + 1 / 3.0);
    }

    @Test
    void unconnectedEndsCloseInABlindFlange() {
        // Owner request 2026-10-16: "Non-connected pipe tip should look like a flange". A dead end runs straight through
        // its block and a bare pipe through both faces; every unconnected end shows a flange face, as large as the
        // pipe's flange, on the block face (a line past a nozzle's largest: its uncut flange, owner 2026-11-28).
        for (double od : SIZES)
            for (int[] faces : new int[][]{{WEST}, {}}) {
                var key = key(Kind.PIPE, EAST, od, faces, 0, 0, false);
                double drawn = PipeSizes.outsideOf(key.outside()), reach = 0;
                for (var polygon : LineGeometry.polygons(key)) {
                    if (polygon.material() != Material.FLANGE) continue;
                    double[] p = polygon.positions();
                    boolean onFace = true;
                    for (int i = 0; i < polygon.size(); i++) onFace &= Math.abs(p[3 * i] - 1) < 1e-9;
                    if (!onFace || newell(polygon)[0] <= 0) continue;
                    for (int i = 0; i < polygon.size(); i++) reach = Math.max(reach, Math.hypot(p[3 * i + 1] - .5, p[3 * i + 2] - .5));
                }
                assertEquals(PipeSizes.lineFlange(drawn) / 2, reach, .02 * PipeSizes.lineFlange(drawn) + 1e-6, key.toString());
            }
    }

    private static double[] newell(Mesh.Polygon polygon) {
        double[] p = polygon.positions(), n = new double[3];
        int m = polygon.size();
        for (int i = 0; i < m; i++) {
            int j = (i + 1) % m;
            n[0] += (p[3 * i + 1] - p[3 * j + 1]) * (p[3 * i + 2] + p[3 * j + 2]);
            n[1] += (p[3 * i + 2] - p[3 * j + 2]) * (p[3 * i] + p[3 * j]);
            n[2] += (p[3 * i] - p[3 * j]) * (p[3 * i + 1] + p[3 * j + 1]);
        }
        return n;
    }
}
