package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.math.DeterministicMath;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static com.wormzjl.icheme.science.equipment.Mesh.*;

/**
 * The drawn shape of one fluid device block, inside its cell (batch 2026-10-15-custom-equipment-rendering, owner request
 * 2026-10-16: pipes drawn at their diameter up to 1 m, accessories with connections sized by the connected pipe).
 *
 * <p>A pipe runs from its block's centre to each connected face at its own outside diameter. Two arms in line make a
 * straight run, two at right angles a long-radius elbow (bend radius 1.5 OD, shortened to leave room for an end
 * fitting), more a tee or cross along a straight run, or a ball core where no two arms are in line; one arm, or none,
 * runs straight through. Where the next pipe is smaller, a concentric reducer in the larger pipe's block narrows to it
 * at the face. Flanges stand only where a line meets equipment or a vessel nozzle, as a pair in the middle of every
 * twelfth straight block (spool ends; photo survey section 3), and as a blind flange where a line ends unconnected
 * (owner request 2026-10-16); pipes are welded elsewhere.
 *
 * <p>Pipeline devices draw their bodies from photographs (survey section 4): a globe control valve with its diaphragm
 * actuator above a horizontal line or beside a vertical one; a vertical in-line pump with its motor up on a pedestal; a
 * compressor barrel with its motor on a skid; a cast basket strainer with its pot under the line; a small
 * vertical tank on legs; and symmetric six-faced source and sink housings. Each draws a flanged nozzle at the size of
 * the line met at each connected face; an in-line device draws its two line nozzles even unconnected.
 */
public final class LineGeometry {
    /** Faces in Minecraft's {@code Direction} order (down, up, north, south, west, east), and their unit steps. */
    public static final int[][] STEPS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    /** A line nozzle with no pipe met and no size of its own: 0.1 m, a 3" line. */
    public static final double NOZZLE = .1;
    /** The step of a face point's offset from the face's centre: 1/32 m, so a rack slot's centre is a whole number of steps. */
    public static final double OFFSET = 1 / 32.0;
    /** Pipes are welded in spools of this many blocks; the block at each spool end carries a flange pair (a rack lane's, staggered by its position). */
    public static final int SPOOL = 12;
    private static final double[] CENTRE = {.5, .5, .5};
    private static final int DOWN = 0, UP = 1, NORTH = 2, SOUTH = 3;
    public static final double EXCHANGER_POST_HALF_WIDTH = 2 / 16.0;
    public static final double EXCHANGER_BASE_HALF_WIDTH = 4.5 / 16.0;
    public static final double EXCHANGER_BASE_HEIGHT = 1 / 16.0;
    private static final int TOP = 1 << 3;
    private static final int BOTTOM = 1 << 2;

    /**
     * What a device block draws. {@code facing} and the six faces follow {@link #STEPS}; {@code connections} has a bit per
     * connected face; {@code outside} is the device's own outside diameter as a {@link PipeSizes#code}; {@code faces}
     * holds, seven bits per face, the outside diameter of the line met there (0: none); {@code flanged} has a bit per face
     * whose joint is flanged; {@code spool} marks a straight pipe at a spool end. {@code offsets} holds, ten bits per face,
     * where the line met there leaves the face's centre (batch 2026-10-26-pipe-laying-system, plan 6): two signed five-bit
     * steps of {@link #OFFSET} along the face's in-plane axes, (axis + 1) % 3 then (axis + 2) % 3; 0 is centred.
     */
    public record Key(Kind kind, int facing, int connections, int outside, long faces, int flanged, boolean spool, long offsets) {
        /** A key whose every face point is centred. */
        public Key(Kind kind, int facing, int connections, int outside, long faces, int flanged, boolean spool) {
            this(kind, facing, connections, outside, faces, flanged, spool, 0);
        }

        /** Face {@code face}'s point off its centre along its in-plane axis {@code k} (0 or 1), in {@link #OFFSET} steps. */
        public int offset(int face, int k) {
            int v = (int) (offsets >>> (10 * face + 5 * k) & 31);
            return v >= 16 ? v - 32 : v;
        }

        public boolean centred(int face) {
            return (offsets >>> 10 * face & 1023) == 0;
        }

        /** The {@link #offsets} bits of face {@code face} at steps {@code u} and {@code v} (each -16 to 15). */
        public static long offsets(int face, int u, int v) {
            if (u < -16 || u > 15 || v < -16 || v > 15) throw new IllegalArgumentException("Face offset " + u + ", " + v + " out of range");
            return ((long) (u & 31) | (long) (v & 31) << 5) << 10 * face;
        }

        public boolean connected(int face) {
            return (connections >> face & 1) != 0;
        }

        public int face(int face) {
            return (int) (faces >>> (7 * face) & 127);
        }

        public boolean flanged(int face) {
            return (flanged >> face & 1) != 0;
        }

        /** Adds a welded branch at the actual neighbour's size and face point, preserving every other connection. */
        public Key withConnection(int face, int code, int u, int v) {
            if (face < 0 || face >= 6 || code <= 0 || code > 127) throw new IllegalArgumentException("Invalid pipe connection");
            long nextFaces = (faces & ~(127L << 7 * face)) | (long) code << 7 * face;
            long nextOffsets = (offsets & ~(1023L << 10 * face)) | offsets(face, u, v);
            return new Key(kind, facing, connections | 1 << face, outside, nextFaces, flanged & ~(1 << face), spool, nextOffsets);
        }

        /** An item's look: a pipe 0.25 m across lying north-south, a device on a 0.15 m line. */
        public static Key item(Kind kind) {
            if (kind == Kind.PIPE) {
                int code = PipeSizes.code(.25);
                return new Key(kind, NORTH, 1 << NORTH | 1 << SOUTH, code, (long) code << 7 * NORTH | (long) code << 7 * SOUTH, 0, false);
            }
            return new Key(kind, NORTH, 0, PipeSizes.code(.15), 0, 0, false);
        }
    }

    private LineGeometry() {
    }

    /** The block's polygons, cell-local. */
    public static List<Polygon> polygons(Key key) { return polygons(key, RenderDetail.NORMAL); }
    public static List<Polygon> polygons(Key key, RenderDetail detail) {
        if(key.kind()==Kind.VALVE)return ValveGeometry.pressure(key,false,detail);
        var mesh = mesh(key, detail);
        return key.kind() == Kind.FILTER ? overhanging(mesh) : kept(mesh, key);
    }

    /** Keep any portions of an off-centre pipe that extend into a neighboring cell. */
    static List<Polygon> kept(Mesh mesh, Key key) {
        return keepsOverhang(mesh, key) ? overhanging(mesh) : mesh.cell(0, 0, 0);
    }

    private static boolean keepsOverhang(Mesh mesh, Key key) {
        if (beyond(key)) return true;
        if (key.kind() != Kind.PIPE || key.offsets() == 0) return false;
        var bounds = mesh.bounds();
        if (bounds == null) return false;
        for (int axis = 0; axis < 3; axis++)
            if (bounds[axis] < -EPS || bounds[axis + 3] > 1 + EPS) return true;
        return false;
    }

    /** Flanges and fittings on either end of an oversized line may extend past the block edge. */
    static boolean beyond(Key key) {
        int nozzle = PipeSizes.code(PipeSizes.MAX_OUTSIDE);
        if (key.outside() > nozzle) return true;
        for (int face = 0; face < 6; face++) if (key.face(face) > nozzle) return true;
        return false;
    }

    /** The same clipped polygons as a stand-alone device's model, restricted to its actual line connections. */
    public static List<Polygon> connectionPolygons(Key key, RenderDetail detail) {
        var mesh = mesh(key, detail);
        if (key.kind() == Kind.VALVE || key.kind() == Kind.FILTER || keepsOverhang(mesh, key)) return overhanging(mesh, true);
        return connectionCell(mesh, 0, 0, 0);
    }

    private static List<Polygon> connectionCell(Mesh mesh, int x, int y, int z) {
        var polygons = new ArrayList<Polygon>();
        for (var facet : mesh.facets()) if (facet.run()) mesh.cell(facet, x, y, z, polygons);
        return polygons;
    }

    /**
     * A conduit cell: where {@code routed} and it has one or two joints with a point off centre, its body follows the
     * cell's axis-leg centre line ({@link #route}); a centred cell and a junction keep the fitted pipe mesh.
     */
    static List<Polygon> conduit(int joints, long offsets, double outside, @Nullable SubBlockRoute.Bends bends) {
        int drawn = joints;
        if (Integer.bitCount(drawn) == 0) drawn = 48;
        else if (Integer.bitCount(drawn) == 1) drawn |= 1 << (Integer.numberOfTrailingZeros(drawn) ^ 1);
        // A cell whose points are all centred and that no neighbour's bend reaches into keeps its fitted mesh.
        if (bends != null && bends.chain().pa() == 0 && bends.chain().pb() == 0 && bends.unreached()) bends = null;
        if (bends != null) offsets = stub(joints, offsets);
        var key = new Key(Kind.PIPE, 5, drawn, PipeSizes.code(outside), 0, 0, false, offsets);
        int sides = PipeSizes.sides(outside);
        var fittings = new Mesh();
        var out = new ArrayList<Polygon>();
        if (bends == null) out.addAll(polygons(key));
        else out.addAll(cable(bends, outside));
        for (int face = 0; face < 6; face++) if (key.connected(face)) {
            // A face a bend crosses or reaches through carries no collar on either side.
            if (bends != null && (face == bends.chain().a() && bends.crossedA() || face == bends.chain().b() && bends.crossedB())) continue;
            var frame = new Frame(point(key, face), step(face), ref(face));
            fittings.hoop(frame, outside / 2, .60 * outside, -.02, 0, sides, Material.FLANGE);
            // Insulated cable fills its enclosure. Recess the face so adjoining blocks never share coplanar caps.
            fittings.disc(frame, outside / 2, -.002, sides, 1, Material.OPENING);
        }
        out.addAll(overhanging(fittings));
        return List.copyOf(out);
    }

    /**
     * A cable cell's body along its chain ({@link SubBlockRoute#bends}): a radius per bend, a ball corner where it is under
     * 1.05 radii; a bend larger than its own end leg is drawn in full and overhangs into the next block; the tube on an end
     * leg starts where the neighbour's bend reaches in through that face.
     */
    static List<Polygon> cable(SubBlockRoute.Bends bends, double outside) {
        var chain = bends.chain();
        var points = chain.points();
        int legs = points.size() - 1, sides = PipeSizes.sides(outside);
        double r = outside / 2;
        var dirs = new double[legs][];
        var lengths = new double[legs];
        for (int k = 0; k < legs; k++) {
            var d = sub(points.get(k + 1), points.get(k));
            lengths[k] = Math.sqrt(dot(d, d));
            dirs[k] = scale(d, 1 / lengths[k]);
        }
        // Tangent length at each corner: its radius, or none at a ball corner.
        var tangent = new double[legs + 1];
        var radius = new double[legs + 1];
        for (int k = 1; k < legs; k++) {
            radius[k] = bends.radii()[k - 1] / 128.0;
            tangent[k] = radius[k] < 1.05 * r ? 0 : radius[k];
        }
        var m = new Mesh();
        var facets = square(ref(chain.a()), dirs[0]);
        for (int k = 0; k < legs; k++) {
            double from = k == 0 ? bends.reachA() / 128.0 : tangent[k], to = lengths[k] - (k == legs - 1 ? bends.reachB() / 128.0 : tangent[k + 1]);
            if (to > from + EPS) {
                boolean previous = m.run(true);
                m.prism(new Frame(points.get(k), dirs[k], facets), r, from, to, sides, Material.PIPE);
                m.run(previous);
            }
            if (k == legs - 1) break;
            double[] u = dirs[k], w = dirs[k + 1];
            if (tangent[k + 1] == 0) {
                // No bend fits: a ball corner, the legs closed into it.
                var p = points.get(k + 1);
                m.sphere(p, r / DeterministicMath.cos(Math.PI / sides), sides, Material.PIPE);
                facets = square(ref(face(w)), w);
                continue;
            }
            double bend = radius[k + 1];
            var radial = neg(w);
            var axis = cross(u, w);
            var centre = plus(sub(points.get(k + 1), scale(u, bend)), scale(w, bend));
            double turn = Math.PI / 2;
            double phase = DeterministicMath.atan2(dot(facets, axis), dot(facets, radial));
            m.torus(new Frame(centre, axis, radial), bend, r, 0, turn, Math.max(3, (int) Math.ceil(turn * bend / .08)), sides, phase, Material.PIPE);
            // The facet reference carried round the bend: at the same angle from the outward radial at its end.
            var end = plus(scale(radial, DeterministicMath.cos(turn)), scale(u, DeterministicMath.sin(turn)));
            facets = plus(scale(end, DeterministicMath.cos(phase)), scale(axis, DeterministicMath.sin(phase)));
        }
        return overhanging(m);
    }

    /**
     * The centre line of a plain conduit cell with one or two joints and a point off centre ({@link SubBlockRoute#cell}),
     * or null; null too where no axis chain exists (a point on the cell's edge), which keeps the fitted pipe mesh. A
     * one-joint cell runs straight on to the opposite face at its joint's point.
     */
    static @Nullable List<double[]> route(int joints, long offsets, double outside) {
        int count = Integer.bitCount(joints);
        if (count < 1 || count > 2) return null;
        int a = Integer.numberOfTrailingZeros(joints), b = count == 2 ? Integer.numberOfTrailingZeros(joints & ~(1 << a)) : a ^ 1;
        int pa = (int) (offsets >> 10 * a) & 1023, pb = count == 2 ? (int) (offsets >> 10 * b) & 1023 : pa;
        if (pa == 0 && pb == 0) return null;
        var curve = SubBlockRoute.cell(a, pa, b, pb, outside);
        return curve == null ? null : curve.points();
    }

    /** A one-joint cell's offsets with its open far face at the joint's point; other cells' unchanged. */
    static long stub(int joints, long offsets) {
        if (Integer.bitCount(joints) != 1) return offsets;
        int a = Integer.numberOfTrailingZeros(joints), b = a ^ 1;
        return offsets & ~(1023L << 10 * b) | (offsets >> 10 * a & 1023) << 10 * b;
    }

    /** A conduit lead with face-normal end legs, swept by the same fitted-line mesher as rack pipes. */
    public static List<Polygon> conduit(List<double[]> path,double outside) {
        var mesh = new Mesh();
        sweep(mesh, path, outside, PipeSizes.sides(outside), false, Material.PIPE);
        return overhanging(mesh);
    }

    /**
     * Adds an equipment tube or conduit to an equipment mesh, with the same fitted sweep, its ends oblique to a block face
     * where they are. Each corner takes its own bend, 1.5 OD or what its two legs leave it ({@link #bends}): a short leg
     * tightens the corners beside it only, and no corner is a ball.
     */
    static void tube(Mesh mesh, List<double[]> path, double outside, int sides, Material material) {
        sweep(mesh, path, outside, sides, true, material);
    }

    private static void sweep(Mesh mesh, List<double[]> path, double outside, int sides, boolean obliqueEnds, Material material) {
        var points=new ArrayList<double[]>();
        for(var p:path)if(points.isEmpty()||dot(sub(p,points.getLast()),sub(p,points.getLast()))>EPS)points.add(p);
        if(points.size()<2)return;
        var end=new End(outside,false,0,0,true);
        var fitted=fitted(points,end,end,outside);
        var first = fitted.dirs()[0];
        var last = fitted.dirs()[fitted.dirs().length - 1];
        int a = face(neg(first)), b = face(last);
        if (fitted.dirs().length == 1) {
            var reference = obliqueEnds ? square(ref(a), first) : ref(a);
            mesh.prism(new Frame(fitted.points().getFirst(), first, reference), outside / 2, 0, fitted.lengths()[0], sides, material);
        } else if (obliqueEnds) {
            line(mesh, fitted, a, b, outside, sides, neg(first), last, material, bends(fitted, outside), TUBE_STEP);
        } else {
            line(mesh, fitted, a, b, outside, sides, false);
        }
    }

    private static int face(double[] v){int axis=0;for(int k=1;k<3;k++)if(Math.abs(v[k])>Math.abs(v[axis]))axis=k;return (axis==0?4:axis==1?0:2)+(v[axis]>0?1:0);}

    /** The in-line filter, a cast basket strainer sized from its host pipe ({@link #strainer}), keeping its overhanging pot. */
    public static List<Polygon> filterPolygons(Key pipe){return filterPolygons(pipe,RenderDetail.NORMAL);}
    public static List<Polygon> filterPolygons(Key pipe,RenderDetail detail){return overhanging(mesh(new Key(Kind.FILTER,pipe.facing,pipe.connections,pipe.outside,pipe.faces,pipe.flanged,pipe.spool,pipe.offsets),detail));}

    /** Keep decorative overhangs in their owning block model, with UV/cell clipping intact. */
    static List<Polygon> overhanging(Mesh mesh) {
        return overhanging(mesh, false);
    }

    private static List<Polygon> overhanging(Mesh mesh, boolean connectionsOnly) {
        var bounds=mesh.bounds();if(bounds==null)return List.of();var out=new ArrayList<Polygon>();
        for(int x=(int)Math.floor(bounds[0]);x<=Math.floor(bounds[3]);x++)
            for(int y=(int)Math.floor(bounds[1]);y<=Math.floor(bounds[4]);y++)
                for(int z=(int)Math.floor(bounds[2]);z<=Math.floor(bounds[5]);z++)
                    for(var polygon:connectionsOnly ? connectionCell(mesh,x,y,z) : mesh.cell(x,y,z)) {
                    var positions=polygon.positions().clone();
                    for(int v=0;v<positions.length;v+=3){positions[v]+=x;positions[v+1]+=y;positions[v+2]+=z;}
                    out.add(new Polygon(positions,polygon.uvs(),polygon.normals(),polygon.material(),polygon.pipework()));
                }
        return List.copyOf(out);
    }

    static Mesh mesh(Key key) { return mesh(key, RenderDetail.NORMAL); }
    static Mesh mesh(Key key, RenderDetail detail) {
        var m = new Mesh(detail);
        switch (key.kind()) {
            case PIPE -> pipe(m, key);
            case VALVE -> valve(m, key);
            case FILTER -> strainer(m, key);
            case RESERVOIR -> tank(m, key);
            case GENERATOR -> boundary(m, key, Material.FEED);
            case VOID -> boundary(m, key, Material.DRAIN);
            // A diverter valve (batch 2026-11-09-batch-distiller): the pipe through its open pair, its plug body and its actuator (W6).
            case DIVERTER_VALVE -> diverter(m, key);
        }
        return m;
    }

    // ---- Pipes -----------------------------------------------------------------------------------------------------

    /** How a line ends at a face: its outside, flange/fitting lengths, and whether it mates with another block. */
    record End(double outside, boolean flange, double reducer, double tail, boolean joined) {
        static End flanged(double outside, boolean joined) {
            return new End(outside, true, 0, PipeSizes.flangeThickness(outside) + PipeSizes.hub(outside), joined);
        }
    }

    /**
     * A pipe of outside {@code od} at face {@code i}: it narrows to a smaller line met there, and is flanged where the joint
     * is; where it meets nothing it ends in a blind flange of its own size (owner request 2026-10-16).
     */
    static End end(Key key, int i, double od) {
        if (!key.connected(i)) return End.flanged(od, false);
        int code = key.face(i);
        double met = code == 0 ? od : PipeSizes.outsideOf(code);
        // Only an off-centre point widens to a larger line met there: a rack lane draws no reducer of its own.
        if (key.centred(i)) met = Math.min(od, met);
        double reducer = Math.abs(met - od) > EPS ? reducerLength(Math.max(od, met)) : 0;
        double tail = reducer + (key.flanged(i) ? PipeSizes.flangeThickness(met) + PipeSizes.hub(met) : 0);
        return new End(met, key.flanged(i), reducer, tail, true);
    }

    /** The end of a fitting's own arm at face {@code i}: always flanged, its flange and hub after any reducer. */
    static End fittingEnd(Key key, int i, double od) {
        var end = end(key, i, od);
        return new End(end.outside(), true, end.reducer(), end.reducer() + PipeSizes.flangeThickness(end.outside()) + PipeSizes.hub(end.outside()), end.joined());
    }

    /** A concentric reducer's length: ASME B16.9 gives 0.6 to 1.3 times the large end; 0.8 OD, a texel to 0.3 m. */
    static double reducerLength(double large) {
        return Math.max(1 / 16.0, Math.min(.3, .8 * large));
    }

    /** A welded shoe joins a centred horizontal arm to the iron post in the cell below. */
    public static List<Mesh.Polygon> supportShoe(Key key, RenderDetail detail) {
        if (key.connected(DOWN)) return List.of();
        for (int face = NORTH; face < STEPS.length; face++) {
            if (!key.connected(face) || !key.centred(face)) continue;
            var mesh = new Mesh(detail);
            double top = .52 - PipeSizes.outsideOf(key.outside()) / 2;
            double bottom = top - 1 / 16.0;
            double endX = .5 + STEPS[face][0] * .4375;
            double endZ = .5 + STEPS[face][2] * .4375;
            mesh.box(new double[]{.4375, 0, .4375}, new double[]{.5625, bottom, .5625}, ALL_FACES, Material.STEELWORK);
            mesh.box(new double[]{Math.min(.4375, endX), bottom, Math.min(.4375, endZ)},
                    new double[]{Math.max(.5625, endX), top, Math.max(.5625, endZ)}, ALL_FACES, Material.STEELWORK);
            return mesh.cell(0, 0, 0);
        }
        return List.of();
    }

    /** Box-section column with a base plate on the lowest block. Only the sides of continuous columns are exposed. */
    public static List<Mesh.Polygon> exchangerStationPost(boolean base, RenderDetail detail) {
        var mesh = new Mesh(detail);
        if (base) supportBox(mesh, EXCHANGER_BASE_HALF_WIDTH, 0, EXCHANGER_BASE_HEIGHT, ALL_FACES);
        supportBox(mesh, EXCHANGER_POST_HALF_WIDTH, base ? EXCHANGER_BASE_HEIGHT : 0, 1, ALL_FACES & ~(TOP | BOTTOM));
        return mesh.cell(0, 0, 0);
    }

    /** The tall station post ends in a broad shoe under the horizontal pipe. */
    public static List<Mesh.Polygon> exchangerStationShoe(Key key, RenderDetail detail) {
        if (key.connected(DOWN)) return List.of();
        int horizontal = key.connections() & ~(1 << DOWN | 1 << UP);
        if (horizontal == 0) return List.of();
        var mesh = new Mesh(detail);
        double top = .54 - PipeSizes.outsideOf(key.outside()) / 2;
        double flange = top - Math.min(1 / 16.0, top / 2);
        supportBox(mesh, EXCHANGER_POST_HALF_WIDTH, 0, flange, ALL_FACES & ~(TOP | BOTTOM));
        supportBox(mesh, 3 / 16.0, flange, top, ALL_FACES);
        return mesh.cell(0, 0, 0);
    }

    /** A ground-level pedestal supporting a paired exchanger's valve or terminal flange. */
    public static List<Mesh.Polygon> exchangerStationFoot(Key key, RenderDetail detail) {
        double radius = PipeSizes.outsideOf(key.outside()) / 2;
        double stem = Math.min(.10, .55 * radius);
        var mesh = new Mesh(detail);
        supportBox(mesh, EXCHANGER_BASE_HALF_WIDTH, 0, EXCHANGER_BASE_HEIGHT, ALL_FACES);
        supportBox(mesh, stem, EXCHANGER_BASE_HEIGHT, .43, ALL_FACES & ~(TOP | BOTTOM));
        supportBox(mesh, stem + 1 / 16.0, .43, .48, ALL_FACES);
        return mesh.cell(0, 0, 0);
    }

    private static void supportBox(Mesh mesh, double halfWidth, double bottom, double top, int faces) {
        mesh.box(new double[]{.5 - halfWidth, bottom, .5 - halfWidth},
                new double[]{.5 + halfWidth, top, .5 + halfWidth}, faces, Material.STEELWORK);
    }

    private static void pipe(Mesh m, Key key) {
        double od = PipeSizes.outsideOf(key.outside());
        int sides = PipeSizes.sides(od);
        var arms = new ArrayList<Integer>();
        for (int i = 0; i < 6; i++) if (key.connected(i)) arms.add(i);
        if (transition(key)) {
            transition(m, key, arms, od, sides);
            return;
        }
        if (arms.size() > 2 && arms.stream().anyMatch(i -> !key.centred(i))) {
            // A branch added to a transition retains each built face point. Centred tee arms cannot reach those ends.
            offsetJunction(m, key, arms, od, sides);
            return;
        }
        if (arms.size() <= 1) {
            // Unconnected, a length along its facing; a dead end, straight on from its connection: blind flanges where
            // the line ends.
            run(m, key, arms.isEmpty() ? key.facing() & ~1 : arms.getFirst(), od, sides, false);
            return;
        }
        if (arms.size() == 2) {
            int a = arms.get(0), b = arms.get(1);
            if ((a ^ 1) == b) run(m, key, a, od, sides, key.spool());
            else elbow(m, key, a, b, od, sides);
            return;
        }
        // Tee or cross: a straight run through the block (the facing's axis first), branches welded into it.
        int through = -1;
        for (int i : new int[]{key.facing() & ~1, 4, 2, 0})
            if (through < 0 && key.connected(i) && key.connected(i ^ 1)) through = i;
        if (through < 0) ball(m, od, sides);
        else run(m, key, through, od, sides, false);
        for (int i : arms)
            if (through < 0 || (i & ~1) != through) arm(m, i, 0, od, end(key, i, od), ref(i), sides, true);
    }

    /**
     * The ball a dead end, a corner or a core ends its arms in: around the pipe's facets, but inside the block, so a line
     * of one block across keeps its ball whole; the arms ending in it close their start (see {@link #arm}).
     */
    private static void ball(Mesh m, double od, int sides) {
        m.sphere(CENTRE, Math.min(.5, od / 2 / DeterministicMath.cos(Math.PI / sides)), sides, Material.PIPE);
    }

    /** A straight length through faces {@code i} and its opposite, with a flange pair in the middle at a spool end. */
    private static void run(Mesh m, Key key, int i, double od, int sides, boolean spool) {
        int forward = i | 1;
        int backward = forward ^ 1;
        var axis = frame(forward, ref(forward));
        var backEnd = end(key, backward, od);
        var frontEnd = end(key, forward, od);
        double from = spool ? spoolPair(m, frame(i, ref(i)), od, sides) : 0;
        double back = Math.max(from, .5 - backEnd.tail());
        double front = Math.max(from, .5 - frontEnd.tail());
        // Both ends use the same texture orientation and facet cuts, even across cell boundaries.
        boolean previousRun = m.run(true);
        if (spool) {
            if (back > from + EPS) m.straightPipe(axis, od / 2, -back, -from, sides);
            if (front > from + EPS) m.straightPipe(axis, od / 2, from, front, sides);
        } else if (back + front > EPS) {
            m.straightPipe(axis, od / 2, -back, front, sides);
        }
        m.run(previousRun);
        arm(m, backward, back, od, backEnd, ref(backward), sides, false);
        arm(m, forward, front, od, frontEnd, ref(forward), sides, false);
    }

    /**
     * The flange pair between two spools, its seam at {@code f}'s origin square to its axis, and the necks either side;
     * returns how far along the axis each side reaches, where the pipe goes on.
     */
    static double spoolPair(Mesh m, Frame f, double od, int sides) {
        double t = PipeSizes.flangeThickness(od), hub = PipeSizes.hub(od);
        double flange = PipeSizes.lineFlange(od) / 2, hubR = PipeSizes.hubOutside(od) / 2;
        double halfSeam = PipeSizes.FLANGE_SEAM / 2;
        m.prism(f, flange, -t, -halfSeam, sides, Material.FLANGE);
        m.prism(f, flange, -halfSeam, halfSeam, sides, Material.OPENING);
        m.prism(f, flange, halfSeam, t, sides, Material.FLANGE);
        for (int side = -1; side <= 1; side += 2) {
            m.annulus(f, hubR, flange, side * t, sides, side, Material.FLANGE);
            m.bolts(f, od, hubR, flange, side * t, side, Material.BOLT);
            m.frustum(f, hubR, od / 2, side * t, side * (t + hub), sides, Material.PIPE);
        }
        return t + hub;
    }

    /**
     * The tangent distance of a centred quarter bend, reserving the length of each fitted end.
     */
    static double bend(End ea, End eb, double od) {
        return Math.min(1.5 * od, .5 - Math.max(ea.tail(), eb.tail()));
    }

    /** Keep the mating plate full thickness. Prefer a shorter reducer, then shorten the straight weld neck
     * and reducer together where necessary. Both meet the original end diameters. */
    static End fit(End end, double room) {
        double plate = end.flange() ? PipeSizes.flangeThickness(end.outside()) : 0;
        if (end.tail() <= room || room <= plate + EPS) return end;
        double neck = end.tail() - end.reducer() - plate;
        double available = room - plate;
        double reducer = Math.min(end.reducer(), Math.max(1 / 16.0, available - neck));
        if (neck + reducer > available) reducer *= available / (neck + reducer);
        return new End(end.outside(), end.flange(), reducer, room, end.joined());
    }

    /**
     * A tangent quarter bend between the pipe's fittings. A line past a nozzle's largest turns in the ball, as a junction's
     * corner does, its reducers and flanges at full length: a bend of 1.05 radii leaves them a few millimetres of its
     * block, or none.
     */
    private static void elbow(Mesh m, Key key, int a, int b, double od, int sides) {
        End ea = end(key, a, od), eb = end(key, b, od);
        if (key.outside() > PipeSizes.code(PipeSizes.MAX_OUTSIDE)) {
            ball(m, od, sides);
            arm(m, a, 0, od, ea, ref(a), sides, true);
            arm(m, b, 0, od, eb, ref(b), sides, true);
            return;
        }
        double r = od / 2, room = .5 - 1.05 * r;
        ea = fit(ea, room);
        eb = fit(eb, room);
        double bend = bend(ea, eb, od);
        double[] da = step(a), db = step(b);
        var origin = new double[]{.5 + bend * (da[0] + db[0]), .5 + bend * (da[1] + db[1]), .5 + bend * (da[2] + db[2])};
        // Angle 0 at the tangent point on arm a (towards -b), sweeping a quarter turn to the tangent point on arm b.
        var f = new Frame(origin, cross(db, da), neg(db));
        int segments = Math.max(3, (int) Math.ceil(Math.PI / 2 * bend / .08));
        m.torus(f, bend, r, 0, Math.PI / 2, segments, sides, Material.PIPE);
        // Each arm's prism starts its facets where the torus's cross-section does, so the rims meet vertex to vertex.
        arm(m, a, bend, od, ea, neg(db), sides, false);
        arm(m, b, bend, od, eb, neg(da), sides, false);
    }

    /**
     * A line from {@code from} (metres from the block's centre along face {@code i}) to the face, at outside {@code od},
     * ending as {@code end} says: a reducer, then a square-shouldered flange, or a square cut where nothing connects. A
     * {@code closed} arm also closes its start: it starts inside a ball or a device body whose facets need not cover its
     * rim, and as a closed solid it shows no opening wherever it pokes out. An arm starting within its flange is the
     * flange alone, closed by the flange's own back.
     */
    static void arm(Mesh m, int i, double from, double od, End end, double[] ref, int sides, boolean closed) {
        arm(m, CENTRE, i, from, od, end, ref, sides, closed);
    }

    /** {@link #arm} along the line through {@code origin}, a point half a block in from face {@code i}. */
    static void arm(Mesh m, double[] origin, int i, double from, double od, End end, double[] ref, int sides, boolean closed) {
        arm(m, new Frame(origin, step(i), ref), from, od, end, sides, closed);
    }

    private static void arm(Mesh m, Frame f, double from, double od, End end, int sides, boolean closed) {
        arm(m, f, from, od, end, sides, closed, Material.PIPE);
    }

    private static void arm(Mesh m, Frame f, double from, double od, End end, int sides, boolean closed, Material material) {
        boolean previousRun = m.run(true);
        double r = od / 2, z = Math.max(from, .5 - end.tail());
        double body = end.flange() ? .5 - PipeSizes.flangeThickness(end.outside()) : .5;
        if (closed && from < body - EPS) m.annulus(f, 0, r, from, sides, -1, material);
        if (z > from + EPS) m.prism(f, r, from, z, sides, material);
        if (end.reducer() > 0) {
            double z1 = Math.max(z, .5 - end.tail() + end.reducer());
            if (z1 > z + EPS) m.frustum(f, r, end.outside() / 2, z, z1, sides, material);
            z = z1;
        }
        if (end.flange()) flange(m, f, end.outside(), z, sides, end.joined());
        // A bare end meeting nothing (a rack lane's) is capped.
        else if (!end.joined()) m.annulus(f, 0, r, z, sides, 1, material);
        m.run(previousRun);
    }

    /**
     * A square-shouldered flange whose face lies on the block face: its straight neck from {@code z}, the back of the flange, its rim and its
     * face, a blind flange where nothing meets it. Where a flange of one size meets it, the two faces lie in one plane
     * and look opposite ways, so only one is ever towards the viewer, and it lies inside the other flange. Without a hub
     * (the line starts within the flange) its back is a whole disc.
     */
    private static void flange(Mesh m, Frame f, double od, double z, int sides, boolean joined) {
        double t = PipeSizes.flangeThickness(od), flange = PipeSizes.lineFlange(od) / 2, hubR = PipeSizes.hubOutside(od) / 2;
        boolean hub = .5 - t > z + EPS;
        if (hub) m.frustum(f, od / 2, hubR, z, .5 - t, sides, Material.PIPE);
        m.annulus(f, hub ? hubR : 0, flange, .5 - t, sides, -1, Material.FLANGE);
        m.bolts(f, od, hub ? hubR : od / 2, flange, .5 - t, -1, Material.BOLT);
        double seam = joined ? PipeSizes.FLANGE_SEAM / 2 : 0;
        m.prism(f, flange, .5 - t, .5 - seam, sides, Material.FLANGE);
        if (joined) m.prism(f, flange, .5 - seam, .5, sides, Material.OPENING);
        m.annulus(f, 0, flange, .5, sides, 1, Material.FLANGE);
    }

    /** Off-centre junction branches use the same fitted sweep as transition pipes, meeting inside one closed hub. */
    private static void offsetJunction(Mesh m, Key key, List<Integer> arms, double od, int sides) {
        ball(m, od, sides);
        var centre = new double[]{.5, .5, .5};
        for (int face : arms) {
            if (key.centred(face)) {
                arm(m, face, 0, od, end(key, face, od), ref(face), sides, true);
                continue;
            }
            var outward = step(face);
            var point = point(key, face);
            var path = List.of(point, sub(point, scale(outward, .25)), plus(centre, scale(outward, .25)), centre);
            line(m, fitted(path, end(key, face, od), new End(od, false, 0, 0, true), od), face, face ^ 1, od, sides);
        }
    }

    // ---- Transition pipes ------------------------------------------------------------------------------------------

    /** Face {@code face}'s point: its centre, moved by the key's offset along the face's in-plane axes. */
    static double[] point(Key key, int face) {
        var p = new double[]{.5, .5, .5};
        int axis = axis(face);
        p[axis] = face & 1;
        p[(axis + 1) % 3] += key.offset(face, 0) * OFFSET;
        p[(axis + 2) % 3] += key.offset(face, 1) * OFFSET;
        return p;
    }

    /**
     * A transition pipe (plan 6): at most two joints, one at an off-centre point (a rack lane's). To the opposite face it
     * offsets in two equal bends a quarter block in from each face. To an adjacent face it turns once, in the plane of the
     * two faces: use one offset on the leg that can take the widest bends. Split the offset across both legs only where
     * a single offset cannot fit a bend radius of one pipe diameter and splitting provides more room. A dead end runs on to its opposite
     * face's centre, closed by a blind flange there.
     */
    private static void transition(Mesh m, Key key, List<Integer> arms, double od, int sides) {
        int a = arms.getFirst(), b = arms.size() == 2 ? arms.get(1) : a ^ 1;
        double[] pa = point(key, a), pb = point(key, b);
        End ea = end(key, a, od), eb = end(key, b, od);
        double r = od / 2;
        if ((a ^ 1) == b) {
            var across = step(b);
            var lateral = sub(sub(pb, pa), across);
            if (dot(lateral, lateral) < EPS) {
                // In line: straight through, off the block's centre.
                var origin = lerp(pa, pb, .5);
                arm(m, origin, a, 0, od, ea, ref(a), sides, false);
                arm(m, origin, b, 0, od, eb, ref(b), sides, false);
                return;
            }
            // A quarter block in from each face gives the largest bends (the straights and the slant are then equally tight).
            double in = Math.min(.4, Math.max(.25, Math.max(ea.tail(), eb.tail()) + .15));
            line(m, fitted(List.of(pa, plus(pa, scale(across, in)), sub(pb, scale(across, in)), pb), ea, eb, od), a, b, od, sides);
            return;
        }
        int axisA = axis(a), axisB = axis(b), third = 3 - axisA - axisB;
        double[] inA = neg(step(a)), outB = step(b);
        // Turning where the faces' lines meet in the plane of the turn, the offset along the third axis after the turn or before it.
        var meet = new double[3];
        meet[axisA] = pb[axisA];
        meet[axisB] = pa[axisB];
        meet[third] = pa[third];
        double legA = Math.abs(meet[axisA] - pa[axisA]), legB = Math.abs(pb[axisB] - meet[axisB]);
        var after = new ArrayList<double[]>(List.of(pa, meet));
        offset(after, meet, outB, legB, sub(pb, plus(meet, scale(outB, legB))), eb.tail(), false, r);
        after.add(pb);
        var turn = meet.clone();
        turn[third] = pb[third];
        var before = new ArrayList<double[]>(List.of(pa));
        offset(before, pa, inA, legA, sub(turn, plus(pa, scale(inA, legA))), ea.tail(), true, r);
        before.add(turn);
        before.add(pb);
        // Turning at the block's centre, an offset on each leg.
        var centre = new double[3];
        centre[axisA] = .5;
        centre[axisB] = .5;
        centre[third] = (pa[third] + pb[third]) / 2;
        var middle = new ArrayList<double[]>(List.of(pa));
        offset(middle, pa, inA, .5, sub(centre, plus(pa, scale(inA, .5))), ea.tail(), true, r);
        middle.add(centre);
        offset(middle, centre, outB, .5, sub(pb, plus(centre, scale(outB, .5))), eb.tail(), false, r);
        middle.add(pb);
        var exitOffset = fitted(after, ea, eb, od);
        var entryOffset = fitted(before, ea, eb, od);
        var best = entryOffset.bend() > exitOffset.bend() + EPS ? entryOffset : exitOffset;
        if (best.bend() < od) {
            var splitOffset = fitted(middle, ea, eb, od);
            if (splitOffset.bend() > best.bend() + EPS) best = splitOffset;
        }
        if (best.bend() >= 1.05 * r) {
            line(m, best, a, b, od, sides);
            return;
        }
        // The direct offset between the two face-normal legs may still fit tangent bends.
        var first = pa.clone();
        first[axisA] = inside(pb[axisA], a, ea.tail(), r);
        var second = pb.clone();
        second[axisB] = inside(pa[axisB], b, eb.tail(), r);
        var direct = fitted(List.of(pa, first, second, pb), ea, eb, od);
        line(m, direct, a, b, od, sides);
    }

    /** {@code at} along face {@code face}'s axis, kept a ball's radius (a tenth over {@code r}) inside the block, and {@code tail} more from that face. */
    private static double inside(double at, int face, double tail, double r) {
        double ball = 1.1 * r, near = face & 1;
        double low = near == 0 ? tail + ball : ball, high = near == 0 ? 1 - ball : 1 - tail - ball;
        return low > high ? .5 : Math.max(low, Math.min(high, at));
    }

    /**
     * Adds an offset by {@code shift} (square to {@code along}) on a leg of {@code length} from {@code start}: two bends, at
     * 45° where the leg is twice the shift, steeper where it is shorter, the rest of the leg shared between its ends as
     * their bends need it. The face end (the leg's start where {@code faceFirst}, else its end) keeps its fittings'
     * {@code tail} and a ball corner's radius (a tenth over {@code r}) clear.
     */
    private static void offset(List<double[]> path, double[] start, double[] along, double length, double[] shift, double tail, boolean faceFirst, double r) {
        double size = Math.sqrt(dot(shift, shift));
        if (size < EPS) return;
        double clear = tail + 1.1 * r, slant = Math.min(size, Math.max(EPS, (length - clear) / 2));
        double half = size / (Math.sqrt(size * size + slant * slant) + slant); // tan of half each bend
        double free = Math.max(0, length - clear - slant), atFace = half, atTurn = half + 1; // the turn's own bend: tan 45° = 1
        double first = faceFirst ? clear + free * atFace / (atFace + atTurn) : free * atTurn / (atFace + atTurn);
        path.add(plus(start, scale(along, first)));
        path.add(plus(plus(start, scale(along, first + slant)), shift));
    }

    /**
     * A transition's centre line from face to face: its corners, its legs' directions and lengths, the tangent of half
     * each corner's turn (a bend of radius R takes R tan from each leg beside it), its end fittings shortened to fit, and
     * the one bend radius all its corners take: 1.5 OD, less where the legs between corners are short.
     */
    record Fitted(List<double[]> points, double[][] dirs, double[] lengths, double[] tans, End ea, End eb, double bend) {
    }

    static Fitted fitted(List<double[]> path, End ea, End eb, double od) {
        return fitted(path, ea, eb, od, Double.MAX_VALUE);
    }

    /** As {@link #fitted(List, End, End, double)}, with bends of radius {@code most} at most. */
    static Fitted fitted(List<double[]> path, End ea, End eb, double od, double most) {
        var points = new ArrayList<>(path);
        // A stop on a straight, or on the stop before it, is no corner.
        for (int k = points.size() - 2; k >= 1; k--) {
            var before = sub(points.get(k), points.get(k - 1));
            var after = sub(points.get(k + 1), points.get(k));
            var c = cross(before, after);
            if (dot(after, after) < EPS || dot(before, before) < EPS || dot(c, c) < EPS * dot(before, before) * dot(after, after)) points.remove(k);
        }
        int legs = points.size() - 1;
        double r = od / 2;
        var dirs = new double[legs][];
        var lengths = new double[legs];
        for (int k = 0; k < legs; k++) {
            var d = sub(points.get(k + 1), points.get(k));
            lengths[k] = Math.sqrt(dot(d, d));
            dirs[k] = scale(d, 1 / lengths[k]);
        }
        var tans = new double[legs + 1];
        for (int k = 1; k < legs; k++) {
            var c = cross(dirs[k - 1], dirs[k]);
            tans[k] = Math.sqrt(dot(c, c)) / (1 + dot(dirs[k - 1], dirs[k]));
        }
        ea = fit(ea, Math.max(0, lengths[0] - 1.05 * r * tans[1]));
        eb = fit(eb, Math.max(0, lengths[legs - 1] - 1.05 * r * tans[legs - 1]));
        double bend = Math.min(1.5 * od, most);
        for (int k = 0; k < legs; k++) {
            double need = tans[k] + tans[k + 1], room = lengths[k] - (k == 0 ? ea.tail() : 0) - (k == legs - 1 ? eb.tail() : 0);
            if (need > 0) bend = Math.min(bend, room / need);
        }
        return new Fitted(points, dirs, lengths, tans, ea, eb, Math.max(0, bend));
    }

    /**
     * A pipe along a fitted centre line from face {@code a}'s point to face {@code b}'s. The facets are carried round each
     * bend, so every straight meets its bends vertex to vertex, and bends in one plane, or in planes square to the faces,
     * leave the facets at each face where a centred pipe or a lane has them. Where not even a bend of about one radius
     * fits, the corners are balls.
     */
    static void line(Mesh m, Fitted line, int a, int b, double od, int sides) {
        line(m,line,a,b,od,sides,true);
    }

    private static void line(Mesh m, Fitted line, int a, int b, double od, int sides,boolean bounded) {
        double[] axisA = step(a), axisB = step(b);
        var points = line.points();
        double[][] dirs = line.dirs();
        double[] lengths = line.lengths();
        int legs = lengths.length;
        double r = od / 2, bend = line.bend();
        var originA = sub(points.getFirst(), scale(axisA, .5));
        var originB = sub(points.getLast(), scale(axisB, .5));
        var refA = square(ref(a), axisA);
        var refB = square(ref(b), axisB);
        if (bend < 1.05 * r) {
            // Ball corners, closed straights between them, as an elbow without room for its bend.
            for (int k = 1; k < legs; k++) {
                var p = points.get(k);
                double wall = Math.min(Math.min(Math.min(p[0], 1 - p[0]), Math.min(p[1], 1 - p[1])), Math.min(p[2], 1 - p[2]));
                m.sphere(p, Math.min(bounded?wall:Double.POSITIVE_INFINITY, r / DeterministicMath.cos(Math.PI / sides)), sides, Material.PIPE);
            }
            arm(m, new Frame(originA, axisA, refA), .5 - lengths[0], od, line.ea(), sides, true);
            for (int k = 1; k < legs - 1; k++) {
                var f = new Frame(points.get(k), dirs[k], perpendicular(dirs[k]));
                m.annulus(f, 0, r, 0, sides, -1, Material.PIPE);
                m.prism(f, r, 0, lengths[k], sides, Material.PIPE);
                m.annulus(f, 0, r, lengths[k], sides, 1, Material.PIPE);
            }
            arm(m, new Frame(originB, axisB, refB), .5 - lengths[legs - 1], od, line.eb(), sides, true);
            return;
        }
        var bends = new double[legs + 1];
        Arrays.fill(bends, bend);
        line(m, line, a, b, od, sides, axisA, axisB, Material.PIPE, bends, 0);
    }

    /** The largest turn of one piece of an equipment tube's bend, rad: a wide line's bend keeps to six pieces a quarter turn. */
    private static final double TUBE_STEP = Math.PI / 12;

    /**
     * A bend radius for each corner of a fitted path (index as {@link Fitted#tans}): 1.5 OD, less where a leg beside it is
     * short, the two corners of a leg sharing it as their turns need. One of 1.05 radii at least, the tightest a torus takes.
     */
    private static double[] bends(Fitted line, double od) {
        double[] tans = line.tans(), out = new double[tans.length];
        Arrays.fill(out, 1.5 * od);
        for (int k = 0; k < line.lengths().length; k++) {
            double need = tans[k] + tans[k + 1];
            if (need <= 0) continue;
            double most = line.lengths()[k] / need;
            for (int c = k; c <= k + 1; c++) out[c] = Math.max(.525 * od, Math.min(out[c], most));
        }
        return out;
    }

    /** The line with the bend radii {@code bends} at its corners, its pieces of a turn {@code step} at most, or by length alone where 0. */
    private static void line(Mesh m, Fitted line, int a, int b, double od, int sides, double[] axisA, double[] axisB, Material material,
            double[] bends, double step) {
        var points = line.points();
        double[][] dirs = line.dirs();
        double[] lengths = line.lengths(), tans = line.tans();
        int legs = lengths.length;
        double r = od / 2;
        var originA = sub(points.getFirst(), scale(axisA, .5));
        var originB = sub(points.getLast(), scale(axisB, .5));
        double[] facets = square(ref(a), axisA);
        arm(m, new Frame(originA, axisA, facets), .5 - lengths[0] + bends[1] * tans[1], od, line.ea(), sides, false, material);
        for (int k = 1; k < legs; k++) {
            double bend = bends[k];
            double[] u = dirs[k - 1], w = dirs[k];
            var inward = unit(sub(w, scale(u, dot(w, u))));
            var radial = neg(inward);
            var axis = cross(u, inward);
            var centre = plus(sub(points.get(k), scale(u, bend * tans[k])), scale(inward, bend));
            var c = cross(u, w);
            double turn = DeterministicMath.atan2(Math.sqrt(dot(c, c)), dot(u, w));
            double phase = DeterministicMath.atan2(dot(facets, axis), dot(facets, radial));
            int pieces = (int) Math.ceil(turn * bend / .08);
            if (step > 0) pieces = Math.min(pieces, (int) Math.ceil(turn / step - EPS));
            m.torus(new Frame(centre, axis, radial), bend, r, 0, turn, Math.max(3, pieces), sides, phase, material);
            // The facet reference carried round the bend: at the same angle from the outward radial at its end.
            var out = plus(scale(radial, DeterministicMath.cos(turn)), scale(u, DeterministicMath.sin(turn)));
            facets = plus(scale(out, DeterministicMath.cos(phase)), scale(axis, DeterministicMath.sin(phase)));
            double from = bend * tans[k], to = lengths[k] - bends[k + 1] * tans[k + 1];
            if (k < legs - 1 && to > from + EPS) m.prism(new Frame(points.get(k), w, facets), r, from, to, sides, material);
        }
        arm(m, new Frame(originB, axisB, facets), .5 - lengths[legs - 1] + bends[legs - 1] * tans[legs - 1], od, line.eb(), sides, false, material);
    }

    private static double[] square(double[] reference, double[] axis) {
        return unit(sub(reference, scale(axis, dot(reference, axis))));
    }

    /** A unit vector square to {@code d}. */
    private static double[] perpendicular(double[] d) {
        return unit(cross(d, Math.abs(d[0]) < .9 ? new double[]{1, 0, 0} : new double[]{0, 1, 0}));
    }

    /** True where the key draws a transition pipe: a pipe of at most two joints, one of them off its face's centre. */
    public static boolean transition(Key key) {
        if (key.kind() != Kind.PIPE || Integer.bitCount(key.connections()) > 2) return false;
        for (int i = 0; i < 6; i++) if (key.connected(i) && !key.centred(i)) return true;
        return false;
    }

    // ---- Pipeline devices ------------------------------------------------------------------------------------------

    /** The size of the line through an in-line device: the larger pipe met on its axis, else its own size (at least a 3" stub). */
    private static double line(Key key) {
        int a = key.facing() & ~1;
        double od = Math.max(key.face(a), key.face(a ^ 1)) > 0 ? PipeSizes.outsideOf(Math.max(key.face(a), key.face(a ^ 1)))
                : Math.max(NOZZLE, PipeSizes.outsideOf(key.outside()));
        return od;
    }

    /**
     * An in-line device's two nozzles, flanged at the face, at the size of the line met at each (or the device's line
     * size); each closes its start inside the body.
     */
    private static void lineNozzles(Mesh m, Key key, double from, double od) {
        int a = key.facing() & ~1;
        for (int i : new int[]{a, a ^ 1}) {
            double size = key.face(i) > 0 ? PipeSizes.outsideOf(key.face(i)) : od;
            // Flanged where the joint is (a blind flange where nothing meets it); welded to the line where it is not.
            var end = key.connected(i) && !key.flanged(i) ? new End(size, false, 0, 0, true) : End.flanged(size, key.connected(i));
            arm(m, i, from, size, end, ref(i), PipeSizes.sides(size), true);
        }
    }

    /** A boundary device's nozzles: one per connected face with a line met, from inside the body at {@code from[face]}. */
    private static void faceNozzles(Mesh m, Key key, double[] from) {
        for (int i = 0; i < 6; i++) {
            if (!key.connected(i) || key.face(i) == 0) continue;
            double size = PipeSizes.outsideOf(key.face(i));
            arm(m, i, from[i], size, End.flanged(size, true), ref(i), PipeSizes.sides(size), true);
        }
    }

    /**
     * A globe control valve: a round body, flanged to the line; a bonnet, a yoke with the stem and a diaphragm casing
     * along the actuator's direction (up over a horizontal line, horizontal beside a vertical one).
     */
    private static void valve(Mesh m, Key key) {
        ValveGeometry.pressure(m,key);
    }

    /**
     * A diverter valve's outlets by its inlet face (Direction ordinals: down, up, north, south, west, east): straight
     * through first, then the two side outlets ({@code PhysicalFluidTopology.diverterOutlets}).
     */
    private static final int[][] DIVERTER_OUTLETS = {{1, 2, 5}, {0, 2, 5}, {3, 4, 5}, {2, 5, 4}, {5, 3, 2}, {4, 2, 3}};

    /** The three outlet faces of a diverter valve whose inlet is face {@code inlet}, straight through first. */
    public static int[] diverterOutlets(int inlet) {
        return DIVERTER_OUTLETS[inlet].clone();
    }

    /**
     * The face of a diverter valve's actuator and data socket (owner decision O2): the top, unless its pipes take it (a
     * vertical inlet), else the first face its inlet and outlets leave free, in Direction order.
     */
    public static int diverterSocketFace(int inlet) {
        int used = 1 << inlet;
        for (int o : DIVERTER_OUTLETS[inlet]) used |= 1 << o;
        if ((used & 1 << UP) == 0) return UP;
        for (int f = 0; f < 6; f++) if ((used & 1 << f) == 0) return f;
        throw new IllegalStateException("A diverter valve has a free face");
    }

    /**
     * A diverter valve (batch 2026-11-09-batch-distiller, W6): the pipe through its open pair, a plug body at the junction,
     * and on its free face ({@link #diverterSocketFace}) a stem and an actuator case whose end carries the data socket the
     * cable tool reaches ({@code DataPorts}: the gland stands 0.01 m out of the block face).
     */
    private static void diverter(Mesh m, Key key) {
        diverter(m, key, true);
    }

    /** A diverter valve without its stem and actuator case, which a hand's turn draws apart ({@link #diverterActuator}). */
    public static List<Polygon> diverterBody(Key key, RenderDetail detail) {
        var m = new Mesh(detail);
        diverter(m, key, false);
        return m.cell(0, 0, 0);
    }

    /** A diverter valve's stem and actuator case alone, cell-local: what a turn rotates about {@link #diverterAxis}. */
    public static List<Polygon> diverterActuator(Key key, RenderDetail detail) {
        var m = new Mesh(detail);
        actuator(m, key);
        return m.cell(0, 0, 0);
    }

    /** The axis a diverter valve's plug, stem and actuator turn about, through the block's centre: out of its free face. */
    public static double[] diverterAxis(Key key) {
        return step(diverterSocketFace(key.facing())).clone();
    }

    private static void diverter(Mesh m, Key key, boolean actuator) {
        boolean previousRun = m.run(true);
        pipe(m, key);
        m.run(previousRun);
        double od = PipeSizes.outsideOf(key.outside()), rb = Math.clamp(.62 * od, .04, .3);
        int face = diverterSocketFace(key.facing()), n = Math.max(12, PipeSizes.sides(2 * rb));
        var f = frame(face, ref(face));
        m.prism(f, rb, -.8 * rb, .8 * rb, n, Material.FLANGE);
        m.annulus(f, 0, rb, -.8 * rb, n, -1, Material.FLANGE);
        m.annulus(f, 0, rb, .8 * rb, n, 1, Material.FLANGE);
        if (actuator) actuator(m, key);
    }

    /** A diverter valve's stem and its actuator case, from its seat to the block face. */
    private static void actuator(Mesh m, Key key) {
        double od = PipeSizes.outsideOf(key.outside()), rb = Math.clamp(.62 * od, .04, .3);
        int face = diverterSocketFace(key.facing());
        var f = frame(face, ref(face));
        double seat = Math.min(.36, .8 * rb + .12), top = .5;
        m.cylinder(f, .018, .8 * rb, seat, 8, Material.FLANGE);
        // The actuator case: square across its axis, from its seat to the block face.
        var s = step(face);
        double half = .085;
        var lo = new double[3];
        var hi = new double[3];
        for (int a = 0; a < 3; a++) {
            if (s[a] != 0) {
                double p0 = .5 + s[a] * seat, p1 = .5 + s[a] * top;
                lo[a] = Math.min(p0, p1);
                hi[a] = Math.max(p0, p1);
            } else {
                lo[a] = .5 - half;
                hi[a] = .5 + half;
            }
        }
        m.box(lo, hi, ALL_FACES, Material.MACHINE);
    }

    /** The face-to-face length of a cast basket strainer, m (a fit to the Eaton Model 72 table: 268 mm at 2", 499 mm at 6"). */
    private static double strainerLength(double od) { return 2.5 * od + .115; }

    /**
     * Whether a basket strainer on a line of drawn outside diameter {@code outside} (a cell key's code) bolts to short
     * spools whose arms weld to the line at the block faces: where its face-to-face length with the spools' flanges fits
     * the block with at least three quarters of the real length, to 0.25 m (owner 2026-12-01, review item F6:
     * "Yes, one joint"). Larger strainers' body flanges are the block faces' joints. Either way one bolted joint a side.
     */
    public static boolean strainerSpools(int outside) {
        double od = PipeSizes.outsideOf(outside), t = PipeSizes.flangeThickness(od), real = strainerLength(od);
        return Math.min(real, 1 - 2 * (3 * t + PipeSizes.hub(od) + .02)) >= .75 * real;
    }

    /**
     * Whether the filter on a line of outside diameter {@code od} is drawn as a fabricated tee strainer: where a basket
     * strainer's full pot (2.2 OD across, its head 1.06 times that, 0.2 OD clear of the flange's back) no longer fits
     * between flanges at the block faces, from about 0.35 m (owner 2026-12-01, review item F3: "Tee strainer").
     */
    private static boolean teeStrainer(double od) {
        return 1.1 * od * 1.06 > .5 - PipeSizes.flangeThickness(od) - .2 * od;
    }

    /**
     * The in-line filter: a cast basket strainer (batch 2026-12-01-equipment-visual-refinements; owner, with a photo of a
     * blue basket strainer on a horizontal line: "make it something like this", two crops of its nozzles, then "you have
     * to understand how it flows inside first, then redo the design"; reviewed against the Eaton Model 72 section).
     *
     * <p>Inside, the inlet feeds a chamber over the basket, whose rim sits on a seat about the line's axis; the flow drops
     * into the basket, leaves through its screen into the annulus and the outer chamber round and under it, and rises to
     * the outlet through a pocket of the body under the outlet's neck. Outside that reads as: both necks level and coaxial
     * with the line, as the line's own diameter; under the inlet a fillet into the pot, down to 1.05 OD under the axis;
     * under the outlet the rising passage's web, as narrow as the neck and down to 1.85 OD, meeting the pot wall upright
     * (each a quarter ellipse, {@link #webbedNeck}); the pot 2.2 OD across, its head (the inlet chamber) a little wider,
     * under a bolted cover wide enough to lift the basket out, with a domed middle and a vent plug; its bottom 3.6 OD under
     * the axis (0.5 m + 2.2 OD at most), chamfered to a drain plug.
     *
     * <p>Face to face {@link #strainerLength}; the body's flanges bolt to short spools with slip-on flanges whose pipes
     * weld to the line at the block faces ({@link #strainerSpools}), or, where a line has no room for them (from about
     * 0.27 m), are the block faces' joints: one bolted joint a side. A neighbour of another size keeps the spools, whose
     * arms take its size.
     * Beside a vertical line the pot stands to the north. The pot and its cover may stand past the block.
     *
     * <p>From about 0.35 m ({@link #teeStrainer}) a basket strainer would not fit one block, and the filter is a
     * fabricated tee strainer ({@link #teeBody}): the basket goes in through an equal tee's branch.
     */
    private static void strainer(Mesh m, Key key) {
        double od=PipeSizes.outsideOf(key.outside()),t=PipeSizes.flangeThickness(od),hub=PipeSizes.hub(od),rf=PipeSizes.lineFlange(od)/2;
        int a=key.facing()&~1;
        boolean low=m.detail()==RenderDetail.LOW;
        double[] run=step(key.facing()),drop=axis(key.facing())==1?step(NORTH):step(DOWN),up={-drop[0],-drop[1],-drop[2]};
        var f=new Frame(CENTRE,run,drop);var w=unit(cross(run,drop));
        // The spools' own flanges are slip-on (no hub). A neighbour of another size meets the device's own arm, which
        // takes its size, so the spools stay (the body flanges at the face would need the neighbour's size).
        double real=strainerLength(od),room=3*t+hub+.02,fit=Math.min(real,1-2*room);
        boolean evenFaces=(key.face(a)==0||key.face(a)==key.outside())&&(key.face(a^1)==0||key.face(a^1)==key.outside());
        boolean spools=strainerSpools(key.outside())||!evenFaces;
        double end=spools?fit/2:.5,inletWeb=1.05*od,outletWeb=1.85*od;
        double rp=Math.min(1.1*od,(end-t-.2*od)/1.06),rh=1.06*rp,top=Math.max(.95*od,rf+.015),depth=Math.min(3.6*od,.5+2.2*od);
        boolean tee=teeStrainer(od);
        // The neck is 1.1 OD across, inside the pot's wall; where spools leave a short body (a neighbour of another size)
        // the pot is narrower, and the neck narrows with it.
        double neck=Math.min(.55*od,.9*rp);
        // The flanges match the line's (its sides); the cast necks and the pot are rounder, in multiples of four sides.
        int nf=PipeSizes.sides(od),n=(Math.max(12,PipeSizes.sides(1.2*od))+3)/4*4,np=(Math.max(16,PipeSizes.sides(2*rh))+3)/4*4;
        for(int s:new int[]{-1,1}) {
            castFlange(m,f,s,end,t,rf,nf,spools||key.connected(s>0?key.facing():key.facing()^1));
            if(!spools)m.flangeBolts(f,od,.55*od,rf,s*(end-t),-s,Material.BOLT);
            // The neck from the flange's back to the pot, its fillet (upstream) or its rising passage's web (downstream).
            double back=end-t;
            if(!tee&&back>rp+EPS)webbedNeck(m,run,up,w,s,back,rp,neck,s<0?inletWeb:outletWeb,low,n,Material.STRAINER_BODY);
            if(spools) {
                // The spool's slip-on flange on the body's, a stud through both (one prism a bolt, its ends the two nuts),
                // then the arm to the block face's flange.
                double z0=s*end,z1=s*(end+t),seam=s*(end+PipeSizes.FLANGE_SEAM/2);
                m.prism(f,rf,Math.min(z0,seam),Math.max(z0,seam),nf,Material.OPENING);
                m.prism(f,rf,Math.min(seam,z1),Math.max(seam,z1),nf,Material.FLANGE);
                m.annulus(f,0,rf,z1,nf,s,Material.FLANGE);
                if(!low)studs(m,f,od,od/2,rf,nf,s*(end-t),s*(end+t));
            }
        }
        if(spools)lineNozzles(m,key,end+t,od);
        if(tee) {
            teeBody(m,f,run,up,w,od,t,rf,end-t,nf,axis(key.facing())!=1,low);
            return;
        }
        // The pot: its head, the inlet chamber, a little wider; its shoulder to the body, the basket's chamber (the maker's
        // plate on it, towards a viewer beside the line); the chamfered bottom and the drain plug.
        var pot=new Frame(CENTRE,up,run);
        double chamfer=.25*od,rb=.72*rp,head=-.6*od,shoulder=-.9*od;
        m.prism(pot,rh,head,top,np,Material.STRAINER_BODY);
        m.frustum(pot,rp,rh,shoulder,head,np,Material.STRAINER_BODY);
        m.band(pot,rp,rp,-depth,shoulder,np,Material.STRAINER_POT);
        m.frustum(pot,rb,rp,-depth-chamfer,-depth,np,Material.STRAINER_BODY);
        m.annulus(pot,0,rb,-depth-chamfer,np,-1,Material.STRAINER_BODY);
        double plug=Math.max(.012,.12*od);
        m.cylinder(pot,plug,-depth-chamfer-.6*plug,-depth-chamfer,6,Material.BOLT);
        // The cover: the pot's flange (its top a ledge round the plate), the gasket's line, the plate, its domed middle
        // with the vent plug; the studs' nuts as a cover's ({@link Mesh#bolts}: relief faces where they are small).
        double tf=Math.max(.02,.12*od),rc=rh+Math.max(.03,.2*od),plate=.97*rc,gasket=.006,dome=Math.max(.012,.18*od),lid=top+2*tf+gasket;
        m.annulus(pot,0,rc,top,np,-1,Material.STRAINER_BODY);
        m.prism(pot,rc,top,top+tf,np,Material.STRAINER_BODY);
        m.annulus(pot,0,rc,top+tf,np,1,Material.STRAINER_BODY);
        m.prism(pot,plate,top+tf,top+tf+gasket,np,Material.OPENING);
        m.prism(pot,plate,top+tf+gasket,lid,np,Material.STRAINER_BODY);
        m.annulus(pot,0,plate,lid,np,1,Material.STRAINER_BODY);
        m.frustum(pot,.62*rc,.3*rc,lid,lid+dome,np,Material.STRAINER_BODY);
        m.disc(pot,.3*rc,lid+dome,np,1,Material.STRAINER_COVER);
        m.bolts(pot,od,.62*rc,plate,lid,1,8,Material.BOLT);
    }

    /**
     * A fabricated tee strainer's body between its run flanges' backs at {@code back} either side of the middle: the run
     * as the line's own pipe; an equal branch (the line's diameter) standing up from it to its flange, whose face is
     * 1.2 OD over the axis, under a bolted blind flange, the cover through which the basket comes out, with a lifting eye
     * and a vent plug; a drain under the run; and beside a horizontal line the davit that lifts the cover (a post at the
     * cover's rim, behind the line, its arm bent over to the eye; the proportions from memory of fabricated tee strainers'
     * drawings, not read). Beside a vertical line the branch stands to the north, without a davit. The branch meets the
     * run along a saddle inside the run's wall: the run is drawn round the line's circle (its facets touching it), the
     * branch's foot 0.9 of the way down to that circle, so no edge of it shows.
     */
    private static void teeBody(Mesh m, Frame f, double[] run, double[] up, double[] w, double od, double t, double rf, double back, int nf, boolean davit, boolean low) {
        double r=od/2,hf=1.2*od,cover=1.5*t,seam=PipeSizes.FLANGE_SEAM/2,lid=hf+cover;
        int n=m.detail().sides(Math.max(16,PipeSizes.sides(od)));
        // The run, its facets touching the line's circle.
        m.prism(f,r/DeterministicMath.cos(Math.PI/n),-back,back,n,Material.STRAINER_BODY);
        // The branch: vertical facets from the saddle to the flange's back, each its own texture's least values onwards.
        var branch=new Frame(CENTRE,up,run);
        double foot=.9*r,top=hf-t,span=Math.max(Material.STRAINER_BODY.period(),top+.001);
        int nb=n;
        for(int i=0;i<nb;i++) {
            double a0=2*Math.PI*i/nb,a1=2*Math.PI*(i+1)/nb;
            double z0=foot*Math.abs(DeterministicMath.cos(a0)),z1=foot*Math.abs(DeterministicMath.cos(a1));
            var p=new double[][]{branch.at(a0,r,z0),branch.at(a1,r,z1),branch.at(a1,r,top),branch.at(a0,r,top)};
            double[] n0=sub(branch.at(a0,1,0),CENTRE),n1=sub(branch.at(a1,1,0),CENTRE);
            var uv=new double[][]{{0,z0/span},{r*(a1-a0)/Material.STRAINER_BODY.period(),z1/span},{r*(a1-a0)/Material.STRAINER_BODY.period(),top/span}};
            m.imported(p,new double[][]{p[0],p[1],p[2]},uv,new double[][]{n0,n1,n1},Material.STRAINER_BODY);
        }
        // The branch's flange, the gasket's line and the blind flange over it, studs through both.
        m.annulus(branch,0,rf,top,nf,-1,Material.STRAINER_BODY);
        m.prism(branch,rf,top,hf-seam,nf,Material.STRAINER_BODY);
        m.prism(branch,rf,hf-seam,hf+seam,nf,Material.OPENING);
        m.prism(branch,rf,hf+seam,lid,nf,Material.STRAINER_BODY);
        m.annulus(branch,0,rf,lid,nf,1,Material.STRAINER_BODY);
        if(!low)studs(m,branch,od,r,rf,nf,top,lid);
        // The vent plug on the cover and the drain plug under the run.
        double plug=Math.max(.012,.03*od);
        m.cylinder(new Frame(plus(CENTRE,scale(run,.55*rf)),up,run),plug,lid,lid+.015+.02*od,6,Material.BOLT);
        var drain=new Frame(CENTRE,scale(up,-1),run);
        double boss=Math.max(.015,.04*od);
        m.cylinder(drain,boss,.97*r,r+.03+.04*od,8,Material.STRAINER_BODY);
        m.cylinder(drain,1.2*boss,r+.03+.04*od,r+.05+.06*od,6,Material.BOLT);
        // The lifting eye, a plate on the cover's middle.
        double eye=.05+.05*od,lug=.06+.1*od;
        box(m,run,w,up,-lug/2,lug/2,-.01,.01,lid,lid+eye,Material.STRAINER_BODY);
        if(!davit||low)return;
        // The davit behind the line: a post beside the cover's rim on two brackets from the branch, bent over in an arm
        // whose hook hangs over the eye.
        double post=Math.max(.02,.035*od),reach=rf+post+.03,bend=Math.max(.06,.15*od),foot0=top-.5*od,head=lid+.55*od;
        double[] behind=scale(w,-1);
        m.cylinder(new Frame(plus(CENTRE,scale(behind,reach)),up,run),post,foot0,head,8,Material.STRAINER_BODY);
        double bracket=.04+.04*od,wall=r*DeterministicMath.cos(Math.PI/nb)-.01;
        for(double z:new double[]{foot0+.04*od,top-.06*od-bracket})
            box(m,run,w,up,-.0125,.0125,-reach,-wall,z,z+bracket,Material.STRAINER_BODY);
        var turn=plus(CENTRE,plus(scale(behind,reach-bend),scale(up,head)));
        m.torus(new Frame(turn,scale(run,-1),behind),bend,post,0,Math.PI/2,3,8,Material.STRAINER_BODY);
        m.cylinder(new Frame(plus(turn,scale(up,bend)),w,up),post,0,reach-bend,8,Material.STRAINER_BODY);
        double rod=Math.max(.006,.012*od);
        m.cylinder(new Frame(plus(CENTRE,scale(up,head+bend)),scale(up,-1),run),rod,0,head+bend-lid-eye,6,Material.BOLT);
    }

    /** An axis-aligned box spanning {@code [a0, a1]} along {@code run}, {@code [b0, b1]} along {@code w}, {@code [c0, c1]} along {@code up}, from the middle. */
    private static void box(Mesh m, double[] run, double[] w, double[] up, double a0, double a1, double b0, double b1, double c0, double c1, Material material) {
        double[] lo={Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY},hi={Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};
        for(double a:new double[]{a0,a1})for(double b:new double[]{b0,b1})for(double c:new double[]{c0,c1}) {
            var p=plus(CENTRE,plus(scale(run,a),plus(scale(w,b),scale(up,c))));
            for(int k=0;k<3;k++){lo[k]=Math.min(lo[k],p[k]);hi[k]=Math.max(hi[k],p[k]);}
        }
        m.box(lo,hi,ALL_FACES,material);
    }

    /**
     * A strainer's neck on side {@code s} (+1 downstream), from {@code back} (its flange's back) to the pot's wall at
     * {@code wall} (distances from the middle), and on inside the wall until all of it is in the pot: level and round
     * above the axis (radius {@code r}); under it a half ellipse as wide as the neck whose depth goes from r at the flange
     * to {@code web} at the wall along a quarter ellipse, r + (web - r)(1 - sqrt(1 - q^2)) a fraction q of the way: a
     * fillet that steepens into the wall and meets it upright. The upper half's facets are planar quads; the lower half's,
     * whose rings change shape, are triangles; smooth shaded from the rings' normals.
     */
    private static void webbedNeck(Mesh m, double[] run, double[] up, double[] w, int s, double back, double wall, double r, double web, boolean low, int n, Material material) {
        double[] q = low ? new double[]{0, .7, 1} : new double[]{0, .45, .7, .85, .95, 1};
        int rings = q.length + 1;
        var x = new double[rings];
        var depth = new double[rings];
        for (int k = 0; k < q.length; k++) {
            x[k] = back + (wall - back) * q[k];
            depth[k] = r + (web - r) * (1 - Math.sqrt(Math.max(0, 1 - q[k] * q[k])));
        }
        // The last ring stands inside the wall: every point of it within the pot's circle.
        x[rings - 1] = Math.min(wall, .97 * Math.sqrt(Math.max(0, wall * wall - r * r)));
        depth[rings - 1] = web;
        var point = new double[rings][n + 1][];
        for (int k = 0; k < rings; k++)
            for (int i = 0; i <= n; i++) {
                double angle = 2 * Math.PI * i / n, c = DeterministicMath.cos(angle), sn = DeterministicMath.sin(angle);
                point[k][i] = plus(CENTRE, plus(scale(run, s * x[k]), plus(scale(w, r * sn), scale(up, c >= 0 ? r * c : depth[k] * c))));
            }
        var normal = new double[rings][n + 1][];
        for (int k = 0; k < rings; k++) {
            int a = Math.max(0, k - 1), b = Math.min(rings - 1, k + 1);
            for (int i = 0; i <= n; i++) {
                int i0 = i == 0 ? n - 1 : i - 1, i1 = i == n ? 1 : i + 1;
                double angle = 2 * Math.PI * i / n;
                double[] outward = plus(scale(up, DeterministicMath.cos(angle)), scale(w, DeterministicMath.sin(angle)));
                var nrm = unit(cross(sub(point[k][i1], point[k][i0]), sub(point[b][i], point[a][i])));
                if (nrm[0] * outward[0] + nrm[1] * outward[1] + nrm[2] * outward[2] < 0) nrm = scale(nrm, -1);
                normal[k][i] = nrm;
            }
        }
        for (int k = 0; k + 1 < rings; k++)
            for (int i = 0; i < n; i++) {
                double mid = 2 * Math.PI * (i + .5) / n;
                boolean upper = DeterministicMath.cos(2 * Math.PI * i / n) >= -1e-9 && DeterministicMath.cos(2 * Math.PI * (i + 1) / n) >= -1e-9;
                double[] outward = plus(scale(up, DeterministicMath.cos(mid)), scale(w, DeterministicMath.sin(mid)));
                int[][] faces = upper ? new int[][]{{k, i, k, i + 1, k + 1, i + 1, k + 1, i}}
                        : new int[][]{{k, i, k, i + 1, k + 1, i + 1}, {k, i, k + 1, i + 1, k + 1, i}};
                for (var face : faces) {
                    int corners = face.length / 2;
                    var p = new double[corners][];
                    var nn = new double[corners][];
                    for (int j = 0; j < corners; j++) {
                        p[j] = point[face[2 * j]][face[2 * j + 1]];
                        nn[j] = normal[face[2 * j]][face[2 * j + 1]];
                    }
                    double[] across = cross(sub(p[1], p[0]), sub(p[corners - 1], p[0]));
                    if (across[0] * outward[0] + across[1] * outward[1] + across[2] * outward[2] < 0) {
                        for (int j = 0; j < corners / 2; j++) {
                            var tp = p[j]; p[j] = p[corners - 1 - j]; p[corners - 1 - j] = tp;
                            var tn = nn[j]; nn[j] = nn[corners - 1 - j]; nn[corners - 1 - j] = tn;
                        }
                    }
                    // The tiled sprite laid on by position, each facet's texture coordinates moved back by their least
                    // values: no facet (all under 1 m) then crosses a tile's edge, whose cut would leave slivers.
                    var u = new double[corners];
                    var v = new double[corners];
                    double u0 = Double.POSITIVE_INFINITY, v0 = Double.POSITIVE_INFINITY;
                    for (int j = 0; j < corners; j++) {
                        double along = Math.abs((p[j][0] - CENTRE[0]) * run[0] + (p[j][1] - CENTRE[1]) * run[1] + (p[j][2] - CENTRE[2]) * run[2]);
                        double side = (p[j][0] - CENTRE[0]) * w[0] + (p[j][1] - CENTRE[1]) * w[1] + (p[j][2] - CENTRE[2]) * w[2];
                        double height = (p[j][0] - CENTRE[0]) * up[0] + (p[j][1] - CENTRE[1]) * up[1] + (p[j][2] - CENTRE[2]) * up[2];
                        u[j] = (side + height) / material.period();
                        v[j] = along / material.period();
                        u0 = Math.min(u0, u[j]);
                        v0 = Math.min(v0, v[j]);
                    }
                    var uv = new double[3][];
                    for (int j = 0; j < 3; j++) uv[j] = new double[]{u[j] - u0, v[j] - v0};
                    m.imported(p, new double[][]{p[0], p[1], p[2]}, uv, new double[][]{nn[0], nn[1], nn[2]}, material);
                }
            }
    }

    /**
     * A cast flange of the strainer's body on side {@code s} (+1 downstream), its face at {@code end} from the middle:
     * {@code t} thick, radius {@code rf}, {@code n} sides as the line's flanges; its back a whole disc (the neck covers its
     * middle); the joint's seam where another flange meets it (a spool's, or a line's at the block face).
     */
    private static void castFlange(Mesh m, Frame f, int s, double end, double t, double rf, int n, boolean seam) {
        double back=s*(end-t),face=s*end,joint=seam?s*(end-PipeSizes.FLANGE_SEAM/2):face;
        m.annulus(f,0,rf,back,n,-s,Material.STRAINER_BODY);
        m.prism(f,rf,Math.min(back,joint),Math.max(back,joint),n,Material.STRAINER_BODY);
        if(seam)m.prism(f,rf,Math.min(joint,face),Math.max(joint,face),n,Material.OPENING);
        m.annulus(f,0,rf,face,n,s,Material.STRAINER_BODY);
    }

    /**
     * The studs of a flanged joint between {@code z0} and {@code z1} (two plates), one hexagonal prism a bolt standing a
     * nut's height out of each plate's back: half the facets of two nuts, seen the same from the side. The studs stand
     * at the plates' corners ({@code sides} of them), where a polygon's rim is widest, so no stud shows through the rim
     * between the plates.
     */
    private static void studs(Mesh m, Frame f, double od, double inner, double outer, int sides, double z0, double z1) {
        double d=PipeSizes.boltDiameter(od),across=Math.max(1.6*d,MIN_NUT),r=across/Math.sqrt(3),height=Math.max(1.2*d,MIN_NUT),circle=(inner+outer)/2;
        if(outer-inner<across)return;
        int count=PipeSizes.drawnBolts(od);
        // On a corner when the count divides the sides; otherwise the circle comes in to the rim's inscribed circle.
        if(sides%count!=0)circle=Math.min(circle,outer*DeterministicMath.cos(Math.PI/sides)-r);
        double lo=Math.min(z0,z1)-height,hi=Math.max(z0,z1)+height;
        for(int k=0;k<count;k++) {
            var at=f.at(2*Math.PI*k/count,circle,0);
            m.cylinder(new Frame(at,f.axis(),f.ref()),r,lo,hi,6,Material.BOLT);
        }
    }

    /** A small vertical tank on four legs, with dished heads, and a flanged nozzle to each line met. */
    private static void tank(Mesh m, Key key) {
        double radius = .38, bottom = .22, top = .78, depth = .12;
        int n = 24;
        var up = Frame.of(new double[]{.5, 0, .5}, 1, 1);
        m.prism(up, radius, bottom, top, n, Material.SHELL);
        // Dished heads as three bands of a 2:1 ellipse squashed to the head depth.
        double[][] head = {{1, 0}, {.85, .55}, {.5, .87}, {0, 1}};
        for (int k = 0; k + 1 < head.length; k++)
            for (int s = -1; s <= 1; s += 2) {
                double base = s > 0 ? top : bottom;
                m.frustum(up, radius * head[k][0], radius * head[k + 1][0], base + s * depth * head[k][1], base + s * depth * head[k + 1][1], n, Material.HEAD);
            }
        for (int corner = 0; corner < 4; corner++) {
            double angle = Math.PI / 4 + corner * Math.PI / 2, x = .5 + .3 * DeterministicMath.cos(angle), z = .5 + .3 * DeterministicMath.sin(angle);
            m.box(new double[]{x - .03, 0, z - .03}, new double[]{x + .03, bottom + .04, z + .03}, ALL_FACES & ~8, Material.STEELWORK);
        }
        double side = radius * DeterministicMath.cos(Math.PI / n) - .02, end = top - .5 + depth - .02;
        faceNozzles(m, key, new double[]{end, end, side, side, side, side});
    }

    /** Six identical port covers on a bevelled steel housing; no preferred facing or floor. */
    private static void boundary(Mesh m, Key key, Material material) {
        // Fill the device's 14/16-block collision width, with the same bevel proportions on all six sides.
        double radius = 7 / 16.0, shoulder = .36, cover = .33;
        for (int face = 0; face < 6; face++) {
            var f = frame(face, ref(face));
            var square = new ArrayList<double[]>(4);
            for (int[] corner : new int[][]{{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) {
                var p = f.along(radius);
                for (int k = 0; k < 3; k++)
                    p[k] += shoulder * (corner[0] * f.ref()[k] + corner[1] * f.side()[k]);
                square.add(p);
            }
            m.flat(square, step(face), Material.PIPE);
            m.prism(f, cover, radius, radius + .008, 8, Material.FLANGE);
            m.disc(f, cover, radius + .008, 8, 1, material);
            if (key.connected(face)) {
                double size = key.face(face) == 0 ? NOZZLE : PipeSizes.outsideOf(key.face(face));
                arm(m, face, radius - .02, size, End.flanged(size, true), ref(face), PipeSizes.sides(size), true);
            }
        }
        // The twelve edge bevels and eight corner bevels close the same housing along every axis.
        for (int a = 0; a < 3; a++) for (int b = a + 1; b < 3; b++) {
            int c = 3 - a - b;
            for (int sa : new int[]{-1, 1}) for (int sb : new int[]{-1, 1}) {
                var edge = new ArrayList<double[]>(4);
                for (int[] end : new int[][]{{0, -1}, {1, -1}, {1, 1}, {0, 1}}) {
                    var p = CENTRE.clone();
                    p[a] += sa * (end[0] == 0 ? radius : shoulder);
                    p[b] += sb * (end[0] == 0 ? shoulder : radius);
                    p[c] += end[1] * shoulder;
                    edge.add(p);
                }
                var normal = new double[3]; normal[a] = sa; normal[b] = sb;
                m.flat(edge, normal, Material.FLANGE);
            }
        }
        for (int sx : new int[]{-1, 1}) for (int sy : new int[]{-1, 1}) for (int sz : new int[]{-1, 1}) {
            var corner = new ArrayList<double[]>(3);
            int[] signs = {sx, sy, sz};
            for (int axis = 0; axis < 3; axis++) {
                var p = CENTRE.clone();
                for (int k = 0; k < 3; k++) p[k] += signs[k] * (k == axis ? radius : shoulder);
                corner.add(p);
            }
            m.flat(corner, new double[]{sx, sy, sz}, Material.FLANGE);
        }
    }

    // ---- Frames ----------------------------------------------------------------------------------------------------

    static double[] step(int face) {
        var s = STEPS[face];
        return new double[]{s[0], s[1], s[2]};
    }

    /** The default facet reference for an arm along face {@code i}: the next box axis, as vessel nozzles use it. */
    static double[] ref(int face) {
        var r = new double[3];
        r[(axis(face) + 1) % 3] = 1;
        return r;
    }

    static int axis(int face) {
        return face < 2 ? 1 : face < 4 ? 2 : 0;
    }

    /** The frame of an arm from the block centre towards face {@code i}, facets starting at {@code ref}. */
    static Frame frame(int face, double[] ref) {
        return new Frame(CENTRE, step(face), ref);
    }

    private static double[] side(Frame f) {
        return cross(f.axis(), f.ref());
    }
}
