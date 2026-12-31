package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.math.DeterministicMath;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import static com.wormzjl.icheme.science.equipment.Mesh.*;

/**
 * Turns an {@link EquipmentShape} into what the world needs, one block cell at a time: which cells hold the shell and
 * which the interior ({@link #layout}), and for a shell cell its surface polygons ({@link #surface}) and its collision
 * solid ({@link #solid}). Every polygon is clipped to its own cell, so a chunk renderer can bake each cell like any
 * block and a vessel needs no lookup across cells or chunks (batch 2026-10-15-custom-equipment-rendering, route A1).
 *
 * <p>The vessel is built in its own frame ({@link EquipmentShape}), axis along +y: a profile of revolution (skirt or
 * bottom head, cylinder, top head), a skirt's base ring, anchor chairs and access opening (a drum's skirt hollow, with
 * slots, its inside drawn), and, lying down, two saddles below it. {@link EquipmentShape#transform()} then turns it into
 * the box; a rotation keeps every polygon counter-clockwise seen from outside. A turned bottom outlet (owner request
 * 2026-10-25) turns its port, and the slots keep to the other three sides.
 *
 * <p>A unit ({@link EquipmentShape.Kind#unit()}) has no body of revolution: its parts ({@link ProcessUnit}) give its
 * facets, collision and interior, and every cell it reaches is its own.
 *
 * <p>Nozzles are built apart: their drawn size follows the pipe connected to them (owner decision 2026-10-16), which the
 * cell's {@link CellKey#nozzles()} carries as 1/64 m codes, seven bits for each nozzle reaching that cell, in nozzle order
 * (0: unconnected, drawn at its default size under a blind flange; {@link #cellCodes}), so a column takes any number of
 * nozzles. The cells a nozzle may touch are those of its largest size, so the layout never depends on what is connected.
 *
 * <p>Texture follows a fabricated vessel. The shell is rolled plate in {@link #COURSE} courses from the bottom tangent
 * line, each course closed by plates about {@link #PLATE_LENGTH} long fitted to the circumference; one shell sprite
 * holds two courses with staggered seams. Heads are pressed in one piece: their sprite runs once from the tangent line
 * weld to the apex. Supports carry a plain painted sprite repeating every {@link #SUPPORT_TILE}.
 *
 * <p>A cell wholly inside the cylindrical shell or skirt, clear of the skirt base, the opening, the slots, a hollow
 * skirt's bottom head, the saddles and every nozzle, has the same geometry at every position along the axis and a texture that repeats every two courses; its
 * {@link CellKey} carries {@link CellKey#BODY} minus its texture class instead of that coordinate, so callers that cache
 * by key build it once per class (at most eight).
 */
public final class ShapeRasterizer {
    /** Collision solid resolution, in parts of a block: 1/8 gives 4 to 11 boxes per shell cell on average (report section 4). */
    public static final int SOLID_RESOLUTION = 8;
    /** Texture layout, m: a shell course, the nominal shell plate length, a support sprite's repeat. */
    public static final double COURSE = 2, PLATE_LENGTH = 4, SUPPORT_TILE = 2;
    /** A drum skirt's vent sleeve, outside diameter, m (photo survey B: 2 to 4 in sleeves under the head). */
    static final double VENT = .1;
    /** Bits per nozzle in a cell key, and the most nozzles that may reach one cell. */
    private static final int CODE_BITS = 7, KEYED_NOZZLES = 9;
    private static final int GEOMETRY_CACHE = 64, GEOMETRY_FACETS = 300_000;
    /** A unit's shell tables: {@link EquipmentShape#facets}'s fewest, since a unit has no vessel. */
    private static final int MIN_UNIT_FACETS = 12;
    /** Geometries by shape, the least recently used dropped past 64 or 300,000 facets (a large column holds tens of thousands, about 750 bytes each; E13). */
    private static final BoundedCache<EquipmentShape, Geometry> GEOMETRIES = new BoundedCache<>(GEOMETRY_CACHE, GEOMETRY_FACETS, g -> g.mesh.facets().size());
    private static final BoundedCache<EquipmentShape, Geometry> LOW_GEOMETRIES = new BoundedCache<>(16, GEOMETRY_FACETS, g -> g.mesh.facets().size());
    private static final BoundedCache<EquipmentShape, Geometry> FINE_GEOMETRIES = new BoundedCache<>(16, GEOMETRY_FACETS, g -> g.mesh.facets().size());
    /**
     * What is asked of a shape on every tick or frame, apart from its facets: a plant of 107 shapes, each asked for its
     * node's cell once a second, dropped and rebuilt every geometry (batch 2026-12-30-reactor-world-crash).
     */
    private static final BoundedCache<EquipmentShape, Facts> FACTS = new BoundedCache<>(1024);
    /** The parts drawn every frame, likewise. */
    private static final BoundedCache<Drawn, List<Moving>> MOVING = new BoundedCache<>(256);
    private static final BoundedCache<Drawn, Floating> FLOATING = new BoundedCache<>(256);
    /**
     * Whether geometries keep their facets to draw cells ({@link #surface}, {@link #facetArea}). A dedicated server never draws:
     * once a vessel's layout is known it keeps only the cell tables, the ports and the solid test ({@link #serverOnly}).
     */
    private static volatile boolean drawing = true;

    /**
     * For a dedicated server, at startup: geometries drop their facets once laid out (about 750 bytes each, tens of
     * thousands on a large column), so the cache holds only what layout, keys, ports and collision read.
     */
    public static void serverOnly() {
        drawing(false);
    }

    /** Whether geometries keep their facets from now on; the cache starts afresh. */
    static void drawing(boolean on) {
        drawing = on;
        GEOMETRIES.clear();
        LOW_GEOMETRIES.clear();
        FINE_GEOMETRIES.clear();
        FACTS.clear();
        MOVING.clear();
        FLOATING.clear();
    }

    /** A shape at one detail. */
    private record Drawn(EquipmentShape shape, RenderDetail detail) {
    }

    /** A shape's layout, ports and places, as its {@link Geometry} works them out once; holds no facet of its mesh. */
    private record Facts(Layout layout, List<Port> ports, List<Shaft> shafts, @Nullable Cell fluidCell, List<Cell> fluidCells, @Nullable Cell terminal,
                         @Nullable ForgePort forgePort, @Nullable ItemPort itemInlet, @Nullable ItemPort ashOutlet, List<Set<Cell>> nozzleCells, boolean skylight,
                         boolean floats, @Nullable Roof roof, EquipmentServices.Plan services, EquipmentSigns.Plan signs, EquipmentInstruments.Plan instruments) {
    }

    private static Facts facts(EquipmentShape shape) {
        var facts = FACTS.get(shape);
        if (facts == null) FACTS.put(shape, facts = geometry(shape).facts());
        return facts;
    }

    public record Cell(int x, int y, int z) {
    }

    /** Shell and interior cells of a vessel in x-major, then y, then z order; every other cell of its box is outside. */
    public record Layout(EquipmentShape shape, List<Cell> shell, List<Cell> interior) {
        public Layout {
            shell = List.copyOf(shell);
            interior = List.copyOf(interior);
        }

        /**
         * The vessel's controller: its shell cell in the lowest row, then westmost, then northmost (owner decision
         * 2026-10-15: the controller is a role of one shell cell, not a block of its own).
         */
        public Cell controller() {
            Cell best = shell.getFirst();
            for (var cell : shell)
                if (cell.y() < best.y() || cell.y() == best.y() && (cell.x() < best.x() || cell.x() == best.x() && cell.z() < best.z())) best = cell;
            return best;
        }
    }

    /**
     * Geometry key of one shell cell. Its coordinate along the vessel's axis is {@link #BODY} minus a texture class (0 to
     * 7) where the cell lies wholly in the cylindrical shell or skirt; all such cells of one class are identical.
     * {@code nozzles} holds the drawn size codes of the nozzles that reach this cell, seven bits each in nozzle order.
     */
    public record CellKey(EquipmentShape shape, int x, int y, int z, long nozzles) {
        public static final int BODY = -1;
    }

    /** Solid box in units of 1/{@link #SOLID_RESOLUTION} block, lower corner inclusive, upper exclusive. */
    public record Box(int x0, int y0, int z0, int x1, int y1, int z1) {
    }

    /**
     * A nozzle as a fluid port: the cell holding its flange face, the box direction a pipe meets it from (the neighbour
     * at {@code cell + (dx, dy, dz)}), its port class and its index among the shape's nozzles.
     */
    public record Port(Cell cell, int dx, int dy, int dz, EquipmentShape.PortClass port, int nozzle) {
        /** The box direction by its block face's name; null where the port has none. */
        public @org.jetbrains.annotations.Nullable String face() {
            return dy < 0 ? "DOWN" : dy > 0 ? "UP" : dz < 0 ? "NORTH" : dz > 0 ? "SOUTH" : dx < 0 ? "WEST" : dx > 0 ? "EAST" : null;
        }
    }

    /**
     * A machine's shaft end in the box (batch 2026-11-03-rotating-machinery): the cell inside its coupling face, the
     * face's outward direction, which way power passes it, and its drawn diameter in pixels (1/16 m, as a shaft block's
     * size). Its shaft block stands in {@link #block()}.
     */
    public record Shaft(Cell cell, int dx, int dy, int dz, EquipmentShape.ShaftEnd.Role role, int pixels) {
        /** The cell beyond the coupling face, where a shaft block joins the machine. */
        public Cell block() {
            return new Cell(cell.x() + dx, cell.y() + dy, cell.z() + dz);
        }
    }

    private ShapeRasterizer() {
    }

    public static Layout layout(EquipmentShape shape) {
        return facts(shape).layout;
    }

    /** The key of a cell with every nozzle unconnected. */
    public static CellKey key(EquipmentShape shape, int x, int y, int z) {
        return key(shape, x, y, z, 0);
    }

    /** The key of a cell whose reaching nozzles are drawn at {@code codes}, as {@link #cellCodes} packs them. */
    public static CellKey key(EquipmentShape shape, int x, int y, int z, long codes) {
        var g = geometry(shape);
        int[] cell = {x, y, z};
        var at = new Cell(x, y, z);
        int reaching = g.reaching(at).length;
        long kept = reaching == 0 ? 0 : codes & (-1L >>> (64 - CODE_BITS * reaching));
        int bodyClass = g.bodyClass(cell[g.axial]);
        if (bodyClass >= 0 && g.finishReaching(at).length == 0 && !g.irregularColumns.contains(column(x, z))) cell[g.axial] = CellKey.BODY - bodyClass;
        return new CellKey(shape, cell[0], cell[1], cell[2], kept);
    }

    /**
     * The codes a cell's key carries for nozzles drawn at {@code outside} (m, by nozzle index; 0: unconnected): seven
     * bits for each nozzle reaching the cell, in nozzle order.
     */
    public static long cellCodes(EquipmentShape shape, Cell cell, double[] outside) {
        long codes = 0;
        var reaching = geometry(shape).reaching(cell);
        for (int j = 0; j < reaching.length; j++) {
            double od = outside[reaching[j]];
            codes |= (long) (od <= 0 ? 0 : PipeSizes.code(od)) << (CODE_BITS * j);
        }
        return codes;
    }

    public static List<Polygon> surface(CellKey key) {
        int[] c = cell(key);
        return surface(key.shape(), c[0], c[1], c[2], key.nozzles(), true);
    }

    /**
     * A cell's surface without its moving parts' facets ({@link ProcessUnit.Motion}): the chunk mesh; the client draws
     * those parts, moving or at rest.
     */
    public static List<Polygon> fixedSurface(CellKey key) {
        int[] c = cell(key);
        return surface(key.shape(), c[0], c[1], c[2], key.nozzles(), false);
    }

    /** Chunk geometry excludes a tower's still parts, one cached GPU mesh; only grating keeps its metre tile in the chunks. Layout and collision stay intact. */
    public static List<Polygon> chunkSurface(CellKey key) {
        int[] c=cell(key);
        return surface(key.shape(),c[0],c[1],c[2],key.nozzles(),false,true);
    }

    /** Separate drawing mesh: coarse facets may cross interior/empty cells, so they are never clipped to the placed shell. */
    public static List<Polygon> renderBody(EquipmentShape shape, RenderDetail detail) {
        return renderBody(shape, detail, true);
    }

    /** {@link #renderBody(EquipmentShape, RenderDetail)}, omitting tagged pipe runs when {@code runs} is false. */
    public static List<Polygon> renderBody(EquipmentShape shape, RenderDetail detail, boolean runs) {
        var out = new ArrayList<Polygon>();
        visitBodyTiles(shape, detail, runs, material -> true, (tiles, corners) -> out.addAll(tiles));
        return List.copyOf(out);
    }

    /** Whole body for the placed renderers, where the nozzle layer already draws the connected pipework. */
    public static List<Polygon> renderPlacedBody(EquipmentShape shape, RenderDetail detail) {
        var out = new ArrayList<Polygon>();
        visitPlacedBodyTiles(shape, detail, material -> true, (tiles, corners) -> out.addAll(tiles));
        return List.copyOf(out);
    }

    public static void visitPlacedBodyTiles(EquipmentShape shape, RenderDetail detail, Predicate<Material> include,
            BiConsumer<List<Polygon>, List<double[]>> visitor) {
        visitBodyTiles(shape, detail, true, false, include, visitor);
    }

    /** Visits the original texture tiles grouped by source facet. Only flat-shaded facets supply their
     * ordered boundary corners. Both the tiles and corners are read-only. */
    public static void visitBodyTiles(EquipmentShape shape, RenderDetail detail, boolean runs, Predicate<Material> include,
            BiConsumer<List<Polygon>, List<double[]>> visitor) {
        visitBodyTiles(shape, detail, runs, true, include, visitor);
    }

    private static void visitBodyTiles(EquipmentShape shape, RenderDetail detail, boolean runs, boolean finishedPipework,
            Predicate<Material> include, BiConsumer<List<Polygon>, List<double[]>> visitor) {
        for (var facet : geometry(shape, detail).mesh.facets()) {
            if (facet.part() >= 0 || facet.material() == Material.GLASS || (!finishedPipework && facet.finish() != null)
                    || (!runs && facet.run()) || !include.test(facet.material())) continue;
            visitor.accept(Mesh.tiled(facet), facet.shading() == Mesh.FLAT ? facet.positions() : List.of());
        }
    }

    /** Canonical physical service layout, shared by both render profiles and both wired media. */
    public static EquipmentServices.Plan services(EquipmentShape shape) {return facts(shape).services;}
    /** The shape's safety sign plates ({@link EquipmentSigns}), in its box. */
    public static EquipmentSigns.Plan signs(EquipmentShape shape) {return facts(shape).signs;}
    public static EquipmentInstruments.Plan instruments(EquipmentShape shape) {return facts(shape).instruments;}

    /** Constructor ghost: the complete neutral-pose drawing, including moving parts and unconnected nozzles. */
    public static List<Polygon> renderPreview(EquipmentShape shape, RenderDetail detail) {
        return renderPreview(shape, detail, new double[shape.nozzles().size()]);
    }

    public static List<Polygon> renderPreview(EquipmentShape shape, RenderDetail detail, double[] nozzleOutside) {
        var g = geometry(shape, detail);
        var out = new ArrayList<Polygon>();
        for (var facet : g.mesh.facets()) out.addAll(Mesh.tiled(facet));
        for (int nozzle = 0; nozzle < g.nozzles.size(); nozzle++) {
            int code = nozzleOutside[nozzle] > 0 ? PipeSizes.code(nozzleOutside[nozzle]) : 0;
            for (var facet : g.nozzle(nozzle, code).facets()) out.addAll(Mesh.tiled(facet));
            if (shape.kind() == EquipmentShape.Kind.EXCHANGER) out.addAll(PortMarkings.nozzlePreview(shape, nozzle, code));
        }
        if(g.instruments.probes().stream().anyMatch(p->!p.manual())){
            out.addAll(InstrumentWiring.atlas(instrumentWiring(shape,Set.of(),detail).polygons()));
            for(var probe:g.instruments.probes())if(!probe.manual()&&probe.display())out.addAll(InstrumentGeometry.previewHead(probe));
        }
        return List.copyOf(out);
    }

    /** Low mode leaves interfaces in the chunk mesh; body and access structures use the single whole-equipment mesh. */
    public static List<Polygon> chunkSurface(CellKey key, RenderDetail detail) {
        var out = new ArrayList<>(chunkBodySurface(key, detail));
        visitNozzleSurface(key, detail, (slot, polygons) -> out.addAll(polygons));
        return List.copyOf(out);
    }

    /** Chunk facets other than the nozzles, which may each use a different connected line's finish. */
    public static List<Polygon> chunkBodySurface(CellKey key, RenderDetail detail) {
        if (detail == RenderDetail.NORMAL) {
            int[] c = cell(key);
            return bodySurface(key.shape(), c[0], c[1], c[2], false, true, false);
        }
        if (detail == RenderDetail.FINE) return fineBodySurface(key);
        var physical = geometry(key.shape());
        int[] c = cell(key);
        var at = new Cell(c[0], c[1], c[2]);
        var out = new ArrayList<Polygon>();
        for (var facet : physical.facetsIn(at)) if (facet.part() < 0 && facet.material() == Material.GLASS)
            physical.mesh.cell(facet, c[0], c[1], c[2], out);
        return List.copyOf(out);
    }

    /**
     * A cell's chunk surface at {@link RenderDetail#FINE}: what {@link #chunkSurface(CellKey)} draws, its rounds' sides
     * doubled. A finer facet stands up to r(1 - cos(pi/n)) outside the normal one (6 mm on a 4 m shell) and may cross into a
     * cell no normal facet reaches, where no block draws it: that piece is drawn by the shell cell it crosses from
     * ({@link Geometry#finePieces}).
     */
    private static List<Polygon> fineBodySurface(CellKey key) {
        var fine = geometry(key.shape(), RenderDetail.FINE);
        int[] c = cell(key);
        var at = new Cell(c[0], c[1], c[2]);
        var out = new ArrayList<Polygon>();
        for (var piece : fine.finePieces().getOrDefault(at, List.of())) {
            var from = piece.from();
            int first = out.size();
            fine.mesh.cell(piece.facet(), from.x(), from.y(), from.z(), out);
            if (from.equals(at)) continue;
            for (int i = first; i < out.size(); i++) out.set(i, out.get(i).shifted(from.x() - at.x(), from.y() - at.y(), from.z() - at.z()));
        }
        return List.copyOf(out);
    }

    /** Whether this cell draws a nozzle or an equipment pipe run whose finish comes from one. */
    public static boolean hasNozzles(CellKey key) {
        return geometry(key.shape()).finishReaching(new Cell(key.x(), key.y(), key.z())).length != 0;
    }

    /** The chunk model's nozzle polygons alone, with the same clipping and connection sizes at either drawing detail. */
    public static List<Polygon> nozzleSurface(CellKey key, RenderDetail detail) {
        var out = new ArrayList<Polygon>();
        visitNozzleSurface(key, detail, (slot, polygons) -> out.addAll(polygons));
        return List.copyOf(out);
    }

    /** Finish source indices for a cell. Physical nozzle slots come first, in their original bore-key order. */
    public static int[] nozzleIndices(CellKey key) {
        return geometry(key.shape()).finishReaching(new Cell(key.x(), key.y(), key.z())).clone();
    }

    /** The clipped geometry of one of the nozzles reaching this cell. */
    public static List<Polygon> nozzleSurface(CellKey key, RenderDetail detail, int slot) {
        var cell = new Cell(key.x(), key.y(), key.z());
        var physical = geometry(key.shape());
        var polygons = new ArrayList<Polygon>();
        addFinishedPipework(physical, geometry(key.shape(), detail), cell, physical.finishReaching(cell)[slot], slot, key.nozzles(), polygons);
        return List.copyOf(polygons);
    }

    /** Visits each nozzle's clipped polygons with its index among the nozzles reaching this cell. */
    public static void visitNozzleSurface(CellKey key, RenderDetail detail, BiConsumer<Integer, List<Polygon>> visitor) {
        var cell = new Cell(key.x(), key.y(), key.z());
        var physical = geometry(key.shape());
        var reaching = physical.finishReaching(cell);
        if (reaching.length == 0) return;
        var rendered = geometry(key.shape(), detail);
        for (int slot = 0; slot < reaching.length; slot++) {
            var polygons = new ArrayList<Polygon>();
            addFinishedPipework(physical, rendered, cell, reaching[slot], slot, key.nozzles(), polygons);
            visitor.accept(slot, polygons);
        }
    }

    private static void addFinishedPipework(Geometry physical, Geometry rendered, Cell cell, int nozzleIndex, int slot, long codes,
            List<Polygon> out) {
        if (slot < physical.reaching(cell).length) addNozzle(rendered, cell, nozzleIndex, code(codes, slot), out);
        if (!physical.finishCells.containsKey(nozzleIndex)) return;
        var role = physical.nozzles.get(nozzleIndex).role();
        // These runs use the same rings at each detail and stay with their normal shell cells.
        for (var facet : physical.facetsIn(cell))
            if (facet.finish() == role) physical.mesh.cell(facet, cell.x(), cell.y(), cell.z(), out);
    }

    private static void addNozzles(Geometry physical, Geometry rendered, Cell cell, long codes, List<Polygon> out) {
        var reaching = physical.reaching(cell);
        for (int j = 0; j < reaching.length; j++) addNozzle(rendered, cell, reaching[j], code(codes, j), out);
    }

    private static void addNozzle(Geometry rendered, Cell cell, int nozzleIndex, int code, List<Polygon> out) {
        var nozzle = rendered.nozzle(nozzleIndex, code);
        for (var facet : nozzle.facets()) nozzle.cell(facet, cell.x(), cell.y(), cell.z(), out);
    }

    private static Geometry geometry(EquipmentShape shape, RenderDetail detail) {
        if (detail == RenderDetail.NORMAL) return geometry(shape);
        if (!drawing) throw new IllegalStateException("A dedicated server keeps no drawing geometry");
        return (detail == RenderDetail.FINE ? FINE_GEOMETRIES : LOW_GEOMETRIES).computeIfAbsent(shape, k -> new Geometry(k, detail));
    }

    public static List<Polygon> towerShell(EquipmentShape shape){
        if(!shape.kind().coolingTower())return List.of();
        var g=geometry(shape);var polygons=new ArrayList<Polygon>();
        for(var facet:g.mesh.facets())if(towerShell(shape,facet))polygons.add(facet.material()==Material.TOWER_CONCRETE?window(shape,facet):Mesh.whole(facet));
        return List.copyOf(polygons);
    }

    /** A tower preview uses whole facets instead of repeating the per-block clipping and baked vertices. */
    public static List<Polygon> towerPreview(EquipmentShape shape){
        if(!shape.kind().coolingTower())throw new IllegalArgumentException("A tower is required");
        var g=geometry(shape);var polygons=new ArrayList<Polygon>();
        for(var facet:g.mesh.facets())polygons.add(Mesh.whole(facet));
        for(int nozzle=0;nozzle<g.nozzles.size();nozzle++)for(var facet:g.nozzle(nozzle,0).facets())polygons.add(Mesh.whole(facet));
        return List.copyOf(polygons);
    }

    private static boolean towerShell(EquipmentShape shape,Facet facet){
        return shape.kind().coolingTower()&&facet.part()<0&&facet.material()!=Material.GRATING;
    }

    /** Facets round and up a natural shell before its sprite repeats: the boards run on from facet to facet. */
    private static final int ROUND=4,UP=2;
    private static Polygon window(EquipmentShape shape,Facet facet){
        var polygon=Mesh.whole(facet);var uv=polygon.uvs().clone();
        double axis=shape.coolingTower().width()/2+.5,x=(facet.min()[0]+facet.max()[0])/2-axis,z=(facet.min()[2]+facet.max()[2])/2-axis;
        int round=Math.floorMod((int)Math.floor(DeterministicMath.atan2(z,x)/(2*Math.PI)*CoolingTowerDesign.naturalFacets(shape.coolingTower().width())),ROUND);
        int up=Math.floorMod((int)Math.floor(facet.min()[1]/8),UP);
        for(int i=0;i<uv.length;i+=2){uv[i]=(round+uv[i])/ROUND;uv[i+1]=(UP-1-up+uv[i+1])/UP;}
        return new Polygon(polygon.positions(), uv, polygon.normals(), polygon.material(), polygon.pipework());
    }

    /**
     * A shell's weathering at a point, a factor of its shade: slow patches, rain streaks from the top, a dark rim and foot.
     * A natural tower is large enough to show any repeat of a sprite; this has none. Any other shape is 1.
     */
    public static double towerStain(EquipmentShape shape,double[] p){
        if(shape.kind()!=EquipmentShape.Kind.NATURAL_DRAFT_COOLING_TOWER)return 1;
        var tower=shape.coolingTower();double axis=tower.width()/2+.5,a=DeterministicMath.atan2(p[2]-axis,p[0]-axis),y=p[1];
        double base=tower.shellBaseHeight(),h=Math.max(0,Math.min(1,(y-base)/(tower.height()-base)));
        double patches=.5*DeterministicMath.sin(3*a+1.3)*DeterministicMath.sin(y/17+.4)+.3*DeterministicMath.sin(5*a+4.1)*DeterministicMath.sin(y/11+2)+.2*DeterministicMath.sin(11*a+2.2)*DeterministicMath.sin(y/7+1);
        double streaks=Math.max(0,.6*DeterministicMath.sin(9*a+.7)+.4*DeterministicMath.sin(14*a+3.1));
        return 1+.05*patches-.14*streaks*h*h-.1*Math.max(0,(h-.9)/.1)-.06*Math.max(0,(.08-h)/.08);
    }

    /**
     * A unit's moving part in the box: its motion (pivot and axis in box coordinates), its polygons relative to the pivot,
     * cut at the cell grid as the chunk mesh cuts them (the moving part shows the still one's texels), and its farthest
     * point from the pivot.
     */
    public record Moving(ProcessUnit.Motion motion, List<Polygon> polygons, double reach) {
    }

    /** A unit's moving parts in the box, by index ({@link ProcessUnit.Motion}); none for a vessel, a column or a unit without any. */
    public static List<Moving> moving(EquipmentShape shape) { return moving(shape, RenderDetail.NORMAL); }
    public static List<Moving> moving(EquipmentShape shape, RenderDetail detail) {
        if (!drawing) throw new IllegalStateException("A dedicated server keeps no surfaces");
        var key = new Drawn(shape, detail);
        var parts = MOVING.get(key);
        if (parts == null) MOVING.put(key, parts = geometry(shape, detail).moving());
        return parts;
    }

    /**
     * A floating-roof tank's client-drawn parts in the box (plan section 3.4), cut at the cell grid as the chunk mesh cuts
     * them: the roof's polygons where it lies landed (the client lifts them by {@link #underside} less {@code landed}), the
     * rolling ladder's relative to its {@code pivot}, drawn level along {@code along} (the client turns them down by
     * {@link #pitch} about {@code axis}); the sight glass's column at {@code glass} (x, z) from {@code glassLow} to
     * {@code glassHigh}, its front facing {@code facing}. Heights are box y, a liquid {@code level} m deep over the
     * {@code floor} (a liquid converter's slab top, a storage tank's grade).
     */
    public record Floating(List<Polygon> roof, List<Polygon> ladder, double landed, double top, double deck, double[] pivot, double[] along, double[] axis,
                           double length, double runway, double[] glass, double glassLow, double glassHigh, double[] facing, double floor) {
        /** The roof's underside for a liquid {@code level} m deep: on the liquid, between its legs' height and the fill height. */
        public double underside(double level) {
            return frame().underside(level);
        }

        /** The ladder's turn down from level, radians, its foot on the roof's deck. */
        public double pitch(double level) {
            return frame().pitch(level);
        }

        private ProcessUnit.Floating frame() {
            return new ProcessUnit.Floating(landed, top, deck, pivot, along, axis, length, runway, glass, glassLow, glassHigh, facing, floor);
        }
    }

    /** Cached accessory geometry in equipment-local world axes; not part of the bare tank's shell/collision. */
    /** A drum's gas blanketing valve's faces, in the box frame; none where the shape takes no valve ({@link BlanketValveGeometry}). */
    public static List<Polygon> blanketValve(EquipmentShape shape){if(!drawing)throw new IllegalStateException("A dedicated server keeps no accessory surfaces");return geometry(shape).blanketValve();}
    /** A drum's pressure safety valve's faces, in the box frame; none where the shape takes none ({@link ReliefValveGeometry}). */
    public static List<Polygon> reliefValve(EquipmentShape shape){return reliefValve(shape,-1,0);}
    /** The same with its outlet toward horizontal axis {@code axis} and {@code sign} (-1: the default direction); none where that cell is taken. */
    public static List<Polygon> reliefValve(EquipmentShape shape,int axis,int sign){if(!drawing)throw new IllegalStateException("A dedicated server keeps no accessory surfaces");return geometry(shape).reliefValve(axis,sign);}
    private static final BoundedCache<List<Object>,List<Polygon>> PIPE_RELIEF=new BoundedCache<>(64);
    /** A pipe's pressure safety valve's faces in its block, its outlet out of face {@code face} (axis, sign), standing along the pipe's {@code axis}, on a pipe of outside diameter {@code outside} ({@link ReliefValveGeometry#onPipe}). */
    public static List<Polygon> reliefValveOnPipe(int face,int faceSign,int axis,double outside){
        if(!drawing)throw new IllegalStateException("A dedicated server keeps no accessory surfaces");
        return PIPE_RELIEF.computeIfAbsent(List.of(face,faceSign,axis,outside),k->{
            var place=ReliefValveGeometry.onPipe(face,faceSign,axis,outside);var mesh=new Mesh();place.build(mesh,outside/2);
            var polygons=new ArrayList<Polygon>();var pieces=new ArrayList<Polygon>();
            for(var facet:mesh.facets()){pieces.clear();mesh.cell(facet,0,0,0,pieces);polygons.addAll(pieces);}
            return List.copyOf(polygons);
        });
    }
    public static List<Polygon> tankGauge(EquipmentShape shape){if(!drawing)throw new IllegalStateException("A dedicated server keeps no accessory surfaces");return GaugePlace.of(shape)!=null?geometry(shape).tankGauge():List.of();}

    /**
     * A level gauge's sight glass in the box (batch 2026-11-12-fluid-conversion: a floating-roof tank's or a liquid
     * converter's): its column's axis {@code at} (x, z), its chamber from {@code low} to {@code high} and the floor its liquid's
     * depth stands over, box y; null for a shape that takes no gauge.
     */
    public record Glass(double[] at, double low, double high, double floor) {}

    public static @Nullable Glass glass(EquipmentShape shape) {
        var place = GaugePlace.of(shape);
        if (place == null) return null;
        var t = shape.transform();var at = t.point(new double[]{place.x(), 0, place.z()});
        double lift = t.point(new double[]{0, 0, 0})[1];
        return new Glass(new double[]{at[0], at[2]}, place.low() + lift, place.high() + lift, place.floor() + lift);
    }

    /** A floating-roof tank's client-drawn parts in the box, or null for any other shape. */
    public static @Nullable Floating floating(EquipmentShape shape) { return floating(shape, RenderDetail.NORMAL); }
    public static @Nullable Floating floating(EquipmentShape shape, RenderDetail detail) {
        if (!drawing) throw new IllegalStateException("A dedicated server keeps no surfaces");
        if (!facts(shape).floats) return null;
        var key = new Drawn(shape, detail);
        var parts = FLOATING.get(key);
        if (parts == null) FLOATING.put(key, parts = geometry(shape, detail).floating());
        return parts;
    }

    /**
     * A floating-roof tank's roof as the world collides with it (owner request 2026-10-21: a player on the roof rides it),
     * in box coordinates, kept on a dedicated server too: its axis ({@code x}, {@code z}), its outer {@code radius} and its
     * deck's {@code inner} one, the heights of the deck and of the pontoon ring's top over the roof's underside, where the
     * underside stands ({@link #underside}, as {@link Floating#underside}), and the rolling ladder: its hinge {@code
     * pivot}, its level direction {@code along} and its {@code length}, turned down by {@link #pitch}; the liquid's depth
     * stands over the {@code floor}.
     */
    public record Roof(double x, double z, double radius, double inner, double deck, double pontoon, double landed, double top, double[] pivot,
                       double[] along, double length, double floor) {
        /** The roof's underside for a liquid {@code level} m deep over the floor: on the liquid, between its legs' and the fill height. */
        public double underside(double level) {
            return Math.max(landed, Math.min(top, floor + level));
        }

        /** The walking surface over the floor at {@code distance} m from the axis for a liquid {@code level} m deep: the deck
         * inside the inner radius, the pontoon ring's top beyond it. */
        public double surface(double distance, double level) {
            return underside(level) + (distance < inner ? deck : pontoon);
        }

        /** The ladder's turn down from level, radians, its foot on the deck ({@link Floating#pitch}). */
        public double pitch(double level) {
            if (length <= 0) return 0;
            double drop = pivot[1] - (underside(level) + deck);
            return drop >= length ? Math.PI / 2 : drop <= 0 ? 0 : DeterministicMath.asin(drop / length);
        }
    }

    /** A floating-roof tank's {@link Roof}, or null for any other shape. */
    public static @Nullable Roof roof(EquipmentShape shape) {
        return facts(shape).roof;
    }

    /** Greedy merge of the cell's solid sampled at {@link #SOLID_RESOLUTION}: along z, then x, then y. */
    public static List<Box> solid(CellKey key) {
        var g = geometry(key.shape());
        int s = SOLID_RESOLUTION;
        int[] c = cell(key);
        var filled = new boolean[s][s][s];
        for (int a = 0; a < s; a++)
            for (int b = 0; b < s; b++)
                for (int d = 0; d < s; d++)
                    filled[a][b][d] = g.inside(c[0] + (a + .5) / s, c[1] + (b + .5) / s, c[2] + (d + .5) / s, key.nozzles(), ProcessUnit.MIN_TUBE_COLLISION_RADIUS);
        var used = new boolean[s][s][s];
        var boxes = new ArrayList<Box>();
        for (int x = 0; x < s; x++)
            for (int y = 0; y < s; y++)
                for (int z = 0; z < s; z++) {
                    if (!filled[x][y][z] || used[x][y][z]) continue;
                    int z1 = z + 1;
                    while (z1 < s && filled[x][y][z1] && !used[x][y][z1]) z1++;
                    int x1 = x + 1;
                    while (x1 < s && run(filled, used, x1, x1 + 1, y, y + 1, z, z1)) x1++;
                    int y1 = y + 1;
                    while (y1 < s && run(filled, used, x, x1, y1, y1 + 1, z, z1)) y1++;
                    for (int a = x; a < x1; a++) for (int b = y; b < y1; b++) for (int d = z; d < z1; d++) used[a][b][d] = true;
                    boxes.add(new Box(x, y, z, x1, y1, z1));
                }
        return List.copyOf(boxes);
    }

    /** Whether a box-local point lies inside the faceted solid (vessel, supports, unconnected nozzles, a column's decks and rails). */
    public static boolean inside(EquipmentShape shape, double x, double y, double z) {
        return geometry(shape).inside(x, y, z, 0, ProcessUnit.MIN_TUBE_COLLISION_RADIUS);
    }

    /** {@link #inside}, its thin necks as drawn: what stands in a pipe's way ({@link NozzleBore}), not what a player walks into. */
    static boolean drawn(EquipmentShape shape, double x, double y, double z) {
        return geometry(shape).inside(x, y, z, 0, 0);
    }

    /** The solid test of one shape, box-local points as {@link #drawn}. */
    interface Solid {
        boolean inside(double x, double y, double z);
    }

    /**
     * {@code shape}'s solid as {@link #drawn} for a caller's own questions: the cached geometry where the world holds one, else a geometry built for
     * the caller and not kept. A size the process simulator proposes is a shape no world places, and each new one would otherwise
     * stay in the cache (12 MB a column) until the facet bound clears the world's shapes with it.
     */
    static Solid solid(EquipmentShape shape) {
        var cached = GEOMETRIES.get(shape);
        var g = cached != null ? cached : new Geometry(shape);
        return (x, y, z) -> g.inside(x, y, z, 0, 0);
    }

    /** Whether a box-local point lies in the vessel, its supports or an unconnected nozzle: the solid without a column's access structure. */
    static boolean insideVessel(EquipmentShape shape, double x, double y, double z) {
        var g = geometry(shape);
        var p = g.transform.local(new double[]{x, y, z});
        if (g.inVessel(p)) return true;
        for (int k = 0; k < g.nozzles.size(); k++) if (g.inNozzle(p, k, 0)) return true;
        return false;
    }

    /**
     * Whether a frame point lies where it hides nozzle {@code k}'s neck: in the solid without its nozzles, in that nozzle's
     * own root at size {@code code} (0: its design size), or in another nozzle at its design size.
     */
    static boolean hides(EquipmentShape shape, int k, int code, double[] p) {
        var g = geometry(shape);
        if (g.solid(p)) return true;
        for (int j = 0; j < g.nozzles.size(); j++) if (g.inNozzle(p, j, j == k ? code : 0)) return true;
        return false;
    }

    /** Whether a box-local point lies where one of a column's or a heater's ladders is climbed. */
    public static boolean climbable(EquipmentShape shape, double x, double y, double z) {
        var p = geometry(shape).transform.local(new double[]{x, y, z});
        for (var climb : geometry(shape).climbs()) if (climb.climbable(p)) return true;
        return false;
    }

    /** The shape's ladders in its frame: a column's or a unit's (a storage vessel's too); none for a drum. */
    static List<Access.Climb> climbs(EquipmentShape shape) {
        return geometry(shape).climbs();
    }

    /** A box column (x, z) of a standing vessel as one number. */
    private static long column(int x, int z) {
        return (long) x << 32 | z & 0xffffffffL;
    }

    /**
     * The selection outline seen from the box-local point {@code (x, y, z)}, as box-local segments {x0, y0, z0, x1, y1,
     * z1}. The vessel's silhouette against that eye: the two meridians, end to end, where the shell turns away from it
     * (seen along the axis, the shell's rim instead). Fixed meridians drew a line down the middle of a drum (owner report
     * 2026-10-16). Then the fixed edges: a skirt's base ring, a column's decks, each saddle's main edges and each nozzle's
     * flange face.
     */
    public static List<double[]> outline(EquipmentShape shape, double x, double y, double z) {
        var g = geometry(shape);
        var out = new ArrayList<>(g.edges());
        g.silhouette(new double[]{x, y, z}, out);
        return out;
    }

    /**
     * The layout revisions of the two kinds no {@link UnitDesign} draws, a drum and a column, declared as a design's are
     * ({@link UnitDesign#layoutRevision()}): 1 when declared (batch 2026-11-13-codebase-review, E20), bumped by a change
     * of their box, shell or interior cells or nozzles at any size (2 and 3: the standard service case, K-A, batch
     * 2026-12-01-equipment-visual-refinements; drum 3: the service case turned round its support where its glands' cables
     * reach free cells, batch 2026-12-03-performance-mod-compat; column 4: the landings' brackets rooted in the shell, batch
     * 2026-12-22-model-texture-review).
     */
    public static final int DRUM_LAYOUT_REVISION = 3, COLUMN_LAYOUT_REVISION = 4;

    /**
     * The declared revision of the layout the code places for {@code shape} (owner request 2026-10-18: a placed vessel
     * follows its kind's current drawing), read through its kind: its design's ({@link UnitDesign#layoutRevision()}), a
     * drum's or a column's constant above; 1 or more. Each shell cell saves the revision it was placed by; another one on
     * load means the cells in the world no longer match the layout the code places, and the structure is rebuilt to it.
     */
    public static int layoutRevision(EquipmentShape shape) {
        var kind = shape.kind();
        if (kind.designed()) return UnitDesign.of(kind).layoutRevision();
        return kind == EquipmentShape.Kind.COLUMN ? COLUMN_LAYOUT_REVISION : DRUM_LAYOUT_REVISION;
    }

    /**
     * A digest of the shape's layout: a 64-bit FNV-1a hash of its box, its shell and interior cells and its ports, never 0.
     * No save holds it, and no identity is drawn from it (a cell holds its {@link #layoutRevision}); the layout tests
     * compare it, and {@code EquipmentLayoutGoldenTest} prints it as its digest of the recorded cells.
     */
    public static long legacyStamp(EquipmentShape shape) {
        var g = geometry(shape);
        long stamp = g.legacyStamp;
        if (stamp != 0) return stamp;
        long h = 0xcbf29ce484222325L;
        h = mix(mix(mix(h, shape.sizeX()), shape.sizeY()), shape.sizeZ());
        for (var cells : List.of(g.layout.shell(), g.layout.interior())) {
            for (var cell : cells) h = mix(mix(mix(h, cell.x()), cell.y()), cell.z());
            h = mix(h, -1);
        }
        for (var port : g.ports)
            h = mix(mix(mix(mix(mix(mix(mix(mix(h, port.cell().x()), port.cell().y()), port.cell().z()), port.dx()), port.dy()), port.dz()), port.port().ordinal()), port.nozzle());
        g.legacyStamp = stamp = h == 0 ? 1 : h;
        return stamp;
    }

    /** One FNV-1a step over the four bytes of {@code v}. */
    private static long mix(long h, int v) {
        for (int i = 0; i < 4; i++) h = (h ^ (v >>> 8 * i & 0xff)) * 0x100000001b3L;
        return h;
    }

    /** The nozzles as fluid ports, in the order of {@link EquipmentShape#nozzles()}. */
    public static List<Port> ports(EquipmentShape shape) {
        return facts(shape).ports;
    }

    /** A machine's shaft ends, in its design's order; none for a vessel or a unit without a shaft. */
    public static List<Shaft> shafts(EquipmentShape shape) {
        return facts(shape).shafts;
    }

    /** A fluid converter's Forge fluid port (batch 2026-11-12-fluid-conversion, W3): the cell behind its face and the face's outward step. */
    public record ForgePort(Cell cell, int dx, int dy, int dz) {}

    /** A fluid converter's Forge fluid port, or null for any other shape. */
    public static @Nullable ForgePort forgePort(EquipmentShape shape) {
        return facts(shape).forgePort;
    }

    /**
     * A solid fire's item port (batch 2026-12-09-boiler-revision, D7): the cell behind its open face and the face's outward
     * step; the feeder's inlet or the ash outlet.
     */
    public record ItemPort(Cell cell, int dx, int dy, int dz) {}

    /** A solid fire's item inlet (its feeder hopper's open top), or null for a shape with none. */
    public static @Nullable ItemPort itemInlet(EquipmentShape shape) {
        return facts(shape).itemInlet;
    }

    /** A solid fire's ash outlet, or null for a shape with none. */
    public static @Nullable ItemPort ashOutlet(EquipmentShape shape) {
        return facts(shape).ashOutlet;
    }

    /** The FE terminal cell: the cell inside the service case behind its FE gland (batch 2026-12-01-equipment-visual-refinements), or null. */
    public static @Nullable Cell terminal(EquipmentShape shape) {
        return facts(shape).terminal;
    }

    /**
     * A design's named parts, for their animation (batch 2026-11-09-batch-distiller, phase 3): each part's box in the box's
     * coordinates, low corner then high corner; empty for a shape that names none.
     */
    public static Map<String, double[]> marks(EquipmentShape shape) {
        if (!shape.designed()) return Map.of();
        var unit = ProcessUnit.of(shape);
        var transform = shape.transform();
        var out = new java.util.LinkedHashMap<String, double[]>();
        unit.marks.forEach((name, b) -> {
            var a = transform.point(new double[]{b[0], b[1], b[2]});
            var c = transform.point(new double[]{b[3], b[4], b[5]});
            out.put(name, new double[]{Math.min(a[0], c[0]), Math.min(a[1], c[1]), Math.min(a[2], c[2]), Math.max(a[0], c[0]), Math.max(a[1], c[1]), Math.max(a[2], c[2])});
        });
        return java.util.Collections.unmodifiableMap(out);
    }

    /**
     * A batch still's process spaces in the box's coordinates (batch 2026-11-12-tutorial-system, P0: the film "inside the
     * still" puts its dots there): the pot's box, low corner then high corner, and its tangent line's height; the vapour's
     * path from the pot's top up the helmet and the gooseneck into the condenser; the condenser shell's box; a pot still's
     * condensate path along the shell's bottom to its cold end and down to the distillate nozzle. Null for another kind or
     * a still without its own condenser. Read from the plan {@link BatchStillDesign#build} draws, so it adds no number.
     */
    public static @Nullable StillParts stillParts(EquipmentShape shape) {
        if (shape.kind() != EquipmentShape.Kind.BATCH_STILL || !shape.still().condenses()) return null;
        var p = BatchStillDesign.StillPlan.of(shape);
        var t = shape.transform();
        double x = BatchStillDesign.StillPlan.POT_X, z = BatchStillDesign.StillPlan.POT_Z, r = p.d() / 2, cx = BatchStillDesign.StillPlan.SPOUT_X;
        double zc = BatchStillDesign.StillPlan.COLD_END, yk = p.condenser(), rk = p.shell(), yg = p.gooseneck();
        double neck = p.options().column() ? p.columnTop() : p.helmetTop();
        var out = shape.nozzles().stream().filter(n -> n.role() == EquipmentShape.Role.DISTILLATE).findFirst().orElseThrow().base();
        java.util.function.Function<double[][], List<double[]>> path = points -> java.util.Arrays.stream(points).map(t::point).toList();
        return new StillParts(box(t, x - r, p.bottom(), z - r, x + r, p.apex(), z + r), t.point(new double[]{x, p.cylinder(), z})[1],
                path.apply(new double[][]{{x, p.apex(), z}, {x, neck, z}, {x, yg, z}, {cx, yg, z}, {cx, yk, z}}),
                box(t, cx - rk, yk - rk, BatchStillDesign.StillPlan.SHELL_FRONT, cx + rk, yk + rk, BatchStillDesign.StillPlan.SHELL_BACK),
                path.apply(new double[][]{{cx, yk - .6 * rk, z}, {cx, yk - .6 * rk, zc}, {cx, out[1], zc}, out}));
    }

    /** A batch still's process spaces ({@link #stillParts}): boxes as low corner then high corner, paths as points. */
    public record StillParts(double[] pot, double tangent, List<double[]> vapour, double[] condenser, List<double[]> condensate) {
    }

    private static double[] box(Transform t, double x0, double y0, double z0, double x1, double y1, double z1) {
        var a = t.point(new double[]{x0, y0, z0});
        var c = t.point(new double[]{x1, y1, z1});
        return new double[]{Math.min(a[0], c[0]), Math.min(a[1], c[1]), Math.min(a[2], c[2]), Math.max(a[0], c[0]), Math.max(a[1], c[1]), Math.max(a[2], c[2])};
    }

    /** The cells nozzle {@code k} may reach at its largest size: those whose keys carry its size. */
    public static Set<Cell> nozzleCells(EquipmentShape shape, int k) {
        return facts(shape).nozzleCells.get(k);
    }

    /** Cells to redraw when a connected line's finish changes, including its authored continuation. */
    public static Set<Cell> nozzleFinishCells(EquipmentShape shape, int nozzleIndex) {
        var g = geometry(shape);
        return g.finishCells.getOrDefault(nozzleIndex, g.nozzleCells.get(nozzleIndex));
    }

    /** The fixed casting and transition shared by a nozzle's surface, collision and flow stencil. */
    static @Nullable ProcessUnit.NozzleRoot nozzleRoot(EquipmentShape shape, int k) {
        var unit = geometry(shape).unit;
        return unit != null ? unit.nozzleRoots.get(k) : null;
    }

    /**
     * A drum's shell cell at its lowest inside point, where its fluid node stands: the bottom apex, or a lying drum's
     * bottom line; a mover's suction nozzle cell, a steam turbine's steam inlet cell (W3); null for other columns and units.
     */
    public static @Nullable Cell fluidCell(EquipmentShape shape) {
        return facts(shape).fluidCell;
    }

    /** Every node cell of {@code shape}, one per registration: a heat unit's in its sides' order ({@link HeatSides#of}), then a kettle's pool's. */
    /** A batch still's devices after its pot, by the nozzle each stands at ({@link #fluidCells}): those it has, in this order. */
    public static final List<EquipmentShape.Role> STILL_DEVICES = List.of(EquipmentShape.Role.WATER_INLET, EquipmentShape.Role.DISTILLATE, EquipmentShape.Role.VENT, EquipmentShape.Role.FUEL);

    public static List<Cell> fluidCells(EquipmentShape shape) {
        return facts(shape).fluidCells;
    }

    /**
     * Whether the vessel's interior cells let skylight through (owner request 2026-10-27: "Remove the shadow in
     * drum/vessel skirt"): its skirt shows its inside through its port, slots or bays, a drum's or a column's hollow skirt
     * and a unit's open one. Opaque, they leave the skirt's floor lit only from its ring, a light level less a block
     * inwards: a stepped shadow, down to level 9 under a 10 m drum. Through them, the floor takes the skylight of the open
     * ground beside the vessel, and roofs, caves and night still darken it. Any other vessel keeps its interior opaque and
     * its shadow on the ground under it.
     */
    public static boolean skylight(EquipmentShape shape) {
        return facts(shape).skylight;
    }

    /** Surface polygons of the cell at its actual position, without key normalization; {@code codes} as {@link #cellCodes}. */
    static List<Polygon> surface(EquipmentShape shape, int x, int y, int z, long codes) {
        return surface(shape, x, y, z, codes, true);
    }

    /** Surface polygons of the cell, with or without the {@code moving} parts' facets. */
    private static List<Polygon> surface(EquipmentShape shape, int x, int y, int z, long codes, boolean moving) {
        return surface(shape,x,y,z,codes,moving,false);
    }
    private static List<Polygon> surface(EquipmentShape shape, int x, int y, int z, long codes, boolean moving,boolean batchTower) {
        var out = bodySurface(shape, x, y, z, moving, batchTower, true);
        var g = geometry(shape);
        addNozzles(g, g, new Cell(x, y, z), codes, out);
        return List.copyOf(out);
    }

    private static List<Polygon> bodySurface(EquipmentShape shape, int x, int y, int z, boolean moving, boolean batchTower,
            boolean includeFinishedPipework) {
        if (!drawing) throw new IllegalStateException("A dedicated server keeps no surfaces");
        var g = geometry(shape);
        var out = new ArrayList<Polygon>();
        var cell = new Cell(x, y, z);
        for (var facet : g.facetsIn(cell))
            if ((moving || facet.part() < 0) && (!batchTower || !towerShell(shape, facet))
                    && (includeFinishedPipework || facet.finish() == null)) g.mesh.cell(facet, x, y, z, out);
        return out;
    }

    /** Total area of the vessel's facets with every nozzle unconnected, m²: what the cells' surface pieces must add up to. */
    static double facetArea(EquipmentShape shape) {
        return geometry(shape).mesh.area() + nozzleArea(shape);
    }

    /** The area a chunk draws at {@code detail} with every nozzle unconnected, m²: no moving part, no batched tower shell. */
    static double chunkArea(EquipmentShape shape, RenderDetail detail) {
        var g = geometry(shape, detail);
        double total = 0;
        for (var facet : g.mesh.facets()) if (facet.part() < 0 && !towerShell(shape, facet)) total += Mesh.area(facet.positions());
        for (int k = 0; k < g.nozzleCells.size(); k++) total += g.nozzle(k, 0).area();
        return total;
    }

    /** Area of the nozzles drawn unconnected, m². */
    static double nozzleArea(EquipmentShape shape) {
        var g = geometry(shape);
        double total = 0;
        for (int k = 0; k < g.nozzleCells.size(); k++) total += g.nozzle(k, 0).area();
        return total;
    }

    /** The code of the {@code j}-th nozzle reaching a cell. */
    private static int code(long codes, int j) {
        return (int) (codes >>> (CODE_BITS * j) & 127);
    }

    /** The cell a key stands for: a body key stands for the first body cell of its class along the axis. */
    private static int[] cell(CellKey key) {
        var g = geometry(key.shape());
        int[] c = {key.x(), key.y(), key.z()};
        if (c[g.axial] <= CellKey.BODY) c[g.axial] = g.representatives[CellKey.BODY - c[g.axial]];
        return c;
    }

    private static boolean run(boolean[][][] filled, boolean[][][] used, int x0, int x1, int y0, int y1, int z0, int z1) {
        for (int a = x0; a < x1; a++)
            for (int b = y0; b < y1; b++)
                for (int c = z0; c < z1; c++)
                    if (!filled[a][b][c] || used[a][b][c]) return false;
        return true;
    }

    private static Geometry geometry(EquipmentShape shape) {
        // A large column holds tens of thousands of facets (about 750 bytes each): the cache is bounded by facets too.
        return GEOMETRIES.computeIfAbsent(shape, Geometry::new);
    }

    /** Lazily built visual finish, keyed by the installed mount set. Never participates in server collision/layout. */
    public static InstrumentWiring.Drawing instrumentWiring(EquipmentShape shape,Set<String> installed,RenderDetail detail){return instrumentWiring(shape,installed,detail,java.util.Collections.nCopies(shape.nozzles().size(),0));}
    public static int nozzleCode(EquipmentShape shape,Cell cell,int nozzle,long codes){var reaching=geometry(shape).reaching(cell);for(int k=0;k<reaching.length;k++)if(reaching[k]==nozzle)return code(codes,k);return 0;}
    private record WiringKey(Set<String> installed,List<Integer> codes){WiringKey{installed=Set.copyOf(installed);codes=List.copyOf(codes);}}
    public static InstrumentWiring.Drawing instrumentWiring(EquipmentShape shape,Set<String> installed,RenderDetail detail,List<Integer> codes){
        if(codes.size()!=shape.nozzles().size())throw new IllegalArgumentException("One size code per nozzle");
        var g=geometry(shape,detail);
        if(g.instruments.probes().isEmpty())return InstrumentWiring.Drawing.EMPTY;
        var key=new WiringKey(installed,codes);
        return g.wiring.computeIfAbsent(key,k->{var carriers=new ArrayList<>(g.mesh.facets().stream().filter(f->f.part()<0).map(Mesh::whole).toList());for(int n=0;n<g.nozzles.size();n++)for(var f:g.nozzle(n,k.codes().get(n)).facets())carriers.add(Mesh.whole(f));var plan=shape.kind()==EquipmentShape.Kind.EXCHANGER?EquipmentInstruments.build(shape,carriers,g.unit):g.instruments;return InstrumentWiring.build(shape,carriers,g.services,plan,k.installed(),detail);});
    }
    /** Per-shape tables (facet directions, head rings, plate and saddle layout), the static mesh, nozzles and layout. */
    private static final class Geometry {
        private final BoundedCache<WiringKey,InstrumentWiring.Drawing> wiring=new BoundedCache<>(16);
        private final EquipmentShape shape;
        private final Transform transform;
        private final int n, contact;
        /** Index (0 x, 1 y, 2 z) of the box coordinate that runs along the vessel's axis. */
        private final int axial;
        /** Body texture class of each row of cells along the axis (-1: not a body row), and the first row of each class. */
        private int[] bodyClasses, representatives;
        /** The shell's radius, and its outside's (a column's cladding; the shell's for a drum). */
        private final double axis, radius, outer, apothemFactor, ground, plateLength;
        /** A column's access structure, or null; a unit's parts, or null. */
        private final ColumnStructure column;
        private final ProcessUnit unit;
        /**
         * Box columns (x, z) a column's ladders pass through: their cells differ row by row, so they never share a body key.
         * Filled from the facets from {@link #irregularFrom} on, with the facets by cell.
         */
        private final Set<Long> irregularColumns = new HashSet<>();
        private int irregularFrom = Integer.MAX_VALUE;
        /** The facets reaching each cell, in mesh order. */
        private final Map<Cell, List<Facet>> facetsByCell = new HashMap<>();
        /** Outer radii (vertex) of a saddle's top plate and a skirt's base ring; a saddle's half width across the axis. */
        private final double saddleRadius, ringRadius, saddleLateral;
        /**
         * A skirt's port: centre height and radius at its largest (0: none), and the band of rows its skirt facets' pieces
         * round it take, drawn in its bottom outlet's mesh with the hole at the pipe's size ({@link #skirtPort}).
         */
        private final double openingHeight, openingRadius, portLow, portHigh;
        /**
         * The way the port faces, frame x and z ({@link EquipmentShape#SIDES}[{@link EquipmentShape#outlet}]: the front,
         * -z, unless turned, owner request 2026-10-25), and the shell vertex it is centred on.
         */
        private final int portX, portZ, portVertex;
        /**
         * A skirt is hollow: drawn on both faces, with its bottom head (a column's bare, under its cladding), its outlet
         * line and a floor plate inside (owner report 2026-10-16; a column's too, owner request 2026-10-16). Its slots, from
         * {@code slotLow} to {@code slotHigh} (0: none), are one facet wide and centred on the three of the shell vertices
         * at frame +x, +z, -x and -z its port leaves free: the left, the back and the right for a port at the front.
         */
        private final boolean hollow;
        private final double slotLow, slotHigh, innerRadius;
        /** Its interior cells let skylight through: a hollow skirt or a unit's open one ({@link ShapeRasterizer#skylight}). */
        private final boolean skylight;
        /** A drum's manway and a lying drum's boot, or null. */
        private final @Nullable Manway manway;
        private final EquipmentShape.@Nullable Boot boot;
        private final double[] normalCos, normalSin, vertexCos, vertexSin, saddles;
        /** Each head's rings, {height over the tangent line, radius}, and its meridian lengths to them: the top head's (clad on a column) and the bottom head's (bare). */
        private final double[][] rings, bottomRings;
        private final double[] meridian, bottomMeridian;
        private final Mesh mesh;
        private final EquipmentServices.Plan services;
        private final EquipmentSigns.Plan signs;
        private final EquipmentInstruments.Plan instruments;
        private final RenderDetail detail;
        private final List<EquipmentShape.Nozzle> nozzles;
        private final List<Set<Cell>> nozzleCells = new ArrayList<>();
        /** The nozzles reaching each cell, in nozzle order. */
        private final Map<Cell, int[]> reaching = new HashMap<>();
        /** Additional finish coverage for nozzles with authored pipework. No bore codes are needed for these runs. */
        private final Map<Integer, Set<Cell>> finishCells = new HashMap<>();
        private final Map<Cell, int[]> extraFinishSlots = new HashMap<>();
        private final Map<Integer, Mesh> nozzleMeshes = new ConcurrentHashMap<>();
        private final List<Port> ports = new ArrayList<>();
        private final List<Shaft> shafts = new ArrayList<>();
        /** The FE terminal cell, inside the service case behind its FE gland; null without one. */
        private final Cell terminal;
        /** A fluid converter's Forge fluid port; null without one. */
        private final ForgePort forgePort;
        /** A solid fire's item inlet and ash outlet; null without them. */
        private final ItemPort itemInlet, ashOutlet;
        private final Layout layout;
        private final Cell fluidCell;
        /** One node cell per registration: the fluid cell, or each heat side's first inlet cell (batch 2026-10-27-heat-exchanger-design). */
        private final List<Cell> fluidCells;
        /** The layout's {@link ShapeRasterizer#legacyStamp}, 0 until first asked. */
        private volatile long legacyStamp;

        Geometry(EquipmentShape shape) { this(shape, RenderDetail.NORMAL); }
        Geometry(EquipmentShape shape, RenderDetail detail) {
            this.shape = shape;
            this.detail = detail;
            mesh = new Mesh(detail).equipment();
            transform = shape.transform();
            mesh.transform(transform);
            unit = shape.designed() ? ProcessUnit.of(shape) : null;
            // A unit has no vessel: its design draws and fills its body ({@link #inVessel}), so the shell's tables keep the
            // fewest facets. A machine's size is its power in kW, and the vessel rule on it gave a 400 MW generator 942,480
            // shell facets and 235,620 head bands, 198 MB of tables (lane fixes 0.25.0).
            n = detail.sides(unit != null ? MIN_UNIT_FACETS : shape.facets());
            axis = shape.axis();
            radius = shape.radius();
            outer = shape.outerRadius();
            column = shape.column() ? new ColumnStructure(shape) : null;
            var along = transform.direction(new double[]{0, 1, 0});
            axial = along[0] != 0 ? 0 : along[1] != 0 ? 1 : 2;
            // A lying vessel's frame has the ground below it at x = -support (world y = 0).
            ground = -shape.support();
            apothemFactor = DeterministicMath.cos(Math.PI / n);
            normalCos = new double[n];
            normalSin = new double[n];
            vertexCos = new double[n + 1];
            vertexSin = new double[n + 1];
            for (int i = 0; i < n; i++) {
                double mid = (i + .5) * 2 * Math.PI / n;
                normalCos[i] = DeterministicMath.cos(mid);
                normalSin[i] = DeterministicMath.sin(mid);
            }
            for (int i = 0; i <= n; i++) {
                double angle = 2 * Math.PI * (i % n) / n;
                vertexCos[i] = DeterministicMath.cos(angle);
                vertexSin[i] = DeterministicMath.sin(angle);
            }
            rings = rings(outer, shape.outerHeadDepth());
            meridian = meridian(rings);
            // Inside a skirt the bottom head is bare: a column's cladding ends at the bottom tangent line.
            bottomRings = rings(radius, shape.headDepth());
            bottomMeridian = meridian(bottomRings);
            double chord = 2 * radius * DeterministicMath.sin(Math.PI / n), circumference = n * chord;
            plateLength = circumference / Math.max(1, Math.round(circumference / PLATE_LENGTH));
            // Saddles cradle the shell vertices within half the contact angle of the bottom vertex (n/2, angle π, towards the ground).
            contact = (int) Math.round(n * EquipmentShape.SADDLE_CONTACT_DEGREES / 720);
            saddleRadius = radius + EquipmentShape.PLATE / apothemFactor;
            saddleLateral = saddleRadius * vertexSin[contact];
            ringRadius = radius + EquipmentShape.BASE_RING / apothemFactor;
            saddles = shape.saddleCentres();
            openingHeight = shape.openingHeight();
            openingRadius = shape.openingRadius();
            portLow = Math.max(EquipmentShape.PLATE, openingHeight - openingRadius - EquipmentShape.PORT_COLLAR - .05);
            portHigh = openingHeight + openingRadius + EquipmentShape.PORT_COLLAR + .05;
            int[] side = EquipmentShape.SIDES[shape.outlet()];
            portX = side[0] == 0 ? side[1] : 0;
            portZ = side[0] == 2 ? side[1] : 0;
            // Vertex n/4 lies at frame +z; the front's -z at 3n/4, each turn a quarter on.
            portVertex = Math.floorMod(3 * n / 4 + shape.outlet() * n / 4, n);
            hollow = shape.skirt();
            innerRadius = radius - EquipmentShape.SKIRT_WALL / apothemFactor;
            double slotTop = Math.min(shape.bottomTangent() - .2, .4 + 1.6);
            boolean slots = hollow && shape.diameter() >= 1 && slotTop - .4 >= .4;
            slotLow = slots ? .4 : 0;
            slotHigh = slots ? slotTop : 0;
            nozzles = shape.nozzles();
            manway = shape.manway();
            boot = shape.bootPlace();

            if (unit != null) {
                // The design's facets one for one: those from its irregular index on cross its body rows (a tank's stair).
                // Drawn once at this detail (finding E11): a floating-roof tank keeps the drawing for its client-drawn parts.
                var drawn = unit.drawing(detail);
                mesh.include(drawn.mesh);
                irregularFrom = unit.irregularFrom;
                if (drawing && unit.floating != null) floatingDrawing = drawn;
            } else {
                build();
                if (shape.skirt()) skirtBase();
                if (shape.skirt() && shape.drum()) junction();
                if (boot != null) boot();
                if (manway != null) manway.draw(mesh);
                for (double c : saddles) saddle(c);
            }
            skylight = unit != null ? unit.openSkirt : hollow;
            if (column != null) {
                var ladders = new Mesh(detail);
                ladders.transform(transform);
                column.build(mesh, ladders, nozzles);
                irregularFrom = mesh.facets().size();
                mesh.facets().addAll(ladders.facets());
            }
            services=detail==RenderDetail.NORMAL?EquipmentServices.build(shape,mesh,unit):EquipmentServices.build(shape,mesh,unit,geometry(shape).services);
            if(!services.polygons().isEmpty()) {
                irregularFrom=Math.min(irregularFrom,mesh.facets().size());
                mesh.transform(Transform.IDENTITY);
                for(var polygon:services.polygons())mesh.include(polygon);
                mesh.transform(transform);
            }
            // Safety sign plates (batch 2026-12-01-equipment-visual-refinements, S-A), placed against the parts and the service cases.
            signs=detail==RenderDetail.NORMAL?EquipmentSigns.build(shape,mesh,unit,services):geometry(shape).signs;
            if(!signs.polygons().isEmpty()) {
                irregularFrom=Math.min(irregularFrom,mesh.facets().size());
                mesh.transform(Transform.IDENTITY);
                for(var polygon:signs.polygons())mesh.include(polygon);
                mesh.transform(transform);
            }
            if(detail!=RenderDetail.NORMAL)instruments=geometry(shape).instruments;
            else if(shape.kind()==EquipmentShape.Kind.DRUM||shape.kind()==EquipmentShape.Kind.TANK||shape.kind()==EquipmentShape.Kind.SPHERE||shape.kind()==EquipmentShape.Kind.DESALTER||shape.kind()==EquipmentShape.Kind.EXCHANGER||shape.kind()==EquipmentShape.Kind.SHELL_BOILER||shape.kind()==EquipmentShape.Kind.KETTLE&&shape.steamService()) {
                var carriers=new ArrayList<>(mesh.facets().stream().filter(f->f.part()<0).map(Mesh::whole).toList());
                for(int k=0;k<nozzles.size();k++)for(var facet:nozzle(k,0).facets())carriers.add(Mesh.whole(facet));
                instruments=EquipmentInstruments.build(shape,carriers,unit);
            }else instruments=new EquipmentInstruments.Plan(List.of(),List.of());
            if (detail != RenderDetail.NORMAL) {
                // Reuse every physical decision, including maximum nozzle reach and registration cells.
                var physical = geometry(shape);
                reaching.putAll(physical.reaching);
                nozzleCells.addAll(physical.nozzleCells);
                ports.addAll(physical.ports);
                shafts.addAll(physical.shafts);
                terminal = physical.terminal;
                forgePort = physical.forgePort;
                itemInlet = physical.itemInlet;
                ashOutlet = physical.ashOutlet;
                layout = physical.layout;
                fluidCell = physical.fluidCell;
                fluidCells = physical.fluidCells;
                return;
            }
            // Every nozzle takes the pipe's size. Reservoir ports and a mover's suction/discharge also join the engine.
            var byCell = new HashMap<Cell, List<Integer>>();
            for (int k = 0; k < nozzles.size(); k++) {
                var nozzle = nozzles.get(k);
                var cells = new HashSet<Cell>();
                // Every cell the largest pipe's nozzle reaches: a nozzle takes any pipe.
                int largestCode = PipeSizes.code(PipeSizes.MAX_OUTSIDE);
                var root = unit != null ? unit.nozzleRoots.get(k) : null;
                // A keepFootprint root takes no cells: the nozzle's cells and packed bore slot come from its root-less largest neck.
                var largest = root != null && root.keepFootprint() ? buildNozzle(k, largestCode, null) : nozzle(k, largestCode);
                for (var facet : largest.facets()) cells(facet, cells);
                nozzleCells.add(Set.copyOf(cells));
                for (var cell : cells) byCell.computeIfAbsent(cell, c -> new ArrayList<>()).add(k);
                var face = nozzle.face();
                var inner = transform.point(new double[]{face[0] - nozzle.direction()[0] * .01, face[1] - nozzle.direction()[1] * .01, face[2] - nozzle.direction()[2] * .01});
                var out = transform.direction(nozzle.direction());
                ports.add(new Port(new Cell(floor(inner[0]), floor(inner[1]), floor(inner[2])), (int) out[0], (int) out[1], (int) out[2], nozzle.role().port, k));
            }
            Cell box = null;
            if (unit != null) {
                for (var end : unit.shaftEnds()) {
                    var face = end.face();
                    var direction = new double[3];
                    direction[end.axis()] = end.sign();
                    var inner = transform.point(new double[]{face[0] - direction[0] * .01, face[1] - direction[1] * .01, face[2] - direction[2] * .01});
                    var out = transform.direction(direction);
                    shafts.add(new Shaft(new Cell(floor(inner[0]), floor(inner[1]), floor(inner[2])), (int) out[0], (int) out[1], (int) out[2], end.role(),
                            (int) Math.round(32 * end.radius())));
                }
            }
            // Every FE port is the service case's (K-A, batch 2026-12-01-equipment-visual-refinements; as a fired heater's was,
            // batch 2026-11-09-furnace-fuel-power): the cell inside the case behind its FE gland, which stands 0.04 m out of the
            // case's side.
            if (services.power() != null) {
                var p = services.power();
                int[][] normals = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
                var n = normals[p.face()];
                box = new Cell(floor(p.x() - .1 * n[0]), floor(p.y() - .1 * n[1]), floor(p.z() - .1 * n[2]));
            }
            terminal = box;
            ForgePort forge = null;
            if (unit != null && unit.forgePort != null) {
                var p = unit.forgePort;
                var inner = transform.point(new double[]{p[0] - p[3] * .01, p[1] - p[4] * .01, p[2] - p[5] * .01});
                var out = transform.direction(new double[]{p[3], p[4], p[5]});
                forge = new ForgePort(new Cell(floor(inner[0]), floor(inner[1]), floor(inner[2])), (int) Math.round(out[0]), (int) Math.round(out[1]), (int) Math.round(out[2]));
            }
            forgePort = forge;
            itemInlet = unit == null ? null : itemPort(unit.itemInlet);
            ashOutlet = unit == null ? null : itemPort(unit.ashOutlet);
            for (var entry : byCell.entrySet()) {
                if (entry.getValue().size() > KEYED_NOZZLES)
                    throw new IllegalStateException(entry.getValue().size() + " nozzles reach cell " + entry.getKey() + " of " + shape + ": a key carries " + KEYED_NOZZLES);
                reaching.put(entry.getKey(), entry.getValue().stream().mapToInt(Integer::intValue).toArray());
            }
            classify();
            Cell node;
            List<Cell> sides = null;
            if (HeatSides.unit(shape.kind()) != null && shape.fluidDevice()) {
                // A heat unit's sides each register at their first inlet's cell; the first side's is the fluid cell.
                sides = HeatSides.of(shape).stream().map(definition -> ports.stream().filter(port -> nozzles.get(port.nozzle()).role() == definition.inlet())
                        .findFirst().orElseThrow(() -> new IllegalStateException("A heat side needs an inlet nozzle: " + definition.side())).cell()).toList();
                // A kettle's shell registers after its sides, at its pool's node (W7).
                if (HeatSides.pool(shape.kind())) {
                    if (unit == null || unit.fluidPoint == null) throw new IllegalStateException("A kettle needs its pool's node");
                    var low = transform.point(unit.fluidPoint);
                    var all = new ArrayList<>(sides);all.add(new Cell(floor(low[0]), floor(low[1]), floor(low[2])));sides = List.copyOf(all);
                }
                // A fired heater's burners register after its coils, at their FUEL nozzle's cell (batch 2026-11-09-furnace-fuel-power).
                if (HeatSides.burners(shape.kind())) {
                    var fuel = ports.stream().filter(port -> nozzles.get(port.nozzle()).role() == HeatSides.BURNER_ROLE).findFirst()
                            .orElseThrow(() -> new IllegalStateException("A fired heater needs its fuel nozzle")).cell();
                    if (sides.contains(fuel)) throw new IllegalStateException("A fired heater's fuel nozzle shares a coil's node cell");
                    var all = new ArrayList<>(sides);all.add(fuel);sides = List.copyOf(all);
                }
                node = sides.getFirst();
            } else if (shape.drum()) {
                var low = shape.orientation().horizontal()
                        ? transform.point(new double[]{axis - radius + .01, (shape.bottomTangent() + shape.topTangent()) / 2, axis})
                        : transform.point(new double[]{axis, shape.bottomTangent() - shape.headDepth() + .01, axis});
                node = new Cell(floor(low[0]), floor(low[1]), floor(low[2]));
            } else if (shape.kind().mover() || shape.kind() == EquipmentShape.Kind.EJECTOR) {
                // A steam ejector registers at its suction's cell, as a mover does (batch 2026-11-10-steam-ejector-flow).
                node = ports.stream().filter(port -> nozzles.get(port.nozzle()).role() == EquipmentShape.Role.SUCTION)
                        .findFirst().orElseThrow(() -> new IllegalStateException("A mover needs a suction nozzle")).cell();
            } else if (shape.kind() == EquipmentShape.Kind.STEAM_TURBINE) {
                // A turbine registers at its steam inlet's cell (W3, reading A37), as a mover at its suction's.
                node = ports.stream().filter(port -> nozzles.get(port.nozzle()).role() == EquipmentShape.Role.STEAM)
                        .findFirst().orElseThrow(() -> new IllegalStateException("A turbine needs a steam inlet")).cell();
            } else if (shape.kind().primeMover()) {
                // A prime mover (batch 2026-11-10-prime-movers) registers its fuel void at its FUEL nozzle's cell, then a gas
                // turbine's steam coil at its FEEDWATER nozzle's cell.
                node = ports.stream().filter(port -> nozzles.get(port.nozzle()).role() == EquipmentShape.Role.FUEL)
                        .findFirst().orElseThrow(() -> new IllegalStateException("A prime mover needs its fuel nozzle")).cell();
                var all = new ArrayList<Cell>();all.add(node);
                for (var port : ports) if (nozzles.get(port.nozzle()).role() == EquipmentShape.Role.FEEDWATER) {
                    if (all.contains(port.cell())) throw new IllegalStateException("A steam coil's water nozzle shares the fuel's cell");
                    all.add(port.cell());break;
                }
                sides = List.copyOf(all);
            } else if (shape.kind() == EquipmentShape.Kind.FLARE_STACK) {
                // A flare registers its tip at its vent gas inlet's cell (batch 2026-11-09-flare-stack), as the burners at their fuel's.
                node = ports.stream().filter(port -> nozzles.get(port.nozzle()).role() == EquipmentShape.Role.FLARE_GAS)
                        .findFirst().orElseThrow(() -> new IllegalStateException("A flare needs its gas inlet")).cell();
            } else if (shape.kind() == EquipmentShape.Kind.BATCH_STILL) {
                // A batch still (batch 2026-11-09-batch-distiller, W3) registers its pot at its lowest inside point, then its
                // condenser's water side at its WATER_INLET, its DISTILLATE and VENT outlets and its burners at their nozzles' cells.
                if (unit == null || unit.fluidPoint == null) throw new IllegalStateException("A batch still needs its pot's node");
                var low = transform.point(unit.fluidPoint);
                node = new Cell(floor(low[0]), floor(low[1]), floor(low[2]));
                var all = new ArrayList<Cell>();all.add(node);
                for (var role : STILL_DEVICES)
                    for (var port : ports) if (nozzles.get(port.nozzle()).role() == role) {
                        if (all.contains(port.cell())) throw new IllegalStateException("A batch still's " + role + " nozzle shares a device's cell");
                        all.add(port.cell());break;
                    }
                sides = List.copyOf(all);
            } else if (unit != null && unit.fluidPoint != null) {
                var low = transform.point(unit.fluidPoint);
                node = new Cell(floor(low[0]), floor(low[1]), floor(low[2]));
            } else node = null;
            fluidCell = node;
            fluidCells = sides != null ? sides : node == null ? List.of() : List.of(node);
            layout = buildLayout();
            if (!drawing) {
                mesh.facets().clear();
                facetsByCell.clear();
                nozzleMeshes.clear();
            }
        }

        /** A head's rings from its tangent line (k = 0) to its apex: {height over the line, radius} at equal latitude steps. */
        private double[][] rings(double r, double depth) {
            int bands = detail.bands(unit != null ? MIN_UNIT_FACETS / 4 : shape.bands());
            var out = new double[bands + 1][];
            for (int k = 0; k <= bands; k++) {
                double phi = Math.PI / 2 * k / bands;
                out[k] = new double[]{depth * DeterministicMath.sin(phi), k == bands ? 0 : r * DeterministicMath.cos(phi)};
            }
            return out;
        }

        /** Meridian distance from the tangent line to each head ring, measured between facet centre lines. */
        private double[] meridian(double[][] rings) {
            var out = new double[rings.length];
            for (int k = 0; k + 1 < rings.length; k++) {
                double dh = rings[k + 1][0] - rings[k][0], dr = (rings[k][1] - rings[k + 1][1]) * apothemFactor;
                out[k + 1] = out[k] + Math.sqrt(dh * dh + dr * dr);
            }
            return out;
        }

        /** The nozzles reaching a cell, in nozzle order. */
        int[] reaching(Cell cell) {
            return reaching.getOrDefault(cell, NONE);
        }

        int[] finishReaching(Cell cell) {
            var slots = extraFinishSlots.get(cell);
            return slots != null ? slots : reaching(cell);
        }

        private void registerFinishCoverage(Map<EquipmentShape.Role, Set<Cell>> pipework) {
            for (int index = 0; index < nozzles.size(); index++) {
                var role = nozzles.get(index).role();
                var cells = pipework.remove(role);
                if (cells == null) continue;
                if (nozzles.stream().filter(nozzle -> nozzle.role() == role).count() != 1)
                    throw new IllegalStateException("Pipework needs one nozzle for " + role + " on " + shape);
                for (var cell : cells) {
                    if (Arrays.binarySearch(reaching(cell), index) >= 0) continue;
                    var slots = finishReaching(cell);
                    if (slots.length >= Integer.SIZE / 2)
                        throw new IllegalStateException("Too many nozzle finish slots in " + cell + " of " + shape);
                    var extended = Arrays.copyOf(slots, slots.length + 1);
                    extended[slots.length] = index;
                    extraFinishSlots.put(cell, extended);
                }
                cells.addAll(nozzleCells.get(index));
                finishCells.put(index, Set.copyOf(cells));
            }
            if (!pipework.isEmpty()) throw new IllegalStateException("Missing pipework nozzle " + pipework.keySet() + " on " + shape);
        }

        private static final int[] NONE = new int[0];

        /**
         * The shell, the skirt (less its port's band, which its bottom outlet draws at the pipe's size) and the heads. A
         * column's shell and top head are clad: the cladding stands {@link EquipmentShape#INSULATION} out from the shell, in
         * aluminium panels, its lower edge closed over the skirt at the bottom tangent line.
         */
        private void build() {
            double yB = shape.bottomTangent(), yT = shape.topTangent(), plate = EquipmentShape.PLATE;
            boolean clad = column != null;
            var up = new double[]{0, 1, 0};
            var courses = new Uv(new double[]{axis, yB, axis}, up, 0, clad ? Material.CLADDING.period() : 2 * COURSE);
            var skirtTiles = new Uv(new double[]{axis, yB, axis}, up, 0, SUPPORT_TILE);
            var centre = new double[]{axis, (yB + yT) / 2, axis};
            var round = new Radial(new double[]{axis, 0, axis}, up);
            double chord = 2 * outer * DeterministicMath.sin(Math.PI / n);
            for (int i = 0; i < n; i++) {
                double[] a = shell(i, 0), b = shell(i + 1, 0);
                double[] tangent = unit(b[0] - a[0], 0, b[2] - a[2]);
                // Arc length runs counter-clockwise seen from the top head, leftwards seen from outside: u runs against it.
                var plates = new Uv(a, neg(tangent), -i * chord, clad ? Material.CLADDING.period() : plateLength);
                mesh.add(List.of(shell(i, yB), shell(i + 1, yB), shell(i + 1, yT), shell(i, yT)), centre, round, clad ? Material.CLADDING : Material.SHELL, plates, courses);
                if (clad) mesh.flat(List.of(ring(i, yB), ring(i + 1, yB), shell(i + 1, yB), shell(i, yB)), new double[]{0, -1, 0}, Material.CLADDING);
                if (shape.skirt()) {
                    if (portFacet(i)) {
                        skirtFace(mesh, i, plate, portLow, 0);
                        skirtFace(mesh, i, portHigh, yB, 0);
                    } else skirtFace(mesh, i, plate, yB, 0);
                    if (hollow) slotEdges(i);
                }
                for (int side = 0; side < 2; side++) {
                    double base = side == 0 ? yB : yT, sign = side == 0 ? -1 : 1;
                    double[][] h = side == 0 ? bottomRings : rings;
                    double[] m = side == 0 ? bottomMeridian : meridian;
                    var apex = new double[]{axis, base, axis};
                    var spheroid = new Spheroid(apex, up, h[0][1], h[h.length - 1][0]);
                    for (int k = 0; k < h.length - 1; k++) {
                        var polygon = new ArrayList<double[]>(4);
                        polygon.add(head(h, i, k, base, sign));
                        polygon.add(head(h, i + 1, k, base, sign));
                        polygon.add(head(h, i + 1, k + 1, base, sign));
                        if (h[k + 1][1] > 0) polygon.add(head(h, i, k + 1, base, sign));
                        // v runs from the tangent line weld (sprite top) to the apex (bottom), once over the head.
                        double[] outer = lerp(head(h, i, k, base, sign), head(h, i + 1, k, base, sign), .5);
                        double[] inner = lerp(head(h, i, k + 1, base, sign), head(h, i + 1, k + 1, base, sign), .5);
                        var towardsTangent = unit(outer[0] - inner[0], outer[1] - inner[1], outer[2] - inner[2]);
                        mesh.add(polygon, apex, spheroid, Material.HEAD, plates, new Uv(outer, towardsTangent, -m[k], m[h.length - 1]));
                    }
                }
            }
        }

        /**
         * Skirt facet {@code i} from {@code y0} to {@code y1}, its outer face and a hollow skirt's inner face (seen through
         * the port and the slots), less a port hole of radius {@code port} (0: none) and a slot where they reach it, into
         * {@code m}: the vessel's mesh, or the bottom outlet's at a pipe size for the port's band.
         */
        private void skirtFace(Mesh m, int i, double y0, double y1, double port) {
            if (y1 <= y0) return;
            double yB = shape.bottomTangent(), yT = shape.topTangent(), apothem = radius * apothemFactor;
            var up = new double[]{0, 1, 0};
            double[] a = shell(i, 0), b = shell(i + 1, 0), tangent = unit(b[0] - a[0], 0, b[2] - a[2]);
            double chord = 2 * outer * DeterministicMath.sin(Math.PI / n);
            var skirtU = new Uv(a, neg(tangent), -i * chord, plateLength / 2);
            var skirtTiles = new Uv(new double[]{axis, yB, axis}, up, 0, SUPPORT_TILE);
            var centre = new double[]{axis, (yB + yT) / 2, axis};
            for (var piece : skirtFacet(i, radius, apothem, y0, y1, port)) m.add(piece, centre, new Radial(new double[]{axis, 0, axis}, up), Material.SUPPORT, skirtU, skirtTiles);
            if (!hollow) return;
            var beyond = new double[]{axis + 2 * radius * normalCos[i], yB / 2, axis + 2 * radius * normalSin[i]};
            for (var piece : skirtFacet(i, innerRadius, apothem - EquipmentShape.SKIRT_WALL, y0, y1, port))
                m.add(piece, beyond, new Inward(new double[]{axis, 0, axis}, up), Material.SUPPORT, skirtU, skirtTiles);
        }

        /** Whether the port at its largest reaches skirt facet {@code i}: its band is drawn with the bottom outlet. */
        private boolean portFacet(int i) {
            return openingRadius > 0 && hole(i, radius * apothemFactor, openingRadius + EquipmentShape.PORT_COLLAR) != null;
        }

        /**
         * Skirt facet {@code i} from {@code y0} to {@code y1}, its vertices at radius {@code r} (its plane at {@code apothem}
         * from the axis), less a port hole of radius {@code port} (0: none) and a slot where they reach it.
         */
        private List<List<double[]>> skirtFacet(int i, double r, double apothem, double y0, double y1, double port) {
            var normal = new double[]{normalCos[i], 0, normalSin[i]};
            List<List<double[]>> pieces = List.of(List.of(vertex(i, r, y0), vertex(i + 1, r, y0), vertex(i + 1, r, y1), vertex(i, r, y1)));
            var hole = port > 0 ? hole(i, apothem, port) : null;
            if (hole != null) pieces = cut(pieces, hole, normal);
            var slot = slot(i, r);
            if (slot != null) pieces = cut(pieces, slot, normal);
            return pieces;
        }

        private static List<List<double[]>> cut(List<List<double[]>> pieces, List<double[]> hole, double[] normal) {
            var out = new ArrayList<List<double[]>>();
            for (var piece : pieces) out.addAll(subtract(piece, hole, normal));
            return out;
        }

        /**
         * The port's hole of radius {@code port} on the plane of skirt facet {@code i} at {@code apothem} from the axis, or
         * null when it does not reach that facet: the circle around the port's horizontal axis (towards {@link #portX},
         * {@link #portZ}), projected along that axis onto the facet. A 32-gon whose edges stay outside the circle, so no
         * plate lies inside it. Across the port runs the direction a quarter turn back from it (frame +x for the front's -z).
         */
        private List<double[]> hole(int i, double apothem, double port) {
            double facing = normalCos[i] * portX + normalSin[i] * portZ;
            if (facing < .3) return null;
            int ux = -portZ, uz = portX;
            double across = normalCos[i] * ux + normalSin[i] * uz, v0 = vertexCos[i] * ux + vertexSin[i] * uz, v1 = vertexCos[i + 1] * ux + vertexSin[i + 1] * uz;
            double low = Math.min(v0, v1) * radius, high = Math.max(v0, v1) * radius;
            if (high < -port || low > port) return null;
            int sides = 32;
            double vertexRadius = port / DeterministicMath.cos(Math.PI / sides);
            var hole = new ArrayList<double[]>(sides);
            for (int j = 0; j < sides; j++) {
                double angle = 2 * Math.PI * j / sides, x = vertexRadius * DeterministicMath.cos(angle), y = openingHeight + vertexRadius * DeterministicMath.sin(angle);
                double out = (apothem - x * across) / facing;
                hole.add(new double[]{axis + x * ux + out * portX, y, axis + x * uz + out * portZ});
            }
            return hole;
        }

        /** The part {s0, s1} of skirt facet {@code i} (0 at vertex i, 1 at vertex i + 1) a slot takes, or null. */
        private double[] slotSpan(int i) {
            if (slotHigh <= 0) return null;
            if (slotVertex(i)) return new double[]{0, .5};
            if (slotVertex(i + 1)) return new double[]{.5, 1};
            return null;
        }

        /** Whether a slot is centred on shell vertex {@code v}: the quarter vertices but the port's. */
        private boolean slotVertex(int v) {
            v = Math.floorMod(v, n);
            return v % (n / 4) == 0 && v != portVertex;
        }

        /** The slot's rectangle on skirt facet {@code i} at vertex radius {@code r}, or null. */
        private List<double[]> slot(int i, double r) {
            var span = slotSpan(i);
            if (span == null) return null;
            double[] a0 = vertex(i, r, slotLow), b0 = vertex(i + 1, r, slotLow), a1 = vertex(i, r, slotHigh), b1 = vertex(i + 1, r, slotHigh);
            return List.of(lerp(a0, b0, span[0]), lerp(a0, b0, span[1]), lerp(a1, b1, span[1]), lerp(a1, b1, span[0]));
        }

        /** A slot's cut edges through the skirt plate on facet {@code i}: its sill, its head, and its jamb where the slot ends on this facet. */
        private void slotEdges(int i) {
            var span = slotSpan(i);
            if (span == null) return;
            for (double y : new double[]{slotLow, slotHigh}) {
                var edge = List.of(lerp(vertex(i, radius, y), vertex(i + 1, radius, y), span[0]), lerp(vertex(i, radius, y), vertex(i + 1, radius, y), span[1]),
                        lerp(vertex(i, innerRadius, y), vertex(i + 1, innerRadius, y), span[1]), lerp(vertex(i, innerRadius, y), vertex(i + 1, innerRadius, y), span[0]));
                mesh.flat(edge, new double[]{0, y == slotLow ? 1 : -1, 0}, Material.SUPPORT);
            }
            // The jamb stands where the slot ends inside this facet (s = 0.5); the facet's other end is the slot's middle.
            double s = span[0] == 0 ? span[1] : span[0];
            var jamb = List.of(lerp(vertex(i, radius, slotLow), vertex(i + 1, radius, slotLow), s), lerp(vertex(i, radius, slotHigh), vertex(i + 1, radius, slotHigh), s),
                    lerp(vertex(i, innerRadius, slotHigh), vertex(i + 1, innerRadius, slotHigh), s), lerp(vertex(i, innerRadius, slotLow), vertex(i + 1, innerRadius, slotLow), s));
            var along = sub(vertex(i + 1, radius, 0), vertex(i, radius, 0));
            // It faces into the slot: towards vertex i when the slot holds vertex i, the plate lying towards vertex i + 1.
            mesh.flat(jamb, span[0] == 0 ? neg(along) : along, Material.SUPPORT);
        }

        /** Vertex {@code i} of a skirt face at radius {@code r} and axial position {@code y}, in the vessel frame. */
        private double[] vertex(int i, double r, double y) {
            return new double[]{axis + r * vertexCos[i], y, axis + r * vertexSin[i]};
        }

        /**
         * A skirt's port round its outlet line of radius {@code line}, at the line's size (owner requests 2026-10-16: the
         * port follows the line; 2026-10-21: "Skirt hole needs to adapt to the size of the pipe to max 1m"): the skirt
         * facets' pieces in the port's band with the hole cut to the line's radius and {@link EquipmentShape#PORT_CLEARANCE},
         * and the sleeve through the plate round it, its bore that wide, its collar {@link EquipmentShape#PORT_COLLAR}
         * thick, closed at its inner end (inside the skirt the sleeve's tube is hidden).
         */
        private void skirtPort(Mesh m, double line) {
            var f = openingFrame();
            double apothem = radius * apothemFactor, port = EquipmentShape.portRadius(2 * line), rim = port + EquipmentShape.PORT_COLLAR;
            double outer = radius + 1 / 16.0, back = apothem - .12;
            for (int i = 0; i < n; i++) if (portFacet(i)) skirtFace(m, i, portLow, portHigh, port);
            int sides = Math.max(16, PipeSizes.sides(2 * rim));
            m.prism(f, rim, back, outer, sides, Material.SUPPORT);
            m.bore(f, port, back, outer, sides, Material.SUPPORT);
            m.annulus(f, port, rim, outer, sides, 1, Material.SUPPORT);
            m.annulus(f, port, rim, back, sides, -1, Material.SUPPORT);
        }

        /** The port's frame: along its line out of the skirt, its reference across it as {@link #hole} runs. */
        private Frame openingFrame() {
            return new Frame(new double[]{axis, openingHeight, axis}, new double[]{portX, 0, portZ}, new double[]{-portZ, 0, portX});
        }

        /** A skirt's foot: the plate under it and its base ring, the ring's top and rim, and the anchor chairs. */
        private void skirtBase() {
            double plate = EquipmentShape.PLATE;
            var centre = new double[]{axis, plate / 2, axis};
            var round = new Radial(new double[]{axis, 0, axis}, new double[]{0, 1, 0});
            var bottom = new ArrayList<double[]>(n);
            for (int i = 0; i < n; i++) bottom.add(rim(i, 0));
            mesh.add(bottom, centre, FLAT, Material.SUPPORT, null, null);
            if (hollow) {
                // A hollow skirt's floor: the base plate's top inside the skirt plate.
                var floor = new ArrayList<double[]>(n);
                for (int i = 0; i < n; i++) floor.add(vertex(i, innerRadius, plate));
                mesh.add(floor, new double[]{axis, 0, axis}, FLAT, Material.SUPPORT, null, null);
            }
            for (int i = 0; i < n; i++) {
                mesh.add(List.of(rim(i, plate), rim(i + 1, plate), ring(i + 1, plate), ring(i, plate)), centre, FLAT, Material.SUPPORT, null, null);
                mesh.add(List.of(rim(i, 0), rim(i + 1, 0), rim(i + 1, plate), rim(i, plate)), centre, round, Material.SUPPORT, null, null);
            }
            int chairs = shape.anchorChairs();
            double apothem = radius * apothemFactor, depth = EquipmentShape.BASE_RING, half = EquipmentShape.CHAIR / 2;
            double low = plate, high = plate + EquipmentShape.CHAIR;
            for (int k = 0; k < chairs; k++) {
                int i = chairFacet(k, chairs);
                // A box on the ring against shell facet i: corners at radial r and tangential t from the axis.
                double[] in0 = chair(i, apothem, -half), in1 = chair(i, apothem, half);
                double[] out0 = chair(i, apothem + depth, -half), out1 = chair(i, apothem + depth, half);
                var middle = chair(i, apothem + depth / 2, 0);
                middle[1] = (low + high) / 2;
                mesh.add(List.of(at(out0, low), at(out1, low), at(out1, high), at(out0, high)), middle, FLAT, Material.SUPPORT, null, null);
                mesh.add(List.of(at(in0, high), at(out0, high), at(out1, high), at(in1, high)), middle, FLAT, Material.SUPPORT, null, null);
                mesh.add(List.of(at(in0, low), at(out0, low), at(out0, high), at(in0, high)), middle, FLAT, Material.SUPPORT, null, null);
                mesh.add(List.of(at(in1, low), at(out1, low), at(out1, high), at(in1, high)), middle, FLAT, Material.SUPPORT, null, null);
            }
        }

        /**
         * Where a drum's skirt meets its bottom head (owner request 2026-10-16; photo survey EQUIPMENT_DETAILS_PHOTO_SURVEY.md,
         * section B): the skirt-to-head weld under a bare steel band standing 0.02 m proud round the bottom tangent line, and
         * the skirt's vent sleeves 0.25 m under it, two (four from 1.25 m) on the diagonals clear of the opening and the
         * slots, which let out what gathers under the head.
         */
        private void junction() {
            double yB = shape.bottomTangent(), band = .1, rOut = radius + .02 / apothemFactor;
            var f = new Frame(new double[]{axis, yB - band / 2, axis}, new double[]{0, 1, 0}, new double[]{1, 0, 0});
            mesh.prism(f, rOut, 0, band, n, Material.FLANGE);
            mesh.annulus(f, radius, rOut, 0, n, -1, Material.FLANGE);
            mesh.annulus(f, radius, rOut, band, n, 1, Material.FLANGE);
            int vents = shape.diameter() >= 1.25 ? 4 : 2;
            double apothem = radius * apothemFactor, r = VENT / 2, bore = r - .015;
            for (int k = 0; k < vents; k++) {
                double angle = Math.PI / 4 + k * 2 * Math.PI / vents;
                int i = Math.floorMod((int) Math.round(angle * n / (2 * Math.PI) - .5), n);
                var normal = new double[]{normalCos[i], 0, normalSin[i]};
                var v = new Frame(new double[]{axis + apothem * normalCos[i], yB - .25, axis + apothem * normalSin[i]}, normal, new double[]{0, 1, 0});
                mesh.prism(v, r, -.03, .05, 8, Material.SUPPORT);
                mesh.annulus(v, bore, r, .05, 8, 1, Material.SUPPORT);
                mesh.bore(v, bore, -.03, .05, 8, Material.SUPPORT);
                mesh.annulus(v, 0, bore, -.03, 8, 1, Material.OPENING);
            }
        }

        /**
         * A lying drum's boot (photo survey A): its shell from inside the drum's down to its tangent line and its 2:1
         * bottom head, under the drum's axis at its station.
         */
        private void boot() {
            double rb = boot.diameter() / 2, top = Math.sqrt(Math.max(0, radius * radius - rb * rb)) * apothemFactor - .03, tangent = radius + boot.length();
            int sides = detail.sides(Math.max(12, 4 * (int) Math.ceil(.75 * Math.PI * boot.diameter())));
            var f = new Frame(new double[]{axis, boot.station(), axis}, new double[]{-1, 0, 0}, new double[]{0, 0, 1});
            var radial = new Radial(f.origin(), f.axis());
            double period = Material.SHELL.period(), chord = 2 * rb * DeterministicMath.sin(Math.PI / sides);
            var along = new Uv(f.along(top), f.axis(), 0, period);
            double fade = Math.min(.25, Math.max(.10, .45 * rb));
            for (int i = 0; i < sides; i++) {
                double a0 = 2 * Math.PI * i / sides, a1 = 2 * Math.PI * (i + 1) / sides;
                var top0 = f.at(a0, rb, top);
                var top1 = f.at(a1, rb, top);
                double d0 = bootContactDepth(top0[2] - axis), d1 = bootContactDepth(top1[2] - axis);
                var root0 = f.at(a0, rb, d0);
                var root1 = f.at(a1, rb, d1);
                var lit0 = f.at(a0, rb, d0 + fade);
                var lit1 = f.at(a1, rb, d1 + fade);
                var around = new Uv(top0, neg(unit(sub(top1, top0))), -i * chord, period);
                // Split the original plane at the barrel and at the end of the shadow. Keep the overlap and the UVs.
                double slope = (d1 - d0) / (top1[2] - top0[2]);
                var contact = new Contact(radial, root0, new double[]{-1 / fade, 0, -slope / fade});
                mesh.add(List.of(top0, top1, root1, root0), f.origin(), contact, Material.SHELL, around, along);
                mesh.add(List.of(root0, root1, lit1, lit0), f.origin(), contact, Material.SHELL, around, along);
                mesh.add(List.of(lit0, lit1, f.at(a1, rb, tangent), f.at(a0, rb, tangent)), f.origin(), radial, Material.SHELL, around, along);
            }
            mesh.head(f, rb, tangent, boot.diameter() / 4, sides, Material.HEAD);
        }

        /** Downward distance to the faceted barrel at a boot rim point. The two sides are mirror images. */
        private double bootContactDepth(double across) {
            double z = Math.abs(across);
            int side = n / 2 - 1 - (int) (DeterministicMath.asin(z / outer) * n / (2 * Math.PI));
            return (normalSin[side] * z - outer * apothemFactor) / normalCos[side];
        }

        /** Inside a lying drum's boot, at a frame point: its shell under the drum and its bottom head. */
        private boolean inBoot(double[] p) {
            if (boot == null) return false;
            double rb = boot.diameter() / 2, dy = p[1] - boot.station(), dz = p[2] - axis, across = dy * dy + dz * dz, down = axis - p[0], tangent = radius + boot.length();
            if (across > rb * rb || down < radius - .1) return false;
            if (down <= tangent) return true;
            double off = (down - tangent) / (boot.diameter() / 4);
            return off <= 1 && across <= rb * rb * (1 - off * off);
        }

        /**
         * The shell facet anchor chair {@code k} of {@code chairs} stands against. A drum's skirt is pierced on its axes (its
         * outlet's port on one, slots on the other three), so its chairs stand between them: chairs come in fours, so a
         * quarter turn of the port (owner request 2026-10-25) maps their set onto itself and they stay between the
         * piercings. A column's ladders come down on the diagonals, so its chairs keep to the axes.
         */
        private int chairFacet(int k, int chairs) {
            return shape.column() ? k * n / chairs : (2 * k + 1) * n / (2 * chairs);
        }

        /** Cross-section point at radial distance {@code r} along facet {@code i}'s normal and {@code t} along the facet. */
        private double[] chair(int i, double r, double t) {
            return new double[]{axis + r * normalCos[i] - t * normalSin[i], 0, axis + r * normalSin[i] + t * normalCos[i]};
        }

        /**
         * One saddle at an axial centre, in the vessel frame. A top plate wraps the shell over the contact arc; a web plate
         * under it and a rib at each horn stand on a base plate. Faces that touch another part are not drawn.
         */
        private void saddle(double c) {
            double plate = EquipmentShape.PLATE, rib = EquipmentShape.SADDLE_RIB, deck = ground + plate;
            double y0 = c - EquipmentShape.SADDLE_WIDTH / 2, y1 = c + EquipmentShape.SADDLE_WIDTH / 2;
            double w0 = c - EquipmentShape.SADDLE_WEB / 2, w1 = c + EquipmentShape.SADDLE_WEB / 2;
            int first = n / 2 - contact, last = n / 2 + contact;
            var axisPoint = new double[]{axis, c, axis};
            var lowest = new double[]{axis - radius, c, axis};
            var round = new Radial(new double[]{axis, 0, axis}, new double[]{0, 1, 0});
            // Top plate: outside faces (beside the web), axial ends and horn ends.
            for (int j = first; j < last; j++) {
                for (double[] span : new double[][]{{y0, w0}, {w1, y1}})
                    mesh.add(List.of(outer(j, span[0]), outer(j + 1, span[0]), outer(j + 1, span[1]), outer(j, span[1])), axisPoint, round, Material.SUPPORT, null, null);
                for (double y : new double[]{y0, y1})
                    mesh.add(List.of(ring(j, y), ring(j + 1, y), outer(j + 1, y), outer(j, y)), axisPoint, FLAT, Material.SUPPORT, null, null);
            }
            for (int j : new int[]{first, last})
                mesh.add(List.of(ring(j, y0), ring(j, y1), outer(j, y1), outer(j, y0)), lowest, FLAT, Material.SUPPORT, null, null);
            // Web: strips under the top plate between the ribs, on both faces.
            double webHalf = saddleLateral - rib;
            var webCentre = new double[]{deck, c, axis};
            for (double y : new double[]{w0, w1}) strips(chain(-webHalf, webHalf), y, deck, webCentre);
            // Ribs: from the deck up to the top plate, outside the web.
            for (int side = 0; side < 2; side++) {
                var edge = side == 0 ? chain(webHalf, saddleLateral) : chain(-saddleLateral, -webHalf);
                double[] horn = side == 0 ? edge.getFirst() : edge.getLast(), inner = side == 0 ? edge.getLast() : edge.getFirst();
                double sign = side == 0 ? 1 : -1;
                var ribCentre = new double[]{(deck + horn[0]) / 2, c, axis + sign * (saddleLateral - rib / 2)};
                mesh.add(List.of(new double[]{deck, y0, horn[2]}, new double[]{deck, y1, horn[2]}, at(horn, y1), at(horn, y0)), ribCentre, FLAT, Material.SUPPORT, null, null);
                for (double y : new double[]{y0, y1}) strips(edge, y, deck, ribCentre);
                for (double[] span : new double[][]{{y0, w0}, {w1, y1}})
                    mesh.add(List.of(new double[]{deck, span[0], inner[2]}, new double[]{deck, span[1], inner[2]}, at(inner, span[1]), at(inner, span[0])),
                            ribCentre, FLAT, Material.SUPPORT, null, null);
            }
            // Base plate: underside, four sides, and its top beside the web (the web and ribs cover the rest).
            double lateral = saddleLateral;
            var baseCentre = new double[]{ground + plate / 2, c, axis};
            double[][] corners = {{-lateral, y0}, {lateral, y0}, {lateral, y1}, {-lateral, y1}};
            var under = new ArrayList<double[]>(4);
            for (var corner : corners) under.add(new double[]{ground, corner[1], axis + corner[0]});
            mesh.add(under, baseCentre, FLAT, Material.SUPPORT, null, null);
            for (int e = 0; e < 4; e++) {
                double[] a = corners[e], b = corners[(e + 1) % 4];
                mesh.add(List.of(new double[]{ground, a[1], axis + a[0]}, new double[]{ground, b[1], axis + b[0]}, new double[]{deck, b[1], axis + b[0]},
                        new double[]{deck, a[1], axis + a[0]}), baseCentre, FLAT, Material.SUPPORT, null, null);
            }
            for (double[] span : new double[][]{{y0, w0}, {w1, y1}})
                mesh.add(List.of(new double[]{deck, span[0], axis - webHalf}, new double[]{deck, span[0], axis + webHalf}, new double[]{deck, span[1], axis + webHalf},
                        new double[]{deck, span[1], axis - webHalf}), baseCentre, FLAT, Material.SUPPORT, null, null);
            // Anchor bolts through the base plate, beside the web near each rib.
            double beside = (EquipmentShape.SADDLE_WEB + EquipmentShape.SADDLE_WIDTH) / 4;
            for (int s = -1; s <= 1; s += 2)
                for (int side = -1; side <= 1; side += 2)
                    mesh.cylinder(Frame.of(new double[]{0, c + s * beside, axis + side * (webHalf - .1)}, 0, 1), .03, deck, deck + .05, 6, Material.SUPPORT);
        }

        /**
         * The top plate's outer edge over lateral offsets [low, high] from the axis, as cross-section points (x, 0, z) in
         * order of decreasing z: its vertices within the range and the points where the range cuts it.
         */
        private List<double[]> chain(double low, double high) {
            var points = new ArrayList<double[]>();
            for (int j = n / 2 - contact; j < n / 2 + contact; j++) {
                double[] a = outer(j, 0), b = outer(j + 1, 0);
                double za = a[2] - axis, zb = b[2] - axis, top = Math.min(za, high), bottom = Math.max(zb, low);
                if (top <= bottom + EPS) continue;
                if (points.isEmpty()) points.add(lerp(a, b, (za - top) / (za - zb)));
                points.add(lerp(a, b, (za - bottom) / (za - zb)));
            }
            return points;
        }

        /** The faces at axial position {@code y} of the part between the deck and an edge: one strip under each edge segment. */
        private void strips(List<double[]> edge, double y, double deck, double[] centre) {
            for (int p = 0; p + 1 < edge.size(); p++) {
                double[] a = at(edge.get(p), y), b = at(edge.get(p + 1), y);
                mesh.add(List.of(new double[]{deck, y, a[2]}, new double[]{deck, y, b[2]}, b, a), centre, FLAT, Material.SUPPORT, null, null);
            }
        }

        /**
         * Nozzle {@code k} drawn at size {@code code} (0: unconnected, at its default size): a neck from under the vessel's
         * surface and a flange at the pipe's size whose face lies on the block face. The neck is the pipe's, whatever its
         * size, and meets the flange in a weld-neck hub (owner decision 2026-10-21: a 1 m pipe has a 1 m root). A neck on a
         * riser also has the riser and its elbow into the neck, all at the neck's size: a bottom outlet's from the head
         * above, with its skirt port round it (owner request 2026-10-16), or a desalter's oil outlet's from the crown below.
         * Built once per size.
         */
        Mesh nozzle(int k, int code) {
            return nozzleMeshes.computeIfAbsent(k * 128 + code,
                    key -> buildNozzle(k, code, unit != null ? unit.nozzleRoots.get(k) : null));
        }

        private Mesh buildNozzle(int k, int code, ProcessUnit.@Nullable NozzleRoot root) {
            var nozzle = nozzles.get(k);
            double od = code == 0 ? nozzle.defaultOd() : PipeSizes.outsideOf(code);
            var m = new Mesh(detail);
            m.transform(transform);
            var pipework = m.pipework();
            var dir = nozzle.direction();
            var ref = new double[3];
            ref[(nozzle.axis() + 1) % 3] = 1;
            var f = new Frame(nozzle.base(), dir, ref);
            double r = od / 2, flange = PipeSizes.flange(od) / 2, t = PipeSizes.flangeThickness(od), hub = PipeSizes.hub(od), length = nozzle.length();
            double hubR = PipeSizes.hubOutside(od) / 2;
            int sides = PipeSizes.sides(od);
            // A unit's fixed casting ends 0.01 m ahead of the nozzle base. Blend its root into the connected neck and
            // close the casting around a smaller neck; the outer neck and flange keep the pipe's size.
            double taper = length - t - hub, neckStart = 0;
            if (root != null) {
                var neck = root.material() == Material.PIPE ? pipework : m;
                double end = root.drawEnd(length, od);
                neck.frustum(f, root.radius(), r, root.drawStart(), end, sides, root.material());
                if (root.radius() > r && !root.keepFootprint())
                    neck.annulus(f, r, root.radius(), root.drawStart(), sides, 1, root.material());
                neckStart = end;
                taper = Math.max(taper, end);
            }
            // The neck's taper into the flange: a weld-neck hub.
            if (taper > neckStart) pipework.prism(f, r, neckStart, taper, sides, Material.PIPE);
            pipework.frustum(f, r, hubR, taper, length - t, sides, Material.PIPE);
            m.annulus(f, hubR, flange, length - t, sides, -1, Material.FLANGE);
            m.flangeBolts(f, od, hubR, flange, length - t, -1, Material.BOLT);
            m.prism(f, flange, length - t, length, sides, Material.FLANGE);
            if (code == 0 && root != null && root.openWhenUnconnected()) {
                double bore = .86 * r;
                m.annulus(f, bore, flange, length, sides, 1, Material.FLANGE);
                pipework.bore(f, bore, neckStart, length, sides, Material.OPENING);
                pipework.disc(f, bore, neckStart, sides, 1, Material.OPENING);
            } else {
                m.annulus(f, 0, flange, length, sides, 1, Material.FLANGE);
            }
            if (nozzle.hasRiser()) {
                // Back from the neck's start: a straight run, the elbow (bend radius 1 D of the line drawn) and the riser
                // into the vessel, a pipe's largest behind the neck's start: up into a head at its pole, or down into a
                // crown (owner request 2026-10-16: the line from the drum's bottom to its port follows the pipe; owner
                // decision 2026-10-21: a 1 m pipe has a 1 m root).
                int side = nozzle.riserSide();
                double bend = od, run = PipeSizes.MAX_OUTSIDE - bend, lift = nozzle.base()[1] + side * bend;
                var away = new double[]{0, -side, 0};
                pipework.prism(f, r, -run, 0, sides, Material.PIPE);
                var corner = new double[]{nozzle.base()[0] - dir[0] * run, lift, nozzle.base()[2] - dir[2] * run};
                pipework.torus(new Frame(corner, cross(away, neg(dir)), away), bend, r, 0, Math.PI / 2, 6, sides, Material.PIPE);
                var foot = new double[]{corner[0] - dir[0] * bend, lift, corner[2] - dir[2] * bend};
                pipework.prism(new Frame(foot, new double[]{0, side, 0}, dir), r, 0, side * (nozzle.riser() - lift), sides, Material.PIPE);
            }
            if (nozzle.hasRiser() && nozzle.riserSide() > 0 && hollow && openingRadius > 0) skirtPort(m, r);
            var sleeve = unit != null ? unit.sleeves.get(k) : null;
            if (sleeve != null) sleeve(m, f, sleeve, r);
            return m;
        }

        /**
         * A unit nozzle's sleeve through a closed skirt round its line of radius {@code line}, at the line's size (owner
         * decision 2026-10-21: "Skirt hole needs to adapt to the size of the pipe to max 1m"): the hole, the line's
         * clearance wider, dark just in front of the skirt; the sleeve's tube {@link EquipmentShape#PORT_COLLAR} thick from
         * behind the skirt's face round it to 0.05 m proud, its bore and its front face.
         */
        private static void sleeve(Mesh m, Frame f, ProcessUnit.Sleeve sleeve, double line) {
            double port = line + EquipmentShape.PORT_CLEARANCE, rim = port + EquipmentShape.PORT_COLLAR;
            double face = sleeve.radius() - sleeve.fromAxis() + .01, front = face + .05;
            double deep = Math.max(0, Math.sqrt(Math.max(0, sleeve.apothem() * sleeve.apothem() - rim * rim)) - .02 - sleeve.fromAxis());
            int sides = Math.max(16, PipeSizes.sides(2 * rim));
            m.prism(f, rim, Math.min(deep, face), front, sides, Material.SUPPORT);
            m.bore(f, port, face, front, sides, Material.SUPPORT);
            m.annulus(f, port, rim, front, sides, 1, Material.SUPPORT);
            m.annulus(f, line, port, face, sides, 1, Material.OPENING);
        }

        /**
         * Whether a frame point lies in nozzle {@code k} at size {@code code}: its neck, its flange, or a riser's line rising
         * from a vessel below with its elbow. A bottom outlet's riser stands inside its skirt, which holds its collision.
         */
        private boolean inNozzle(double[] p, int k, int code) {
            return inNozzle(p, k, code, 0);
        }

        /** {@link #inNozzle(double[], int, int)}, its lines of outside radius {@code least} at least. */
        private boolean inNozzle(double[] p, int k, int code, double least) {
            if (inNeck(p, k, code, least)) return true;
            var nozzle = nozzles.get(k);
            if (!nozzle.hasRiser() || nozzle.riserSide() > 0) return false;
            double od = code == 0 ? nozzle.defaultOd() : PipeSizes.outsideOf(code), radius = Math.max(od / 2, least), bend = od, run = PipeSizes.MAX_OUTSIDE - bend;
            var base = nozzle.base();
            var dir = nozzle.direction();
            int side = nozzle.riserSide();
            // The straight run back from the neck's start to the elbow.
            double s = (p[nozzle.axis()] - base[nozzle.axis()]) * nozzle.sign(), rho2 = 0;
            for (int a = 0; a < 3; a++) if (a != nozzle.axis()) rho2 += (p[a] - base[a]) * (p[a] - base[a]);
            if (s >= -run && s < 0 && rho2 <= radius * radius) return true;
            // The elbow: within the line's radius of its centre line, the quarter circle of radius bend about its corner.
            double cx = base[0] - dir[0] * run, cy = base[1] + side * bend, cz = base[2] - dir[2] * run;
            double qx = p[0] - cx, qy = p[1] - cy, qz = p[2] - cz;
            double along = qx * dir[0] + qz * dir[2], vertical = side * qy, across = qx * dir[2] - qz * dir[0];
            if (along <= 0 && vertical <= 0) {
                double rho = Math.sqrt(along * along + vertical * vertical) - bend;
                if (rho * rho + across * across <= radius * radius) return true;
            }
            // The riser, from the elbow's foot to its end in the vessel.
            double fx = cx - dir[0] * bend, fz = cz - dir[2] * bend, dx = p[0] - fx, dz = p[2] - fz;
            return dx * dx + dz * dz <= radius * radius && p[1] >= Math.min(cy, nozzle.riser()) && p[1] <= Math.max(cy, nozzle.riser());
        }

        /**
         * Whether a frame point lies in nozzle {@code k}'s neck or flange at size {@code code}, each of outside radius
         * {@code least} at least.
         */
        private boolean inNeck(double[] p, int k, int code, double least) {
            var nozzle = nozzles.get(k);
            double od = code == 0 ? nozzle.defaultOd() : PipeSizes.outsideOf(code);
            var base = nozzle.base();
            double s = (p[nozzle.axis()] - base[nozzle.axis()]) * nozzle.sign(), rho2 = 0;
            for (int a = 0; a < 3; a++) if (a != nozzle.axis()) rho2 += (p[a] - base[a]) * (p[a] - base[a]);
            double t = PipeSizes.flangeThickness(od), flange = PipeSizes.flange(od) / 2;
            double length = nozzle.length(), radius = Math.max(od / 2, least);
            flange = Math.max(flange, least);
            var root = unit != null ? unit.nozzleRoots.get(k) : null;
            if (root != null) {
                double end = root.end(length, od);
                if (s < (root.keepFootprint() ? root.start() : 0)) return false;
                if (s <= end) {
                    double r = Math.max(root.radiusAt(s, end, od), least);
                    return rho2 <= r * r;
                }
            }
            return s >= 0 && s <= length - t && rho2 <= radius * radius || s > length - t && s <= length && rho2 <= flange * flange;
        }

        private void cells(Facet facet, Set<Cell> out) {
            for (int x = floor(facet.min()[0] - EPS); x < ceil(facet.max()[0] + EPS); x++)
                for (int y = floor(facet.min()[1] - EPS); y < ceil(facet.max()[1] + EPS); y++)
                    for (int z = floor(facet.min()[2] - EPS); z < ceil(facet.max()[2] + EPS); z++)
                        if (piece(facet, x, y, z) != null) out.add(new Cell(x, y, z));
        }

        /**
         * Shell cells: every cell a facet or a nozzle reaches, a drum's fluid node, which carries its identity even where
         * nothing is drawn, every cell a ladder's climb zone reaches ({@link #climbCells}), and cells carrying explicitly
         * marked collision solids. The other cells inside the vessel are interior, including a hollow skirt's solid
         * cylinder, so nothing spawns or is placed inside it.
         */
        private Layout buildLayout() {
            int sx = shape.sizeX(), sy = shape.sizeY(), sz = shape.sizeZ();
            var facets = mesh.facets();
            var reached = new HashSet<Cell>();
            var pipework = new EnumMap<EquipmentShape.Role, Set<Cell>>(EquipmentShape.Role.class);
            for (int i = 0; i < facets.size(); i++) {
                var facet = facets.get(i);
                reached.clear();
                cells(facet, reached);
                if (facet.finish() != null) pipework.computeIfAbsent(facet.finish(), role -> new HashSet<>()).addAll(reached);
                for (var cell : reached) {
                    facetsByCell.computeIfAbsent(cell, c -> new ArrayList<>()).add(facet);
                    if (i >= irregularFrom) irregularColumns.add(column(cell.x(), cell.z()));
                }
            }
            registerFinishCoverage(pipework);
            var cells = new HashSet<>(facetsByCell.keySet());
            for (var nozzle : nozzleCells) cells.addAll(nozzle);
            if (fluidCell != null) cells.add(fluidCell);
            climbCells(cells);
            if (unit != null) for (var solid : unit.shellSolids) solidCells(solid, cells);
            var shellCells = new ArrayList<Cell>();
            var interiorCells = new ArrayList<Cell>();
            if(shape.kind().coolingTower()) {
                // Towers have no closed process volume. Visit only the cells that carry drawing or collision.
                shellCells.addAll(cells.stream().filter(c->c.x()>=0&&c.x()<sx&&c.y()>=0&&c.y()<sy&&c.z()>=0&&c.z()<sz)
                    .sorted(java.util.Comparator.comparingInt(Cell::x).thenComparingInt(Cell::y).thenComparingInt(Cell::z)).toList());
                return new Layout(shape,shellCells,List.of());
            }
            for (int x = 0; x < sx; x++)
                for (int y = 0; y < sy; y++)
                    for (int z = 0; z < sz; z++) {
                        var cell = new Cell(x, y, z);
                        if (cells.contains(cell)) shellCells.add(cell);
                        else {
                            var p = transform.local(new double[]{x + .5, y + .5, z + .5});
                            if (unit != null ? unit.filled(p) : inVessel(p)) interiorCells.add(cell);
                        }
                    }
            return new Layout(shape, shellCells, interiorCells);
        }

        /** Place a carrier cell if the solid fills a voxel at the same resolution used for block collision. */
        private void solidCells(ProcessUnit.Solid solid, Set<Cell> out) {
            // The frame turns by quarter turns and translates by whole blocks, preserving the sample lattice.
            var min = solid.min();
            var max = solid.max();
            for (int x = floor(min[0]); x < ceil(max[0]); x++)
                for (int y = floor(min[1]); y < ceil(max[1]); y++)
                    for (int z = floor(min[2]); z < ceil(max[2]); z++) {
                        var p = transform.point(new double[]{x + .5, y + .5, z + .5});
                        var cell = new Cell(floor(p[0]), floor(p[1]), floor(p[2]));
                        if (!out.contains(cell) && samplesSolid(solid, x, y, z)) out.add(cell);
                    }
        }

        private static boolean samplesSolid(ProcessUnit.Solid solid, int x, int y, int z) {
            int s = SOLID_RESOLUTION;
            var point = new double[3];
            for (int a = 0; a < s; a++) {
                point[0] = x + (a + .5) / s;
                for (int b = 0; b < s; b++) {
                    point[1] = y + (b + .5) / s;
                    for (int c = 0; c < s; c++) {
                        point[2] = z + (c + .5) / s;
                        if (solid.contains(point)) return true;
                    }
                }
            }
            return false;
        }

        /** A column's or a heater's ladders; none on other shapes. */
        List<Access.Climb> climbs() {
            return column != null ? column.climbs() : unit != null ? unit.ladders() : List.of();
        }

        /**
         * The cells a ladder's climb zone reaches: Minecraft asks the block at a player's feet whether it is a ladder, so
         * every cell where a climbing player can stand is a shell cell, drawn or not (below a cage nothing is drawn in
         * front of the rungs). The footprint is the zone's rectangle; a cell counts when the rectangle meets its square.
         */
        private void climbCells(Set<Cell> out) {
            int sx = shape.sizeX(), sy = shape.sizeY(), sz = shape.sizeZ();
            for (var climb : climbs()) {
                var corners = climb.footprint();
                double[][] box = new double[4][];
                double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z0 = Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
                for (int k = 0; k < 4; k++) {
                    box[k] = transform.point(new double[]{corners[k][0], 0, corners[k][1]});
                    x0 = Math.min(x0, box[k][0]);
                    x1 = Math.max(x1, box[k][0]);
                    z0 = Math.min(z0, box[k][2]);
                    z1 = Math.max(z1, box[k][2]);
                }
                double y0 = transform.point(new double[]{climb.x(), climb.base() - .1, climb.z()})[1], y1 = transform.point(new double[]{climb.x(), climb.top(), climb.z()})[1];
                for (int x = Math.max(0, floor(x0)); x < Math.min(sx, ceil(x1)); x++)
                    for (int z = Math.max(0, floor(z0)); z < Math.min(sz, ceil(z1)); z++) {
                        if (!meets(box, x, z)) continue;
                        for (int y = Math.max(0, floor(Math.min(y0, y1))); y < Math.min(sy, ceil(Math.max(y0, y1))); y++) out.add(new Cell(x, y, z));
                    }
            }
        }

        /** Whether the convex quadrilateral {@code q} (box x, z in [0] and [2], in order round it) meets the unit square at (x, z): separating axes. */
        private static boolean meets(double[][] q, int x, int z) {
            double[][] square = {{x, z}, {x + 1, z}, {x + 1, z + 1}, {x, z + 1}};
            double[][] quad = new double[4][];
            int[] order = {0, 1, 3, 2};
            for (int k = 0; k < 4; k++) quad[k] = new double[]{q[order[k]][0], q[order[k]][2]};
            for (var polygon : new double[][][]{square, quad})
                for (int k = 0; k < 4; k++) {
                    double nx = polygon[(k + 1) % 4][1] - polygon[k][1], nz = polygon[k][0] - polygon[(k + 1) % 4][0];
                    double a0 = Double.MAX_VALUE, a1 = -Double.MAX_VALUE, b0 = Double.MAX_VALUE, b1 = -Double.MAX_VALUE;
                    for (var p : square) {
                        a0 = Math.min(a0, p[0] * nx + p[1] * nz);
                        a1 = Math.max(a1, p[0] * nx + p[1] * nz);
                    }
                    for (var p : quad) {
                        b0 = Math.min(b0, p[0] * nx + p[1] * nz);
                        b1 = Math.max(b1, p[0] * nx + p[1] * nz);
                    }
                    if (a1 <= b0 + 1e-9 || b1 <= a0 + 1e-9) return false;
                }
            return true;
        }

        List<Facet> facetsIn(Cell cell) {
            return facetsByCell.getOrDefault(cell, List.of());
        }

        /** A facet's piece in cell {@code from}, drawn by another cell where {@code from} draws nothing. */
        record Piece(Facet facet, Cell from) {}

        private volatile @Nullable Map<Cell, List<Piece>> finePieces;

        /**
         * A {@link RenderDetail#FINE} geometry's chunk pieces by the shell cell that draws them, as {@link #chunkSurface}
         * takes them (no moving part, no batched tower shell): each facet's piece in a shell cell is that cell's; its piece
         * in a cell that is no shell cell goes to a shell cell beside it the facet also reaches, else to any shell cell
         * beside it. A piece with no shell cell beside it is not drawn.
         */
        Map<Cell, List<Piece>> finePieces() {
            var out = finePieces;
            if (out != null) return out;
            var drawn = new HashSet<>(layout.shell());
            var pieces = new HashMap<Cell, List<Piece>>();
            var reached = new HashSet<Cell>();
            int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (var facet : mesh.facets()) {
                if (facet.part() >= 0 || facet.finish() != null || towerShell(shape, facet)) continue;
                reached.clear();
                cells(facet, reached);
                for (var cell : reached) {
                    Cell to = drawn.contains(cell) ? cell : null;
                    for (int pass = 0; pass < 2 && to == null; pass++)
                        for (var s : steps) {
                            var next = new Cell(cell.x() + s[0], cell.y() + s[1], cell.z() + s[2]);
                            if (drawn.contains(next) && (pass == 1 || reached.contains(next))) {
                                to = next;
                                break;
                            }
                        }
                    if (to != null) pieces.computeIfAbsent(to, k -> new ArrayList<>()).add(new Piece(facet, cell));
                }
            }
            finePieces = out = Map.copyOf(pieces);
            return out;
        }

        private volatile List<Moving> moving;

        /** What {@link #FACTS} keeps of this geometry. */
        Facts facts() {
            return new Facts(layout, ports, shafts, fluidCell, fluidCells, terminal, forgePort, itemInlet, ashOutlet, nozzleCells, skylight, unit != null && unit.floating != null, roof(), services, signs, instruments);
        }

        /** The unit's moving parts, cut and gathered once (the client asks for them as it meets the unit). */
        List<Moving> moving() {
            var out = moving;
            if (out != null) return out;
            var parts = new ArrayList<Moving>();
            var motions = unit != null ? unit.motions() : List.<ProcessUnit.Motion>of();
            boolean fanTower = shape.kind() == EquipmentShape.Kind.INDUCED_DRAFT_COOLING_TOWER;
            var byPart = new ArrayList<List<Facet>>();
            for (int k = 0; k < motions.size(); k++) byPart.add(new ArrayList<>());
            for (var facet : mesh.facets()) if (facet.part() >= 0) byPart.get(facet.part()).add(facet);
            for (int k = 0; k < motions.size(); k++) {
                var motion = motions.get(k).in(transform);
                var pivot = motion.pivot();
                var polygons = new ArrayList<Polygon>();
                double reach = fanTower ? whole(byPart.get(k), pivot, polygons) : cut(mesh, byPart.get(k), pivot, polygons);
                parts.add(new Moving(motion, List.copyOf(polygons), reach));
            }
            return moving = List.copyOf(parts);
        }

        /** A tower fan's facets whole, relative to {@code origin}, into {@code out}; their farthest point from it. */
        private static double whole(List<Facet> facets, double[] origin, List<Polygon> out) {
            double reach = 0;
            for (var facet : facets) {
                var polygon = Mesh.whole(facet);
                var p = polygon.positions().clone();
                for (int i = 0; i < p.length; i += 3) {
                    for (int a = 0; a < 3; a++) p[i + a] -= origin[a];
                    reach = Math.max(reach, Math.sqrt(p[i] * p[i] + p[i + 1] * p[i + 1] + p[i + 2] * p[i + 2]));
                }
                out.add(new Polygon(p, polygon.uvs(), polygon.normals(), polygon.material(), polygon.pipework()));
            }
            return reach;
        }

        /**
         * The polygons of {@code facets} (of {@code source}) cut at the cell grid as the chunk mesh cuts them, relative to
         * {@code origin}, into {@code out}; their farthest point from it.
         */
        private double cut(Mesh source, List<Facet> facets, double[] origin, List<Polygon> out) {
            double reach = 0;
            var pieces = new ArrayList<Polygon>();
            var reached = new HashSet<Cell>();
            for (var facet : facets) {
                // The cells the chunk mesh cuts the facet into (a facet in a cell face belongs to the cell on its inner
                // side): a piston rod's end lying on a block face was lost from the moving rod (2026-10-18).
                reached.clear();
                cells(facet, reached);
                for (var cell : reached) {
                    pieces.clear();
                    source.cell(facet, cell.x(), cell.y(), cell.z(), pieces);
                    for (var piece : pieces) {
                        var p = piece.positions().clone();
                        for (int i = 0; i < p.length; i += 3) {
                            p[i] += cell.x() - origin[0];
                            p[i + 1] += cell.y() - origin[1];
                            p[i + 2] += cell.z() - origin[2];
                            reach = Math.max(reach, Math.sqrt(p[i] * p[i] + p[i + 1] * p[i + 1] + p[i + 2] * p[i + 2]));
                        }
                        out.add(new Polygon(p, piece.uvs(), piece.normals(), piece.material(), piece.pipework()));
                    }
                }
            }
            return reach;
        }

        private volatile List<Polygon> blanketValve;
        private List<Polygon> blanketValve(){
            var result=blanketValve;if(result!=null)return result;
            var place=BlanketValveGeometry.of(shape);if(place==null)return blanketValve=List.of();
            var accessory=new Mesh(detail);place.build(accessory);
            var polygons=new ArrayList<Polygon>();cut(accessory,accessory.facets(),new double[3],polygons);
            return blanketValve=List.copyOf(polygons);
        }
        private final Map<Integer,List<Polygon>> reliefValves=new ConcurrentHashMap<>();
        private List<Polygon> reliefValve(int axis,int sign){
            return reliefValves.computeIfAbsent(axis<0?-1:axis*2+(sign>0?1:0),k->{
                var place=ReliefValveGeometry.of(shape,axis,sign);if(place==null)return List.of();
                var accessory=new Mesh(detail);place.build(accessory,.45);
                var polygons=new ArrayList<Polygon>();cut(accessory,accessory.facets(),new double[3],polygons);
                return List.copyOf(polygons);
            });
        }
        private volatile List<Polygon> tankGauge;
        private List<Polygon> tankGauge(){
            var result=tankGauge;if(result!=null)return result;
            var accessory=new Mesh(detail);accessory.transform(transform);
            TankGaugeGeometry.draw(accessory,GaugePlace.of(shape));
            var polygons=new ArrayList<Polygon>();cut(accessory,accessory.facets(),new double[3],polygons);
            return tankGauge=List.copyOf(polygons);
        }
        private volatile Floating floating;
        /** A floating-roof tank's drawing at this detail, kept from the layout until {@link #floating} cuts it; null otherwise. */
        private volatile ProcessUnit floatingDrawing;
        private volatile Roof roof;

        /** A floating-roof tank's roof in the box, from its layout (no surfaces); null for any other shape. */
        @Nullable Roof roof() {
            var out = roof;
            if (out != null || unit == null || unit.floating == null || unit.roofPlan == null) return out;
            var f = unit.floating;
            var plan = unit.roofPlan;
            var centre = transform.point(plan.centre());
            return roof = new Roof(centre[0], centre[2], plan.radius(), plan.inner(), f.deck(), plan.pontoon(), f.landed(), f.top(),
                    transform.point(f.pivot()), transform.direction(f.along()), f.length(), f.floor());
        }

        /** A floating-roof tank's client-drawn parts in the box, drawn and cut once; null for any other shape. */
        @Nullable Floating floating() {
            var out = floating;
            if (out != null || unit == null || unit.floating == null) return out;
            // The drawing the layout made (E11), released once its parts are cut; drawn afresh where none was kept.
            var kept = floatingDrawing;
            var drawn = kept != null ? kept : unit.drawing(detail);
            var f = drawn.floating;
            var pivot = transform.point(f.pivot());
            var roof = new ArrayList<Polygon>();
            var ladder = new ArrayList<Polygon>();
            for (var part : List.of(drawn.roof, drawn.ladder)) {
                var m = new Mesh(detail);
                m.transform(transform);
                m.include(part);
                cut(m, m.facets(), part == drawn.roof ? new double[3] : pivot, part == drawn.roof ? roof : ladder);
            }
            var glass = transform.point(new double[]{f.glass()[0], 0, f.glass()[1]});
            floatingDrawing = null;
            return floating = new Floating(List.copyOf(roof), List.copyOf(ladder), f.landed(), f.top(), f.deck(), pivot, transform.direction(f.along()),
                    transform.direction(f.axis()), f.length(), f.runway(), new double[]{glass[0], glass[2]}, f.glassLow(), f.glassHigh(), transform.direction(f.facing()), f.floor());
        }

        /** Body rows along the axis and their texture classes: rows wholly in the cylinder, clear of supports, opening and nozzles. */
        /** The item port at a design's mark (a frame point on the open face and its outward normal), or null for none. */
        private @Nullable ItemPort itemPort(double @Nullable [] p) {
            if (p == null) return null;
            var inner = transform.point(new double[]{p[0] - p[3] * .01, p[1] - p[4] * .01, p[2] - p[5] * .01});
            var out = transform.direction(new double[]{p[3], p[4], p[5]});
            return new ItemPort(new Cell(floor(inner[0]), floor(inner[1]), floor(inner[2])), (int) Math.round(out[0]), (int) Math.round(out[1]), (int) Math.round(out[2]));
        }

        private void classify() {
            int cells = axial == 1 ? shape.sizeY() : axial == 0 ? shape.sizeX() : shape.sizeZ();
            double yB = shape.bottomTangent();
            bodyClasses = new int[cells];
            var classes = new HashMap<Integer, Integer>();
            var firstRows = new ArrayList<Integer>();
            for (int a = 0; a < cells; a++) {
                bodyClasses[a] = -1;
                var probe = new double[3];
                probe[axial] = a + .5;
                double low = transform.local(probe)[1] - .5;
                if (!body(low)) continue;
                // Rows of one class share geometry and the texture phase: region (skirt or shell) and course pair; a
                // design's class is its own.
                int signature = unit != null ? unit.bodyClass(low) : (low < yB ? 0 : 4) + Math.floorMod((int) Math.round(low) - floor(yB), 4);
                Integer known = classes.get(signature);
                if (known == null) {
                    known = firstRows.size();
                    classes.put(signature, known);
                    firstRows.add(a);
                }
                bodyClasses[a] = known;
            }
            representatives = firstRows.stream().mapToInt(Integer::intValue).toArray();
        }

        /**
         * Whether the frame rows [low, low + 1) lie wholly in the cylindrical shell or skirt, clear of every special part
         * (a column's: the cladding's lower edge, its flashing rings, and its platforms with their manways).
         */
        private boolean body(double low) {
            double high = low + 1, start = shape.skirt() ? 1 : shape.bottomTangent(), half = EquipmentShape.SADDLE_WIDTH / 2;
            // A design's body rows are its own ({@link ProcessUnit#bodyRows}): a tank's plain shell courses, clear of its nozzles.
            if (unit != null) return unit.bodyClass(low) >= 0 && clearOfNozzles(low, high);
            if (low < start - EPS || high > shape.topTangent() + EPS) return false;
            if (column != null) {
                double yB = shape.bottomTangent();
                if (low < yB + 1 - EPS && high > yB - 1 + EPS) return false;
                for (double y : column.flashingHeights()) if (low < y + ColumnStructure.FLASHING + EPS && high > y - EPS) return false;
                for (var span : column.platformSpans()) if (low < span[1] + EPS && high > span[0] - EPS) return false;
            }
            for (double centre : saddles) if (low < centre + half + EPS && high > centre - half - EPS) return false;
            if (openingRadius > 0 && low < openingHeight + openingRadius + .1 && high > openingHeight - openingRadius - .1) return false;
            if (slotHigh > 0 && low < slotHigh + EPS && high > slotLow - EPS) return false;
            // A drum's skirt meets its head under a band, with vents below it; a drum's manway and a boot take rows of their own.
            if (shape.skirt() && shape.drum() && low < shape.bottomTangent() + .1 + EPS && high > shape.bottomTangent() - .35 - EPS) return false;
            if (manway != null) {
                var m = manway.box();
                if (low < m[4] + EPS && high > m[1] - EPS) return false;
            }
            if (boot != null && low < boot.station() + boot.diameter() / 2 + .05 + EPS && high > boot.station() - boot.diameter() / 2 - .05 - EPS) return false;
            // A hollow skirt shows its bottom head in the rows it reaches.
            if (hollow && high > shape.bottomTangent() - shape.headDepth() - EPS && low < shape.bottomTangent() + EPS) return false;
            return clearOfNozzles(low, high);
        }

        /** Whether the frame rows [low, high) are clear of every nozzle's neck, flange and riser. */
        private boolean clearOfNozzles(double low, double high) {
            for (var nozzle : nozzles) {
                double reach = PipeSizes.flange(PipeSizes.MAX_OUTSIDE) / 2, y0, y1;
                if (nozzle.axis() == 1) {
                    y0 = Math.min(nozzle.base()[1], nozzle.face()[1]);
                    y1 = Math.max(nozzle.base()[1], nozzle.face()[1]);
                } else {
                    y0 = nozzle.base()[1] - reach;
                    y1 = nozzle.base()[1] + reach;
                    if (nozzle.hasRiser()) {
                        y0 = Math.min(y0, nozzle.riser());
                        y1 = Math.max(y1, nozzle.riser());
                    }
                }
                if (low < y1 + EPS && high > y0 - EPS) return false;
            }
            return true;
        }

        int bodyClass(int a) {
            return a >= 0 && a < bodyClasses.length ? bodyClasses[a] : -1;
        }

        /**
         * Whether a box point lies in the solid, the nozzles reaching its cell drawn at {@code codes} ({@link #cellCodes}), each of
         * outside radius {@code least} at least. The collision boxes take a neck thinner than their grid's spacing as wide as
         * reaches its samples ({@link ProcessUnit#MIN_TUBE_COLLISION_RADIUS}): on a cell's middle it would fall between them, and
         * a player would pass through the line. What asks for room ({@link #drawn}) reads the necks as drawn, 0.
         */
        boolean inside(double x, double y, double z, long codes, double least) {
            var p = transform.local(new double[]{x, y, z});
            if (solid(p)) return true;
            var reaching = reaching(new Cell(floor(x), floor(y), floor(z)));
            for (int k = 0, j = 0; k < nozzles.size(); k++) {
                boolean keyed = j < reaching.length && reaching[j] == k;
                if (inNozzle(p, k, keyed ? code(codes, j) : 0, least)) return true;
                if (keyed) j++;
            }
            return false;
        }

        /** Inside the solid without its nozzles, at a frame point: the vessel, a column's access structure, a unit's parts, a manway. */
        private boolean solid(double[] p) {
            return services.inside(transform.point(p)) || inVessel(p) || column != null && column.inside(p) || unit != null && unit.inside(p) || manway != null && manway.inside(p);
        }

        /** Inside the vessel and its supports, at a frame point: what the interior cells fill. A unit has no vessel. */
        private boolean inVessel(double[] p) {
            return unit == null && (inBody(p) || shape.skirt() && inSkirtBase(p) || saddles.length > 0 && inSaddle(p) || inBoot(p));
        }

        private boolean inBody(double[] p) {
            double rc = circumradius(p[1]);
            return rc > 0 && inPolygon(p, rc);
        }

        /** Inside the regular N-gon of circumradius {@code r} around the axis, in cross-section. */
        private boolean inPolygon(double[] p, double r) {
            double apothem = r * apothemFactor, px = p[0] - axis, pz = p[2] - axis;
            for (int i = 0; i < n; i++) if (px * normalCos[i] + pz * normalSin[i] > apothem) return false;
            return true;
        }

        private boolean inSkirtBase(double[] p) {
            double plate = EquipmentShape.PLATE;
            if (p[1] < 0 || p[1] > plate + EquipmentShape.CHAIR) return false;
            if (p[1] <= plate) return inPolygon(p, ringRadius);
            int chairs = shape.anchorChairs();
            double apothem = radius * apothemFactor, dx = p[0] - axis, dz = p[2] - axis;
            for (int k = 0; k < chairs; k++) {
                int i = chairFacet(k, chairs);
                double r = dx * normalCos[i] + dz * normalSin[i], t = -dx * normalSin[i] + dz * normalCos[i];
                if (r >= apothem && r <= apothem + EquipmentShape.BASE_RING && Math.abs(t) <= EquipmentShape.CHAIR / 2) return true;
            }
            return false;
        }

        /**
         * Inside a saddle: the base plate; the top plate (within the outer N-gon and the contact sector); below the top
         * plate's outer edge, the web and the ribs.
         */
        private boolean inSaddle(double[] p) {
            double dx = p[0] - axis, dz = Math.abs(p[2] - axis), deck = ground + EquipmentShape.PLATE;
            for (double c : saddles) {
                // Half-open along the axis: a saddle centred on the sampling lattice (every saddle is, 1/8 of a T/T of
                // whole metres in from a tangent line D/4 deep) samples its own width and its web's, not a layer more.
                double along = p[1] - c;
                if (along < -EquipmentShape.SADDLE_WIDTH / 2 || along >= EquipmentShape.SADDLE_WIDTH / 2 || p[0] < ground || dx > 0 || dz > saddleLateral) continue;
                if (p[0] <= deck) return true;
                if (inPolygon(p, saddleRadius)) {
                    // Within the contact sector: the angle from straight down is at most half the contact angle.
                    if (dz * vertexCos[contact] <= -dx * vertexSin[contact]) return true;
                    continue;
                }
                if (dz >= saddleLateral - EquipmentShape.SADDLE_RIB || along >= -EquipmentShape.SADDLE_WEB / 2 && along < EquipmentShape.SADDLE_WEB / 2) return true;
            }
            return false;
        }

        private double circumradius(double y) {
            if (y < 0 || y > shape.top()) return 0;
            if (y >= (shape.skirt() ? 0 : shape.bottomTangent()) && y <= shape.topTangent()) return y < shape.bottomTangent() ? radius : outer;
            double off = y < shape.bottomTangent() ? shape.bottomTangent() - y : y - shape.topTangent();
            for (int k = 0; k + 1 < rings.length; k++) {
                double[] a = rings[k], b = rings[k + 1];
                if (off <= b[0]) return a[1] + (b[1] - a[1]) * (off - a[0]) / (b[0] - a[0]);
            }
            return 0;
        }

        /** The outline's fixed edges, built once; the silhouette's meridians follow the eye ({@link #silhouette}). */
        private volatile List<double[]> edges;

        List<double[]> edges() {
            var built = edges;
            if (built == null) edges = built = buildEdges();
            return built;
        }

        /**
         * The silhouette seen from a box point ({@link RoundOutline}, as a unit's round bodies): the two lines along the
         * shell between its tangent lines, and along a skirt, where the sight lines touch them; nothing over a head, and
         * nothing from inside the cross-section (the rims, fixed edges, show the body there).
         */
        void silhouette(double[] eye, List<double[]> out) {
            var e = transform.local(eye);
            if (unit != null) {
                var lines = new ArrayList<double[]>();
                unit.silhouette(e, lines);
                for (var l : lines) segment(out, new double[]{l[0], l[1], l[2]}, new double[]{l[3], l[4], l[5]});
                return;
            }
            var lines = new ArrayList<double[]>();
            var centre = new double[]{axis, 0, axis};
            RoundOutline.silhouette(centre, 1, shape.bottomTangent(), shape.topTangent(), outer, e, lines);
            if (shape.skirt()) RoundOutline.silhouette(centre, 1, EquipmentShape.PLATE, shape.bottomTangent(), radius, e, lines);
            for (var l : lines) segment(out, new double[]{l[0], l[1], l[2]}, new double[]{l[3], l[4], l[5]});
        }

        private List<double[]> buildEdges() {
            var segments = new ArrayList<double[]>();
            double plate = EquipmentShape.PLATE;
            if (column != null)
                for (var p : column.plan().platforms()) {
                    double y = p.level() + Access.DECK, r = column.plan().deckRadius();
                    int count = Math.max(2, (int) Math.ceil((p.to() - p.from()) * r / .5));
                    for (int j = 0; j < count; j++) {
                        double a0 = p.from() + (p.to() - p.from()) * j / count, a1 = p.from() + (p.to() - p.from()) * (j + 1) / count;
                        segment(segments, new double[]{axis + r * DeterministicMath.cos(a0), y, axis + r * DeterministicMath.sin(a0)},
                                new double[]{axis + r * DeterministicMath.cos(a1), y, axis + r * DeterministicMath.sin(a1)});
                    }
                }
            if (unit != null) for (var edge : unit.edges()) segment(segments, new double[]{edge[0], edge[1], edge[2]}, new double[]{edge[3], edge[4], edge[5]});
            if (shape.skirt())
                for (int i = 0; i < n; i++) segment(segments, rim(i, plate), rim(i + 1, plate));
            // The shell's rims at its tangent lines (RoundOutline, as a unit's round bodies), outside its drawn polygon.
            if (unit == null)
                RoundOutline.rims(new double[]{axis, 0, axis}, 1, shape.bottomTangent(), shape.topTangent(), outer, (p, q) -> segment(segments, p, q));
            double deck = ground + plate;
            for (double c : saddles) {
                double y0 = c - EquipmentShape.SADDLE_WIDTH / 2, y1 = c + EquipmentShape.SADDLE_WIDTH / 2;
                double[][] corners = {{-saddleLateral, y0}, {saddleLateral, y0}, {saddleLateral, y1}, {-saddleLateral, y1}};
                for (int e = 0; e < 4; e++)
                    segment(segments, new double[]{deck, corners[e][1], axis + corners[e][0]}, new double[]{deck, corners[(e + 1) % 4][1], axis + corners[(e + 1) % 4][0]});
                for (int j : new int[]{n / 2 - contact, n / 2 + contact}) {
                    segment(segments, outer(j, y0), outer(j, y1));
                    for (double y : new double[]{y0, y1}) segment(segments, new double[]{deck, y, outer(j, 0)[2]}, outer(j, y));
                }
            }
            // Each nozzle's flange face as a square around its centre.
            for (var nozzle : nozzles) {
                var face = nozzle.face();
                double h = PipeSizes.flange(nozzle.defaultOd()) / 2;
                int a = (nozzle.axis() + 1) % 3, b = (nozzle.axis() + 2) % 3;
                double[][] square = new double[4][];
                for (int corner = 0; corner < 4; corner++) {
                    square[corner] = face.clone();
                    square[corner][a] += corner == 0 || corner == 3 ? -h : h;
                    square[corner][b] += corner < 2 ? -h : h;
                }
                for (int e = 0; e < 4; e++) segment(segments, square[e], square[(e + 1) % 4]);
            }
            return List.copyOf(segments);
        }

        private void segment(List<double[]> segments, double[] a, double[] b) {
            double[] p = transform.point(a), q = transform.point(b);
            segments.add(new double[]{p[0], p[1], p[2], q[0], q[1], q[2]});
        }

        private static double[] at(double[] p, double y) {
            return new double[]{p[0], y, p[2]};
        }

        /** Shell vertex {@code i} at axial position {@code y}, in the vessel frame (a column's under its cladding: the skirt's). */
        private double[] ring(int i, double y) {
            return new double[]{axis + radius * vertexCos[i], y, axis + radius * vertexSin[i]};
        }

        /** Vertex {@code i} of the outside surface (a column's cladding) at axial position {@code y}. */
        private double[] shell(int i, double y) {
            return new double[]{axis + outer * vertexCos[i], y, axis + outer * vertexSin[i]};
        }

        /** Vertex {@code i} of a saddle's top plate, outside the shell. */
        private double[] outer(int i, double y) {
            return new double[]{axis + saddleRadius * vertexCos[i], y, axis + saddleRadius * vertexSin[i]};
        }

        /** Vertex {@code i} of a skirt's base ring rim. */
        private double[] rim(int i, double y) {
            return new double[]{axis + ringRadius * vertexCos[i], y, axis + ringRadius * vertexSin[i]};
        }

        /** Point of ring {@code k} of head {@code h} at shell vertex {@code i}, the head leaving its tangent line {@code base} in direction {@code sign}. */
        private double[] head(double[][] h, int i, int k, double base, double sign) {
            return new double[]{axis + h[k][1] * vertexCos[i], base + sign * h[k][0], axis + h[k][1] * vertexSin[i]};
        }
    }
}
