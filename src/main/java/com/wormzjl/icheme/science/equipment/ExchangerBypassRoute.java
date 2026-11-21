package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** The owned piping of the selected pass, measured from the exchanger's existing origin. */
public record ExchangerBypassRoute(List<Pipe> pipes, List<Cell> supports, int valveIndex, int exchangerValveIndex,
                                   double bore, Face feedFace, Face productFace) {
    public ExchangerBypassRoute {
        pipes = List.copyOf(pipes);
        supports = List.copyOf(supports);
    }

    /** Same face order as the six pipe joints. */
    public enum Face {
        DOWN(0, -1, 0), UP(0, 1, 0), NORTH(0, 0, -1), SOUTH(0, 0, 1), WEST(-1, 0, 0), EAST(1, 0, 0);

        private final int x, y, z;

        Face(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public int bit() {
            return 1 << ordinal();
        }

        public Cell from(Cell cell) {
            return new Cell(cell.x() + x, cell.y() + y, cell.z() + z);
        }

        Face opposite() {
            return values()[ordinal() ^ 1];
        }

        static Face between(Cell from, Cell to) {
            for (var face : values()) if (face.from(from).equals(to)) return face;
            throw new IllegalArgumentException("Expected adjacent pipe cells: " + from + ", " + to);
        }
    }

    public record Pipe(Cell cell, int joints, Face facing) {}

    public Cell feed()      { return pipes.getFirst().cell(); }
    public Cell product()   { return pipes.getLast().cell(); }
    public Cell split() { return paired() ? feedFace.opposite().from(feed()) : feed(); }
    public Cell mixer() { return paired() ? productFace.opposite().from(product()) : product(); }
    public Face splitFeedFace() { return feedFace; }
    public Face mixerProductFace() { return productFace; }
    public Cell valve()     { return pipes.get(valveIndex).cell(); }
    public Cell meter()     { return valve(); }
    public Cell valveInlet()  { return valveInlet(valveIndex); }
    public Cell valveOutlet() { return valveOutlet(valveIndex); }
    public boolean paired() { return exchangerValveIndex >= 0; }
    public Cell exchangerValve() { return pipes.get(exchangerValveIndex).cell(); }
    public Cell exchangerValveInlet() { return valveInlet(exchangerValveIndex); }
    public Cell exchangerValveOutlet() { return valveOutlet(exchangerValveIndex); }

    private Cell valveInlet(int index) {
        var pipe = pipes.get(index);
        return pipe.facing().opposite().from(pipe.cell());
    }

    private Cell valveOutlet(int index) {
        var pipe = pipes.get(index);
        return pipe.facing().from(pipe.cell());
    }

    public boolean valveAt(int index) {
        return index >= 0 && (index == valveIndex || index == exchangerValveIndex);
    }

    /** The actuators stand upright. The paired station also leaves a walk-up space at each valve. */
    public List<Cell> clearance() {
        var cells = new ArrayList<Cell>();
        var bypassTop = Face.UP.from(valve());
        cells.add(bypassTop);
        cells.add(Face.UP.from(bypassTop));
        if (paired()) {
            var exchangerTop = Face.UP.from(exchangerValve());
            var exchangerAccess = feedFace.from(exchangerValve());
            var bypassAccess = pipes.get(exchangerValveIndex).facing().opposite().from(valve());
            cells.addAll(List.of(exchangerTop, Face.UP.from(exchangerTop), exchangerAccess, Face.UP.from(exchangerAccess),
                    bypassAccess, Face.UP.from(bypassAccess)));
        }
        return List.copyOf(cells);
    }

    public List<Cell> reservedCells() {
        var cells = new ArrayList<Cell>();
        for (var pipe : pipes) cells.add(pipe.cell());
        cells.addAll(supports);
        cells.addAll(clearance());
        return List.copyOf(cells);
    }

    /** Cells available to the first plant pipes at the station terminals and the two direct nozzles. */
    public List<Cell> externalPipeCells(EquipmentShape shape) {
        var cells = new ArrayList<>(List.of(feedFace.from(feed()), productFace.from(product())));
        for (var port : ShapeRasterizer.ports(shape))
            if (!connectsNozzle(port)) cells.add(NozzlePorts.front(port));
        return List.copyOf(cells);
    }

    /** The ghost omits the blind flange at each nozzle that the fitted bypass connects. */
    public double[] nozzleOutside(EquipmentShape shape) {
        var nozzles = shape.nozzles();
        var outside = new double[nozzles.size()];
        for (var port : ShapeRasterizer.ports(shape)) {
            if (connectsNozzle(port)) outside[port.nozzle()] = PipeSizes.outside(bore);
        }
        return outside;
    }

    private boolean connectsNozzle(ShapeRasterizer.Port port) {
        var cell = NozzlePorts.front(port);
        int joint = outward(port).opposite().bit();
        return pipes.stream().anyMatch(pipe -> pipe.cell().equals(cell) && (pipe.joints() & joint) != 0);
    }

    /** The same pipe, elbow, tee and globe-valve geometry used by the placed blocks. */
    public List<Mesh.Polygon> preview(RenderDetail detail) {
        var polygons = new ArrayList<Mesh.Polygon>();
        var posts = new LinkedHashSet<>(supports);
        int outside = PipeSizes.code(PipeSizes.outside(bore));
        for (int i = 0; i < pipes.size(); i++) {
            var pipe = pipes.get(i);
            boolean valve = valveAt(i);
            int flanges = valve ? pipe.joints() : previewFlanges(pipe);
            long sizes = 0;
            for (var face : Face.values()) if ((pipe.joints() & face.bit()) != 0)
                sizes |= (long) outside << (7 * face.ordinal());
            var key = new LineGeometry.Key(Kind.PIPE, pipe.facing().ordinal(), pipe.joints(), outside, sizes, flanges, false);
            var mesh = valve ? ValveGeometry.pressure(key, false, detail) : LineGeometry.polygons(key, detail);
            for (var polygon : mesh) polygons.add(offset(polygon, pipe.cell()));
            if (i == 0 || i == pipes.size() - 1) {
                var face = i == 0 ? feedFace : productFace;
                for (var polygon : PortMarkings.terminal(mesh, key, face.ordinal(), i == 0))
                    polygons.add(offset(polygon, pipe.cell()));
            }
            if (paired() && (valve || i == 0 || i == pipes.size() - 1))
                for (var polygon : LineGeometry.exchangerStationFoot(key, detail)) polygons.add(offset(polygon, pipe.cell()));
            if (posts.contains(Face.DOWN.from(pipe.cell())))
                for (var polygon : LineGeometry.exchangerStationShoe(key, detail)) polygons.add(offset(polygon, pipe.cell()));
        }
        var column = LineGeometry.exchangerStationPost(false, detail);
        var base = LineGeometry.exchangerStationPost(true, detail);
        for (var cell : supports) {
            var support = posts.contains(Face.DOWN.from(cell)) ? column : base;
            for (var polygon : support) polygons.add(offset(polygon, cell));
        }
        return List.copyOf(polygons);
    }

    private int previewFlanges(Pipe pipe) {
        var at = pipe.cell();
        int flanges = 0;
        if (at.equals(valveInlet()) || at.equals(valveOutlet())) flanges |= Face.between(at, valve()).bit();
        if (paired()) {
            if (at.equals(exchangerValveInlet()) || at.equals(exchangerValveOutlet()))
                flanges |= Face.between(at, exchangerValve()).bit();
            if (at.equals(feed())) flanges |= feedFace.bit();
            if (at.equals(product())) flanges |= productFace.bit();
            // Every remaining exposed joint is an internal flange where the route meets a vessel nozzle.
            for (var face : Face.values()) {
                if ((pipe.joints() & face.bit()) == 0) continue;
                var neighbour = face.from(at);
                if (pipes.stream().noneMatch(other -> other.cell().equals(neighbour))) flanges |= face.bit();
            }
        } else {
            if (at.equals(feed())) flanges |= pipe.joints()
                    & ~(feedFace.bit() | Face.between(at, pipes.get(1).cell()).bit());
            if (at.equals(product())) flanges |= pipe.joints()
                    & ~(productFace.bit() | Face.between(at, pipes.get(pipes.size() - 2).cell()).bit());
        }
        return flanges;
    }

    private static Mesh.Polygon offset(Mesh.Polygon polygon, Cell cell) {
        var positions = polygon.positions().clone();
        for (int v = 0; v < positions.length; v += 3) {
            positions[v] += cell.x();
            positions[v + 1] += cell.y();
            positions[v + 2] += cell.z();
        }
        return new Mesh.Polygon(positions, polygon.uvs(), polygon.normals(), polygon.material(), polygon.pipework());
    }

    public static @Nullable ExchangerBypassRoute of(EquipmentShape shape) {
        var bypass = shape.exchangerBypass();
        if (!bypass.fitted()) return null;
        var transform = shape.transform();
        var nozzles = shape.nozzles();
        var feed = nozzle(shape, bypass.tube() ? Role.TUBE_INLET : Role.SHELL_INLET);
        var product = nozzle(shape, bypass.tube() ? Role.TUBE_OUTLET : Role.SHELL_OUTLET);
        var first = cell(transform.local(centre(NozzlePorts.front(feed))));
        var last = cell(transform.local(centre(NozzlePorts.front(product))));
        double od = Math.min(nozzles.get(feed.nozzle()).defaultOd(), nozzles.get(product.nozzle()).defaultOd());
        double bore = Math.min(PipeSizes.MAX_BORE, od / 1.1);
        var bounds = shape.frameBox();
        if (bypass.paired()) return paired(shape, transform, bounds, first, last, bypass.tube(), bore);
        return legacy(transform, bounds, first, last, feed, product, bypass.tube(), bore);
    }

    /** The immutable single-valve path and list ordering of previously installed structures. */
    private static ExchangerBypassRoute legacy(Mesh.Transform transform, double[] bounds, Cell first, Cell last,
                                               ShapeRasterizer.Port feed, ShapeRasterizer.Port product, boolean tube,
                                               double bore) {
        // Keep a free block between the valve body and the pressure shell. A second outboard row
        // carries the return leg and puts the meter on the accessible side of the valve.
        int outer = tube ? (int) bounds[3] + 2 : (int) bounds[0] - 3;
        int near = tube ? outer - 1 : outer + 1;
        int height = Math.min(first.y(), last.y()) + 1;
        List<Cell> local = new ArrayList<>();
        var supports = new LinkedHashSet<Cell>();
        Cell valve;
        local.add(first);
        if (tube) {
            int behind = first.z() + 2;
            join(local, new Cell(outer, first.y(), first.z()));
            join(local, new Cell(outer, height, first.z()));
            join(local, new Cell(outer, height, behind));
            valve = new Cell(outer, height, first.z() + 1);
            join(local, new Cell(near, height, behind));
            join(local, new Cell(near, last.y(), behind));
            join(local, new Cell(near, last.y(), last.z()));
            join(local, last);
            column(supports, outer, height, first.z());
            column(supports, outer, height, behind);
        } else {
            // The top inlet drops at the far flank. When the shell nozzles share a row, the
            // outboard jog provides a straight valve span without using either head's pull space.
            join(local, new Cell(near, first.y(), first.z()));
            join(local, new Cell(near, height, first.z()));
            if (first.z() - last.z() >= 2) {
                join(local, new Cell(near, height, last.z()));
                valve = new Cell(near, height, (first.z() + last.z()) / 2);
                for (int z = last.z(); z <= first.z(); z += 4) column(supports, near, height, z);
                column(supports, near, height, first.z());
            } else {
                outer = near - 2;
                join(local, new Cell(outer, height, first.z()));
                valve = new Cell(near - 1, height, first.z());
                join(local, new Cell(outer, last.y(), first.z()));
                join(local, new Cell(outer, last.y(), last.z()));
                join(local, new Cell(near, last.y(), last.z()));
                column(supports, near, height, first.z());
                column(supports, outer, height, first.z());
            }
            join(local, new Cell(near, last.y(), last.z()));
            join(local, last);
        }
        supports.removeAll(local);
        var cells = local.stream().map(at -> cell(transform.point(centre(at)))).toList();
        int valveIndex = local.indexOf(valve);
        Face feedFace = rotated(transform, tube ? Face.WEST : Face.UP);
        Face productFace = rotated(transform, tube ? Face.UP : Face.EAST);
        var pipes = new ArrayList<Pipe>();
        for (int i = 0; i < cells.size(); i++) {
            var at = cells.get(i);
            var previous = i == 0 ? feedFace : Face.between(at, cells.get(i - 1));
            var next = i == cells.size() - 1 ? productFace : Face.between(at, cells.get(i + 1));
            int joints = previous.bit() | next.bit();
            if (i == 0) joints |= outward(feed).opposite().bit();
            if (i == cells.size() - 1) joints |= outward(product).opposite().bit();
            pipes.add(new Pipe(at, joints, next));
        }
        return new ExchangerBypassRoute(pipes, supports.stream().map(at -> cell(transform.point(centre(at)))).toList(),
                valveIndex, -1, bore, feedFace, productFace);
    }

    /** Ground-level station on the selected flank with one valved leg into the fixed inlet and a separate return. */
    private static ExchangerBypassRoute paired(EquipmentShape shape, Mesh.Transform transform, double[] bounds,
                                               Cell first, Cell last, boolean tube, double bore) {
        int station = tube ? (int) bounds[3] + 1 : (int) bounds[0] - 3;
        int stationDirection = tube ? 1 : -1;
        int near = station - stationDirection;
        int splitRow = first.z();
        int riser = near + 1; // Shell-side inlet riser, one full cell outside the body.
        List<Cell> crossflowReturn = List.of();
        if (!tube && first.z() == last.z()) {
            // The near-ground return and the inlet riser start at the same axial station. Move a row
            // towards the mixer before passing the riser, where the first narrow row inside it is open.
            int inside = riser + 1;
            crossflowReturn = run(last, new Cell(inside, last.y(), last.z()), new Cell(inside, last.y(), last.z() - 1),
                    new Cell(riser, last.y(), last.z() - 1), new Cell(riser, 0, last.z() - 1));
            var layout = ShapeRasterizer.layout(shape);
            if (crossflowReturn.stream().map(at -> cell(transform.point(centre(at))))
                    .anyMatch(at -> layout.shell().contains(at) || layout.interior().contains(at))) {
                // A saddle occupies the near-ground jog. Shift the inlet bend one row towards the feed.
                crossflowReturn = List.of();
                splitRow++;
            }
        }
        // Keep the natural shell nozzle spacing where it leaves room for a valve between the tees.
        // The tube and short or coincident shell nozzles need a folded run: one cell plus half the tube length.
        int mixRow = last.z();
        if (tube || splitRow - mixRow < 2) {
            int nominalSpan = 1 + (int) shape.tangentLength() / 2;
            mixRow = splitRow + stationDirection * nominalSpan;
        }
        int span = Math.abs(mixRow - splitRow);
        int bypassRow = splitRow + stationDirection * ((span + 1) / 2);
        var split = new Cell(station, 0, splitRow);
        var mix = new Cell(station, 0, mixRow);
        var feed = new Cell(station, 0, splitRow - stationDirection);
        var product = new Cell(station, 0, mixRow + stationDirection);
        var bypassValve = new Cell(station, 0, bypassRow);
        var exchangerValve = new Cell(near, 0, splitRow);
        var supports = new LinkedHashSet<Cell>();
        var bypass = run(feed, product);
        List<Cell> throughInlet;
        List<Cell> throughOutlet;
        if (tube) {
            throughInlet = run(split, new Cell(first.x(), 0, splitRow), first);
            throughOutlet = run(last, new Cell(near, last.y(), last.z()), new Cell(near, last.y(), mixRow),
                    new Cell(near, 0, mixRow), mix);
            column(supports, near, last.y(), splitRow + span / 2);
        } else {
            throughInlet = run(split, new Cell(riser, 0, splitRow), new Cell(riser, first.y(), splitRow),
                    new Cell(riser, first.y(), first.z()), first);
            // Clear the saddle at the nozzle's elevation, then drop down the outside of the shell.
            throughOutlet = crossflowReturn.isEmpty()
                    ? run(last, new Cell(riser, last.y(), last.z()), new Cell(riser, 0, last.z()))
                    : crossflowReturn;
            join(throughOutlet, new Cell(riser, 0, mixRow));
            join(throughOutlet, mix);
        }
        var feedFace = tube ? Face.NORTH : Face.SOUTH;
        var productFace = feedFace.opposite();
        Map<Cell, Integer> joints = new HashMap<>();
        Map<Cell, Face> facing = new HashMap<>();
        connect(bypass, joints, facing);
        connect(throughInlet, joints, facing);
        connect(throughOutlet, joints, facing);
        joints.merge(feed, feedFace.bit(), (a, b) -> a | b);
        joints.merge(product, productFace.bit(), (a, b) -> a | b);
        joints.merge(first, (tube ? Face.UP : Face.DOWN).bit(), (a, b) -> a | b);
        joints.merge(last, (tube ? Face.DOWN : Face.UP).bit(), (a, b) -> a | b);
        facing.put(first, tube ? Face.UP : Face.DOWN);
        facing.put(product, productFace);

        // Keep feed and product at the ends of the owned list and assign identities in stable, directed path order.
        var cells = new ArrayList<>(bypass.subList(0, bypass.size() - 1));
        cells.addAll(throughInlet.subList(1, throughInlet.size()));
        cells.addAll(throughOutlet.subList(0, throughOutlet.size() - 1));
        cells.add(product);
        var pipes = cells.stream().map(at -> new Pipe(cell(transform.point(centre(at))),
                rotateJoints(transform, joints.get(at)), rotated(transform, facing.get(at)))).toList();
        return new ExchangerBypassRoute(pipes, supports.stream().map(at -> cell(transform.point(centre(at)))).toList(),
                cells.indexOf(bypassValve), cells.indexOf(exchangerValve), bore,
                rotated(transform, feedFace), rotated(transform, productFace));
    }

    private static List<Cell> run(Cell first, Cell... corners) {
        List<Cell> path = new ArrayList<>();
        path.add(first);
        for (var corner : corners) join(path, corner);
        return path;
    }

    private static void connect(List<Cell> path, Map<Cell, Integer> joints, Map<Cell, Face> facing) {
        for (int i = 1; i < path.size(); i++) {
            var from = path.get(i - 1);
            var to = path.get(i);
            var face = Face.between(from, to);
            joints.merge(from, face.bit(), (a, b) -> a | b);
            joints.merge(to, face.opposite().bit(), (a, b) -> a | b);
            facing.putIfAbsent(from, face);
        }
    }

    private static int rotateJoints(Mesh.Transform transform, int joints) {
        int mask = 0;
        for (var face : Face.values()) if ((joints & face.bit()) != 0) mask |= rotated(transform, face).bit();
        return mask;
    }

    private static void join(List<Cell> path, Cell to) {
        var from = path.getLast();
        int dx = Integer.compare(to.x(), from.x()), dy = Integer.compare(to.y(), from.y()), dz = Integer.compare(to.z(), from.z());
        if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) > 1) throw new IllegalArgumentException("Expected an orthogonal pipe run");
        while (!from.equals(to)) {
            from = new Cell(from.x() + dx, from.y() + dy, from.z() + dz);
            path.add(from);
        }
    }

    private static void column(LinkedHashSet<Cell> supports, int x, int height, int z) {
        for (int y = 0; y < height; y++) supports.add(new Cell(x, y, z));
    }

    private static ShapeRasterizer.Port nozzle(EquipmentShape shape, Role role) {
        var nozzles = shape.nozzles();
        return ShapeRasterizer.ports(shape).stream().filter(port -> nozzles.get(port.nozzle()).role() == role)
                .findFirst().orElseThrow();
    }

    private static Face outward(ShapeRasterizer.Port port) {
        return Face.between(new Cell(0, 0, 0), new Cell(port.dx(), port.dy(), port.dz()));
    }

    private static Face rotated(Mesh.Transform transform, Face face) {
        var d = transform.direction(new double[]{face.x, face.y, face.z});
        return Face.between(new Cell(0, 0, 0), new Cell((int) d[0], (int) d[1], (int) d[2]));
    }

    private static double[] centre(Cell cell) {
        return new double[]{cell.x() + .5, cell.y() + .5, cell.z() + .5};
    }

    private static Cell cell(double[] point) {
        return new Cell((int) Math.floor(point[0]), (int) Math.floor(point[1]), (int) Math.floor(point[2]));
    }
}
