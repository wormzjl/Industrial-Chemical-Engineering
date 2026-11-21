package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Role;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer.Cell;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** The construction grid for a metered branch, measured from the exchanger's existing origin. */
public record ExchangerBypassRoute(List<Pipe> pipes, List<Cell> supports, int valveIndex, double bore,
                                   Face feedFace, Face productFace) {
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
    public Cell valve()     { return pipes.get(valveIndex).cell(); }
    public Cell meter()     { return valve(); }
    public Cell valveInlet()  { return pipes.get(valveIndex - 1).cell(); }
    public Cell valveOutlet() { return pipes.get(valveIndex + 1).cell(); }

    /** The actuator projects above the host block and needs room to be serviced. */
    public List<Cell> clearance() {
        return List.of(Face.UP.from(valve()), Face.UP.from(Face.UP.from(valve())));
    }

    public List<Cell> reservedCells() {
        var cells = new ArrayList<Cell>();
        for (var pipe : pipes) cells.add(pipe.cell());
        cells.addAll(supports);
        cells.addAll(clearance());
        return List.copyOf(cells);
    }

    /** The ghost omits the blind flange at each nozzle that the fitted bypass connects. */
    public double[] nozzleOutside(EquipmentShape shape) {
        var nozzles = shape.nozzles();
        var outside = new double[nozzles.size()];
        for (var port : ShapeRasterizer.ports(shape)) {
            var cell = nozzleCell(port);
            if (cell.equals(feed()) || cell.equals(product())) outside[port.nozzle()] = PipeSizes.outside(bore);
        }
        return outside;
    }

    /** The same pipe, elbow, tee and globe-valve geometry used by the placed blocks. */
    public List<Mesh.Polygon> preview(RenderDetail detail) {
        var polygons = new ArrayList<Mesh.Polygon>();
        var posts = new LinkedHashSet<>(supports);
        int outside = PipeSizes.code(PipeSizes.outside(bore));
        for (var pipe : pipes) {
            boolean valve = pipe.cell().equals(valve());
            int flanges = valve ? pipe.joints() : 0;
            if (pipe.cell().equals(feed())) flanges |= pipe.joints() & ~(feedFace.bit() | Face.between(feed(), pipes.get(1).cell()).bit());
            if (pipe.cell().equals(product())) flanges |= pipe.joints() & ~(productFace.bit()
                    | Face.between(product(), pipes.get(pipes.size() - 2).cell()).bit());
            if (pipe.cell().equals(valveInlet()) || pipe.cell().equals(valveOutlet()))
                flanges |= Face.between(pipe.cell(), valve()).bit();
            long sizes = 0;
            for (var face : Face.values()) if ((pipe.joints() & face.bit()) != 0)
                sizes |= (long) outside << (7 * face.ordinal());
            var key = new LineGeometry.Key(Kind.PIPE, pipe.facing().ordinal(), pipe.joints(), outside, sizes, flanges, false);
            var mesh = valve ? ValveGeometry.pressure(key, false, detail) : LineGeometry.polygons(key, detail);
            for (var polygon : mesh) polygons.add(offset(polygon, pipe.cell()));
            if (posts.contains(Face.DOWN.from(pipe.cell())))
                for (var polygon : LineGeometry.supportShoe(key, detail)) polygons.add(offset(polygon, pipe.cell()));
        }
        var supportMesh = new Mesh(detail);
        supportMesh.box(new double[]{.4375, 0, .4375}, new double[]{.5625, 1, .5625}, 63, Mesh.Material.STEELWORK);
        var support = supportMesh.cell(0, 0, 0);
        for (var cell : supports) for (var polygon : support) polygons.add(offset(polygon, cell));
        return List.copyOf(polygons);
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

    /** Both tie-ins occupy the original nozzle pipe cells. Only the new, outboard cells form the parallel path. */
    public static @Nullable ExchangerBypassRoute of(EquipmentShape shape) {
        if (!shape.exchangerBypass().fitted()) return null;
        boolean tube = shape.exchangerBypass() == EquipmentShape.ExchangerBypass.TUBE;
        var transform = shape.transform();
        var nozzles = shape.nozzles();
        var feed = nozzle(shape, tube ? Role.TUBE_INLET : Role.SHELL_INLET);
        var product = nozzle(shape, tube ? Role.TUBE_OUTLET : Role.SHELL_OUTLET);
        var first = cell(transform.local(centre(nozzleCell(feed))));
        var last = cell(transform.local(centre(nozzleCell(product))));
        var bounds = shape.frameBox();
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
        double od = Math.min(nozzles.get(feed.nozzle()).defaultOd(), nozzles.get(product.nozzle()).defaultOd());
        double bore = Math.min(PipeSizes.MAX_BORE, od / 1.1);
        return new ExchangerBypassRoute(pipes, supports.stream().map(at -> cell(transform.point(centre(at)))).toList(),
                valveIndex, bore, feedFace, productFace);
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

    private static Cell nozzleCell(ShapeRasterizer.Port port) {
        return outward(port).from(port.cell());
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
