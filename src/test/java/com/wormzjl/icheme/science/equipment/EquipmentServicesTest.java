package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.*;

class EquipmentServicesTest {
    @Test
    void largeMotorConduitEndsInsideACasingMountedEntry() {
        for (double rating : new double[]{500, 7100}) {
            var shape = EquipmentShape.unit(EquipmentShape.Kind.MOTOR, rating, 1, EquipmentShape.Heading.NORTH, 0);
            var motor = ProcessUnit.of(shape);
            for (var detail : RenderDetail.values()) {
                var surface = new ServiceSurface(motor.mesh(detail).facets().stream().map(Mesh::whole).toList());
                var terminal = motor.terminalBox;
                var casing = surface.ray(0, terminal, 1, Set.of(Mesh.Material.MOTOR_PANEL));
                var entry = surface.bounds(Set.of(Mesh.Material.BARE_STEELWORK));
                assertEquals(casing[0], entry[0], 1e-9);
                for (int axis = 0; axis < 3; axis++)
                    assertTrue(entry[axis] < terminal[axis] && terminal[axis] < entry[axis + 3],
                            "The conduit end must be inside the motor's entry at " + rating + " kW, " + detail);
            }
        }
    }

    @Test
    void motorGeneratorAndDesalterFeedsAreBronzeConduitAndOtherFeedsSteel() {
        var bronze = EnumSet.of(EquipmentShape.Kind.MOTOR, EquipmentShape.Kind.GENERATOR, EquipmentShape.Kind.DESALTER);
        var seen = EnumSet.noneOf(EquipmentShape.Kind.class);
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            var services = ShapeRasterizer.services(shape);
            if (services.power() == null) continue;
            boolean conduit = services.polygons().stream().anyMatch(p -> p.material() == Mesh.Material.SERVICE_CONDUIT);
            assertEquals(bronze.contains(shape.kind()), conduit, shape.toString());
            seen.add(shape.kind());
        }
        assertTrue(seen.containsAll(bronze), "The golden shapes hold every bronze-fed kind: " + seen);
    }

    @Test
    void serviceConduitTurnsWithoutOverlappingTheOutsideCorner() {
        var mesh = new Mesh();
        EquipmentServices.tube(mesh, List.of(new double[]{-1, 0, 0}, new double[3], new double[]{0, 0, 1}), true, true, Mesh.Material.PIPE);
        assertFalse(mesh.facets().isEmpty());
        for (var facet : mesh.facets()) {
            var positions = Mesh.whole(facet).positions();
            for (int i = 0; i < positions.length; i += 3)
                assertFalse(positions[i] > .001 && positions[i + 2] < -.001, "A leg protrudes beyond the bend");
        }

        var tight = new Mesh();
        EquipmentServices.tube(tight, List.of(new double[]{-.002, 0, 0}, new double[3], new double[]{0, 0, .002}), false, false, Mesh.Material.PIPE);
        assertFalse(tight.facets().isEmpty());
        for (var facet : tight.facets())
            for (double coordinate : Mesh.whole(facet).positions()) assertTrue(Double.isFinite(coordinate));
    }

    @Test
    void desalterFeedClearsTheShellAndMeetsBothTransformers() {
        for (int length : new int[]{6, 32}) {
            var shape = EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 5, length, EquipmentShape.Heading.NORTH, 0);
            var services = ShapeRasterizer.services(shape);
            var unit = ProcessUnit.of(shape);
            var transform = shape.transform();
            var start = transform.local(services.place().at(-EquipmentServices.CASE_DEPTH / 2 + .05,
                    .12, EquipmentServices.CASE_HEIGHT / 2));
            var routes = DesalterDesign.feed(shape, start, unit.feeds);
            assertEquals(unit.feeds.size(), routes.size());
            if (routes.size() == 2) {
                var main = routes.getFirst();
                var branch = routes.getLast();
                var first = main.get(main.size() - 3);
                var last = main.get(main.size() - 2);
                var tee = branch.getFirst();
                assertEquals(first[0], tee[0], 1e-9);
                assertEquals(first[1], tee[1], 1e-9);
                assertTrue(tee[2] > Math.min(first[2], last[2]) && tee[2] < Math.max(first[2], last[2]),
                        "The branch must start on the main's straight run");
                assertTrue(unit.feeds.stream().anyMatch(box -> Arrays.equals(box, branch.getLast())));
                assertTrue(unit.feeds.stream().anyMatch(box -> Arrays.equals(box, main.getLast())));
            }

            double radius = shape.diameter() / 2;
            double axisX = ProcessUnit.centre(radius), axisY = DesalterDesign.SADDLE + radius;
            var conduits = services.polygons().stream().filter(p -> p.material() == Mesh.Material.SERVICE_CONDUIT).toList();
            assertFalse(conduits.isEmpty());
            for (var polygon : conduits) {
                var positions = polygon.positions();
                for (int i = 0; i < positions.length; i += 3) {
                    int next = (i + 3) % positions.length;
                    var a = transform.local(Arrays.copyOfRange(positions, i, i + 3));
                    var b = transform.local(Arrays.copyOfRange(positions, next, next + 3));
                    assertTrue(Math.hypot((a[0] + b[0]) / 2 - axisX, (a[1] + b[1]) / 2 - axisY) >= radius,
                            "A transformer feed clips into the desalter shell");
                }
            }
        }
    }

    @Test
    void supportedSizeExtremesHaveNativeServiceCarriersAndUnchangedDetailDatums() {
        var failures = new ArrayList<String>();
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            try {
                var services = ShapeRasterizer.services(shape);
                if (services.data() == null) continue;
                assertFalse(services.enclosures().isEmpty(), shape.toString());
                for (var heading : EquipmentShape.Heading.values()) {
                    var s = shape.withFront(heading);
                    var current = ShapeRasterizer.services(s);
                    assertNotNull(current.data(), s.toString());
                    var normal = ShapeRasterizer.renderBody(s, RenderDetail.NORMAL);
                    var low = ShapeRasterizer.renderBody(s, RenderDetail.LOW);
                    assertFalse(normal.isEmpty());
                    assertFalse(low.isEmpty());
                    for (var socket :
                            current.power() == null
                                    ? List.of(current.data())
                                    : List.of(current.data(), current.power())) {
                        var point = new double[] {socket.x(), socket.y(), socket.z()};
                        for (double v : point) assertTrue(Double.isFinite(v), s.toString());
                        var n = LineGeometry.step(socket.face());
                        var inside =
                                new double[] {
                                    point[0] - n[0] * .06, point[1], point[2] - n[2] * .06
                                };
                        assertTrue(
                                current.inside(inside), "Gland has no enclosure behind it: " + s);
                    }
                    if (current.power() != null)
                        assertEquals(
                                current.data().face() ^ 1,
                                current.power().face(),
                                "FE and DATA use opposite service faces");
                }
            } catch (Throwable e) {
                failures.add(
                        shape.kind()
                                + " d="
                                + shape.diameter()
                                + " l="
                                + shape.tangentLength()
                                + ": "
                                + e.getMessage());
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /**
     * K-A (batch 2026-12-01-equipment-visual-refinements; the owner's pick of 2026-12-01): every kind with a socket carries
     * one standard service case, 0.40 m wide, 0.40 m high and 0.25 m deep, its centre 1.2 m (± 0.02) over its ground (a
     * machine table's deck for a pump on a 1 m table); seen
     * facing the lid, the data gland on its left side and the FE gland on its right, both at mid-height; no part of the
     * equipment cutting into it; no polygon of the equipment within 0.3 m in front of either gland, nor on the cable's lead
     * from it out through the structure's own cells (DataPorts.create) (owner: nothing may block a socket a player plugs into). At every
     * gated shape and every constructor size.
     */
    @Test
    void everySocketSitsOnOneStandardCaseClearInFront() {
        var shapes = new LinkedHashSet<EquipmentShape>(EquipmentLayoutGoldenTest.shapes());
        shapes.addAll(ProcessUnitTest.everySize());
        var failures = new ArrayList<String>();
        var kinds = EnumSet.noneOf(EquipmentShape.Kind.class);
        for (var shape : shapes) {
            try {
                var failure = standardCase(shape);
                if (failure != null) failures.add(failure);
                else if (SocketGeometry.data(shape) != null) kinds.add(shape.kind());
            } catch (RuntimeException e) {
                failures.add(shape.kind() + " d=" + shape.diameter() + " l=" + shape.tangentLength() + ": " + e);
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " shapes:\n" + String.join("\n", failures));
        assertTrue(kinds.containsAll(EnumSet.of(EquipmentShape.Kind.DESALTER, EquipmentShape.Kind.MOTOR, EquipmentShape.Kind.PUMP,
                EquipmentShape.Kind.AIR_COOLER, EquipmentShape.Kind.TANK, EquipmentShape.Kind.CABIN_HEATER)), kinds.toString());
    }

    /**
     * Each socket's lead, straight out of its gland through the structure's own cells (the cells of the shape's box whose
     * solid holds anything), meets none of their collision: the solid sampled at 1/8 m ({@link ShapeRasterizer#solid}),
     * which the laying check reads. The tube of {@link EquipmentServices#LEAD_RADIUS} from 8 cm out of the gland (its seat)
     * to the first cell with no collision. Before, a shell boiler of 1.2 m put its case's data lead 2.7 cm off its control
     * cabinet, whose collision fills the voxel it passes, and every cable to it was refused. At every gated shape and every
     * constructor size.
     */
    @Test
    void everySocketsLeadClearsTheStructuresCollision() {
        var shapes = new LinkedHashSet<EquipmentShape>(EquipmentLayoutGoldenTest.shapes());
        shapes.addAll(ProcessUnitTest.everySize());
        var failures = new ArrayList<String>();
        int leads = 0;
        double s = ShapeRasterizer.SOLID_RESOLUTION, r = EquipmentServices.LEAD_RADIUS;
        for (var shape : shapes) {
            for (var medium : CableMedium.values())
                for (var socket : SocketGeometry.all(shape, medium)) {
                    leads++;
                    var n = LineGeometry.step(socket.face());
                    double[] at = {socket.x(), socket.y(), socket.z()};
                    int axis = Math.abs(n[0]) > .5 ? 0 : Math.abs(n[1]) > .5 ? 1 : 2, sign = n[axis] > 0 ? 1 : -1;
                    double seat = at[axis] + .08 * sign;
                    int first = (int) Math.floor(at[axis] + .01 * sign);
                    for (int k = 0; k < 8; k++) {
                        int[] cell = {(int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2])};
                        cell[axis] = first + sign * k;
                        if (cell[0] < 0 || cell[1] < 0 || cell[2] < 0 || cell[0] >= shape.sizeX() || cell[1] >= shape.sizeY() || cell[2] >= shape.sizeZ()) break;
                        var boxes = ShapeRasterizer.solid(ShapeRasterizer.key(shape, cell[0], cell[1], cell[2]));
                        if (boxes.isEmpty()) break;
                        double[] tube = new double[6];
                        for (int a = 0; a < 3; a++) {
                            tube[a] = a == axis ? Math.max(cell[a], Math.min(seat, cell[a] + 1)) : at[a] - r;
                            tube[a + 3] = a == axis ? cell[a] + 1 : at[a] + r;
                        }
                        if (sign < 0) {tube[axis] = cell[axis]; tube[axis + 3] = Math.min(cell[axis] + 1, Math.max(seat, cell[axis]));}
                        for (var b : boxes) {
                            double[] v = {cell[0] + b.x0() / s, cell[1] + b.y0() / s, cell[2] + b.z0() / s, cell[0] + b.x1() / s, cell[1] + b.y1() / s, cell[2] + b.z1() / s};
                            boolean meets = true;
                            for (int a = 0; a < 3; a++) meets &= v[a] < tube[a + 3] - 1e-6 && tube[a] < v[a + 3] - 1e-6;
                            if (meets) {
                                failures.add(shape.kind() + " d=" + shape.diameter() + " l=" + shape.tangentLength() + " " + shape.front() + " " + medium
                                        + ": lead from " + Arrays.toString(at) + " meets the collision of cell " + Arrays.toString(cell) + " " + Arrays.toString(v));
                                break;
                            }
                        }
                    }
                }
        }
        assertTrue(leads > 50, "leads checked: " + leads);
        assertTrue(failures.isEmpty(), failures.size() + " leads:\n" + String.join("\n", failures));
    }

    /**
     * The shaft trains' cases (the owner's sketch, 2026-12-01): every rotating machine's case stands at its shaft end, in the
     * cell column beside the shaft, the driver's on its +x and the driven machine's on its -x (a train laid back to back has
     * both on one side), its lid out; its data gland faces along the shaft toward the coupling, so its cable's first cell is
     * the one beside the shaft block, where the partner's starts; its FE gland faces the outboard end; it stands on the machine
     * (a post on its base, or brackets), never on a post from the ground. At every gated shape and constructor size, facing
     * north.
     */
    @Test
    void rotatingCasesStandAtTheShaftEndOnOneSideOfTheTrain() {
        var shapes = new LinkedHashSet<EquipmentShape>(EquipmentLayoutGoldenTest.shapes());
        shapes.addAll(ProcessUnitTest.everySize());
        var failures = new ArrayList<String>();
        var kinds = EnumSet.noneOf(EquipmentShape.Kind.class);
        for (var any : shapes) {
            if (!EquipmentServices.rotating(any.kind())) continue;
            var shape = any.withFront(EquipmentShape.Heading.NORTH);
            String name = shape.kind() + " d=" + shape.diameter() + " l=" + shape.tangentLength() + " P=" + shape.duty().power();
            try {
                var failure = shaftEndCase(shape, name);
                if (failure != null) failures.add(failure);
                else kinds.add(shape.kind());
            } catch (RuntimeException e) {
                failures.add(name + ": " + e);
            }
        }
        assertTrue(failures.isEmpty(), failures.size() + " shapes:\n" + String.join("\n", failures));
        assertTrue(kinds.containsAll(EnumSet.of(EquipmentShape.Kind.PUMP, EquipmentShape.Kind.MOTOR, EquipmentShape.Kind.GENERATOR,
                EquipmentShape.Kind.STEAM_TURBINE, EquipmentShape.Kind.COMPRESSOR, EquipmentShape.Kind.CENTRIFUGAL_COMPRESSOR,
                EquipmentShape.Kind.LIQUID_RING_PUMP, EquipmentShape.Kind.DRY_SCREW_PUMP, EquipmentShape.Kind.PLUNGER_PUMP)), kinds.toString());
    }

    /** The shaft-end rule at one north-facing rotating shape: null where it holds, else what fails. */
    static String shaftEndCase(EquipmentShape shape, String name) {
        var services = ShapeRasterizer.services(shape);
        var data = services.data();
        if (data == null) return name + ": no data socket";
        var place = services.place();
        if (place == null || !place.end()) return name + ": the case is not at the shaft end";
        if (place.support() == null && !(place.bottom() > .05)) return name + ": the case stands on a post from the ground";
        var end = ShapeRasterizer.shafts(shape).stream().filter(s -> s.dz() == 1).findFirst().orElse(null);
        if (end == null) return name + ": no shaft end along +z";
        int side = EquipmentServices.driver(shape.kind()) ? 1 : -1;
        if (place.front() != (side > 0 ? 5 : 4)) return name + ": the lid faces " + place.front();
        if (data.face() != 3) return name + ": the data gland faces " + data.face() + ", not along the shaft";
        if (services.power() != null && services.power().face() != 2) return name + ": the FE gland faces " + services.power().face();
        // The data cable's first cell (DataPorts.create): beside the shaft block, on the case's side, or up to three columns
        // beyond where the machine's coupling end fills those (the third on a large machine's base step, MotorDesign); at most
        // two cells back from the coupling face, the cells from it to the face free, so that the cable runs straight on beside
        // the shaft.
        int first = (int) Math.ceil(data.z() - .075), face = end.cell().z() + 1;
        int column = (int) Math.floor(data.x()), near = end.cell().x() + side;
        if ((column - near) * side < 0 || (column - near) * side > 3 || first > face || first < face - 2)
            return name + ": the data cable starts in column " + column + " row " + first + ", not beside the shaft block (" + near + ", " + face + ")";
        var layout = ShapeRasterizer.layout(shape);
        int y = (int) Math.floor(data.y());
        for (int row = first; row < face; row++) {
            var cell = new ShapeRasterizer.Cell(column, y, row);
            if (layout.shell().contains(cell) || layout.interior().contains(cell))
                return name + ": the data cable's way to the coupling face is blocked at " + cell;
        }
        return null;
    }

    /** The K-A gate at one shape: null where it holds or the shape has no socket, else what fails. */
    static String standardCase(EquipmentShape shape) {
        String name = shape.kind() + " d=" + shape.diameter() + " l=" + shape.tangentLength() + " P=" + shape.duty().power() + " " + shape.front();
        var services = ShapeRasterizer.services(shape);
        var data = services.data();
        if (data == null) return services.power() == null ? null : name + ": an FE socket without a data socket";
        var cases = services.enclosures();
        if (cases.size() != 1) return name + ": " + cases.size() + " cases";
        var c = cases.getFirst();
        double[] lo = c.low(), hi = c.high(), centre = c.centre();
        var n = LineGeometry.step(c.face());
        int depth = n[0] != 0 ? 0 : 2, width = 2 - depth;
        if (Math.abs(hi[width] - lo[width] - .40) > 1e-6 || Math.abs(hi[1] - lo[1] - .40) > 1e-6 || Math.abs(hi[depth] - lo[depth] - .25) > 1e-6)
            return name + ": case " + (hi[width] - lo[width]) + " x " + (hi[1] - lo[1]) + " x " + (hi[depth] - lo[depth]);
        // The ground: the frame's, or a machine table's deck where the pump or compressor stands on one (owner's pick, 2026-12-01).
        double ground = 0;
        if ((shape.kind() == EquipmentShape.Kind.PUMP || shape.kind() == EquipmentShape.Kind.CENTRIFUGAL_COMPRESSOR) && Math.abs(centre[1] - 1.2) > .02)
            for (var p : ShapeRasterizer.renderBody(shape, RenderDetail.NORMAL))
                if (p.material() == Mesh.Material.PUMP_BASE) ground = Math.max(ground, EquipmentServices.bounds(p.positions())[4]);
        if (Math.abs(centre[1] - ground - 1.2) > .02) return name + ": case centre " + centre[1] + " m up, its ground at " + ground + " m";
        double[] right = {n[2], 0, -n[0]};
        var sockets = new ArrayList<SocketGeometry.Socket>();
        sockets.add(data);
        if (services.power() != null) sockets.add(services.power());
        var body = ShapeRasterizer.renderBody(shape, RenderDetail.NORMAL);
        // Nothing cuts into the case (its own faces only touch its box).
        var inner = new double[6];
        for (int a = 0; a < 3; a++) {
            inner[a] = lo[a] + .03;
            inner[a + 3] = hi[a] - .03;
        }
        for (var p : body)
            if (EquipmentServices.touches(p.positions(), inner))
                return name + ": " + p.material() + " cuts into the case, " + Arrays.toString(EquipmentServices.bounds(p.positions()));
        // The data gland on the lid's left, the FE gland on its right; mirrored on a driven machine's case at its shaft end, so
        // that its data gland faces the coupling (the owner's sketch, 2026-12-01).
        int ds = services.place() != null ? services.place().dataSide() : -1;
        for (int k = 0; k < sockets.size(); k++) {
            var socket = sockets.get(k);
            int side = k == 0 ? ds : -ds;
            double[] out = {side * right[0] + 0., 0, side * right[2] + 0.}, faces = LineGeometry.step(socket.face());
            if (Math.abs(faces[0] - out[0]) + Math.abs(faces[1]) + Math.abs(faces[2] - out[2]) > 1e-9)
                return name + ": " + (k == 0 ? "data" : "FE") + " gland faces " + socket.face() + ", not the case's " + (side < 0 ? "left" : "right");
            double[] at = {socket.x(), socket.y(), socket.z()};
            for (int a = 0; a < 3; a++) {
                double want = a == width ? centre[a] + out[a] * (.2 + .04) : centre[a];
                if (Math.abs(at[a] - want) > 1e-6) return name + ": " + (k == 0 ? "data" : "FE") + " gland off the side's centre " + Arrays.toString(at);
            }
            // The room in front: from the case's side to 0.3 m past the gland's end, the gland's flange across.
            var zone = new double[6];
            for (int a = 0; a < 3; a++) {
                double from = a == width ? centre[a] + out[a] * .2 : centre[a] - .11, to = a == width ? centre[a] + out[a] * (.2 + .04 + .055 + .3) : centre[a] + .11;
                zone[a] = Math.min(from, to);
                zone[a + 3] = Math.max(from, to);
            }
            for (var p : body)
                if (EquipmentServices.touches(p.positions(), zone)) {
                    var b = EquipmentServices.bounds(p.positions());
                    return name + ": " + p.material() + " in front of the " + (k == 0 ? "data" : "FE") + " gland, " + Arrays.toString(b);
                }
            // The cable's lead runs from the gland out through the structure's own cells to the first free one
            // (DataPorts.create): no polygon of the equipment on that line.
            var layout = ShapeRasterizer.layout(shape);
            int axis = width, sign = out[axis] > 0 ? 1 : -1;
            double ahead = at[axis] - .075 * sign;
            int first = sign > 0 ? (int) Math.ceil(ahead) : (int) Math.floor(ahead) - 1;
            boolean reached = false;
            String stop = "8 shell cells";
            for (int step = 0; step < 8; step++) {
                int row = first + sign * step;
                var cell = new ShapeRasterizer.Cell(axis == 0 ? row : (int) Math.floor(at[0]), (int) Math.floor(at[1]), axis == 2 ? row : (int) Math.floor(at[2]));
                // DataPorts.create steps only through the casting's shell blocks; an interior block stops it, occupied.
                if (layout.interior().contains(cell)) {
                    stop = "interior after " + step;
                    break;
                }
                if (!layout.shell().contains(cell)) {
                    // DataPorts.create keeps the lead only to a free cell within 4 m of the socket.
                    double dx = cell.x() + .5 - at[0], dy = cell.y() + .5 - at[1], dz = cell.z() + .5 - at[2];
                    reached = dx * dx + dy * dy + dz * dz <= 16;
                    stop = "free after " + step + " at " + String.format("%.2f", Math.sqrt(dx * dx + dy * dy + dz * dz)) + " m";
                    break;
                }
                // From the gland's end outward: the gland and the case behind it are the case's own.
                var line = zone.clone();
                double tip = at[axis] + sign * .055;
                line[axis] = Math.max(row + 1e-4, sign > 0 ? tip : -1e9);
                line[axis + 3] = Math.min(row + 1 - 1e-4, sign < 0 ? tip : 1e9);
                if (line[axis] >= line[axis + 3]) continue;
                for (var p : body)
                    if (EquipmentServices.touches(p.positions(), line))
                        return name + ": " + p.material() + " on the cable's lead from the " + (k == 0 ? "data" : "FE") + " gland, in " + cell;
            }
            // Every kind (batch 2026-12-03-performance-mod-compat: the desalter's, cooling towers', heaters', converters' and large machines' leads ran past reach).
            if (!reached) return name + ": no free cell within 4 m on the cable's lead from the " + (k == 0 ? "data" : "FE") + " gland (" + stop + ")";
        }
        return null;
    }

    /**
     * A trickle-bed reactor's thermowells, alarms and quench handles are reached by a data cable (batch
     * 2026-12-23-test-world-hydroprocessing, fault 76: it had the channels and no socket): at every size and every side its
     * outlet can turn to, a case on its skirt's outside, or on a pilot's frame, with its lead clear of the outlet's pipe.
     */
    @Test
    void aReactorsSocketStandsClearOfItsOutletAtEverySide() {
        var kind = EquipmentShape.Kind.TRICKLE_BED_REACTOR;
        var fronts = new LinkedHashSet<EquipmentShape>(EquipmentLayoutGoldenTest.shapes());
        fronts.addAll(ProcessUnitTest.everySize());
        int checked = 0;
        for (var front : fronts) {
            if (front.kind() != kind || front.outlet() != 0) continue;
            for (int q = 0; q < EquipmentShape.CONNECTION_SIDES; q++) {
                if ((front.allowedOutlets() >> q & 1) == 0) continue;
                var shape = ProcessUnitTest.turned(front, q);
                var place = ShapeRasterizer.services(shape).place();
                assertNotNull(place, shape.toString());
                assertNull(standardCase(shape), shape + " outlet " + q);
                assertNotNull(place.support(), shape + ": on a post, outlet " + q);
                if (!TrickleBedReactorDesign.pilot(shape.diameter())) {
                    var axis = shape.transform().point(ProcessUnit.of(shape).fluidPoint);
                    double out = Math.hypot(place.centre()[0] - axis[0], place.centre()[2] - axis[2]);
                    assertTrue(out > shape.diameter() / 2 + TrickleBedReactorDesign.wall(shape.diameter()), shape + ": inside the skirt, outlet " + q);
                }
                checked++;
            }
        }
        assertTrue(checked > 40, "reactors checked: " + checked);
    }

    /**
     * An adsorber set's readings, alarms and handles are reached by a data cable (batch 2026-12-25-pressure-swing-adsorption, W3): at every
     * size and bed count one case on its first bed's skirt, on no post.
     */
    @Test
    void anAdsorberSetsSocketIsOnItsFirstBedsSkirt() {
        var beds = new TreeSet<Integer>();
        for (var shape : ProcessUnitTest.everySize()) {
            if (shape.kind() != EquipmentShape.Kind.ADSORBER) continue;
            var place = ShapeRasterizer.services(shape).place();
            assertNotNull(place, shape.toString());
            assertNotNull(place.support(), shape + ": on a post");
            assertNull(standardCase(shape), shape.toString());
            var axis = shape.transform().point(ProcessUnit.of(shape).fluidPoint);
            double out = Math.hypot(place.support()[0] - axis[0], place.support()[2] - axis[2]);
            assertEquals(shape.diameter() / 2, out, .15, shape + ": off the first bed's skirt");
            beds.add((int) shape.tangentLength());
        }
        assertTrue(beds.size() > 1, "bed counts checked: " + beds);
        for (int n = 2; n <= 4; n++) assertNull(standardCase(EquipmentShape.unit(EquipmentShape.Kind.ADSORBER, 2, n, EquipmentShape.Heading.NORTH, 2)), n + " beds");
    }

    /**
     * Only the electric still has a data port and takes a controller (owner, 2026-11-09), and an FE socket (batch
     * 2026-11-09-batch-distiller, W6); a cable reaches both its glands, nothing of the still in front of them or on their
     * leads (owner, 2026-11-10: the FE socket faced the skirt; the K-A gate), at every pot, option and heading.
     */
    @Test
    void onlyTheElectricStillHasSocketsAndCablesReachThem() {
        var kind = EquipmentShape.Kind.BATCH_STILL;
        var stills = new ArrayList<EquipmentShape>();
        for (double litres : UnitDesign.of(kind).sizes()) stills.add(EquipmentShape.unit(kind, litres, 1, EquipmentShape.Heading.NORTH, 0));
        stills.addAll(ProcessUnitTest.stillOptions());
        for (var still : stills)
            for (var heading : EquipmentShape.Heading.values()) {
                var shape = still.withFront(heading);
                var services = ShapeRasterizer.services(shape);
                var data = services.data();
                if (!EquipmentServices.electricStill(shape)) {
                    assertNull(data, shape + ": no data port on a fired still");
                    assertNull(services.power(), shape + ": no FE socket on a fired still");
                    continue;
                }
                assertNotNull(data, shape.toString());
                assertNotNull(services.power(), shape + ": the electric still's FE socket (W6)");
                assertNull(EquipmentServicesTest.standardCase(shape), shape + ": a cable reaches both glands (the K-A gate)");
            }
    }

    @Test
    void passiveVesselsKeepManualTopInstrumentsAndAutomaticUnitsHaveNone() {
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            var probes = EquipmentInstruments.of(shape).probes();
            if (EquipmentInstruments.automatic(shape.kind()))
                assertTrue(
                        probes.stream().noneMatch(EquipmentInstruments.Probe::manual),
                        shape.toString());
            // The three heads; a composition sensor's sample tap joins them where one fits (batch 2026-12-01-control-system):
            // low on a drum's front shell, on a sphere's top platform. SampleTapTest checks the tap's place.
            var heads =
                    probes.stream()
                            .filter(p -> p.quantity() != EquipmentInstruments.Quantity.COMPOSITION)
                            .toList();
            if (shape.kind() == EquipmentShape.Kind.DRUM) {
                assertEquals(
                        Set.of("pressure_top", "temperature_top", "level_body"),
                        heads.stream()
                                .map(EquipmentInstruments.Probe::id)
                                .collect(java.util.stream.Collectors.toSet()),
                        shape.toString());
                assertTrue(heads.stream().allMatch(EquipmentInstruments.Probe::top), shape.toString());
                if (!shape.orientation().horizontal())
                    assertEquals(2, EquipmentInstruments.of(shape).reserved().size());
            }
            if (shape.kind() == EquipmentShape.Kind.SPHERE) {
                assertEquals(3, heads.size(), shape.toString());
                for (var p : probes)
                    assertTrue(
                            p.centre()[1] > shape.support() + shape.diameter(),
                            "Head is not at the top platform");
            }
        }
    }

    @Test
    void fittedProbeRoutesQualifyAtConstructorSizeExtremesAndBothDetails() {
        var failures = new ArrayList<String>();
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            var probes = EquipmentInstruments.of(shape).probes();
            if (probes.isEmpty()) continue;
            var ids =
                    probes.stream()
                            .map(EquipmentInstruments.Probe::id)
                            .collect(java.util.stream.Collectors.toSet());
            for (var detail : RenderDetail.values()) {
                try {
                    var drawing = ShapeRasterizer.instrumentWiring(shape, ids, detail);
                    if (!drawing.unresolved().isEmpty())
                        failures.add(
                                shape.kind()
                                        + " "
                                        + shape.diameter()
                                        + " "
                                        + shape.tangentLength()
                                        + " "
                                        + detail
                                        + " "
                                        + drawing.unresolved());
                } catch (RuntimeException e) {
                    failures.add(
                            shape.kind()
                                    + " "
                                    + shape.diameter()
                                    + " "
                                    + detail
                                    + " "
                                    + e.getMessage());
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    @Test
    void orthogonalSurfaceRunsStayContinuousOnBothMeshDetails() {
        var shapes =
                List.of(
                        EquipmentShape.drum(
                                4,
                                8,
                                EquipmentShape.Orientation.VERTICAL,
                                EquipmentShape.Heading.NORTH,
                                3),
                        EquipmentShape.drum(
                                4,
                                8,
                                EquipmentShape.Orientation.HORIZONTAL,
                                EquipmentShape.Heading.NORTH,
                                3),
                        EquipmentShape.storage(
                                EquipmentShape.Kind.SPHERE, 6, 1, EquipmentShape.Heading.NORTH, 2),
                        EquipmentShape.unit(
                                EquipmentShape.Kind.EXCHANGER,
                                1.5,
                                8,
                                EquipmentShape.Heading.NORTH,
                                2));
        for (var shape : shapes)
            for (var detail : RenderDetail.values()) {
                var all =
                        EquipmentInstruments.of(shape).probes().stream()
                                .map(EquipmentInstruments.Probe::id)
                                .collect(java.util.stream.Collectors.toSet());
                var drawing = ShapeRasterizer.instrumentWiring(shape, all, detail);
                assertTrue(
                        drawing.unresolved().isEmpty(),
                        shape + " " + detail + " " + drawing.unresolved());
                assertFalse(drawing.runs().isEmpty());
                assertEquals(
                        1,
                        drawing.runs().stream().filter(r -> r.source().equals("baseline")).count());
                assertTrue(
                        drawing.polygons().stream()
                                .anyMatch(p -> p.material() == Mesh.Material.INSTRUMENT_CONDUIT));
                for (var p : InstrumentWiring.atlas(drawing.polygons())) {
                    for (double v : p.positions()) assertTrue(Double.isFinite(v));
                    for (double v : p.uvs())
                        assertTrue(
                                v >= -1e-8 && v <= 1 + 1e-8,
                                "Instrument finish escapes its atlas sprite");
                }
            }
    }

    @Test
    void surfaceFinishCoversTheRibbonWidthAtCurvedFacetJoints() {
        var shape =
                EquipmentShape.drum(
                        4, 8, EquipmentShape.Orientation.VERTICAL, EquipmentShape.Heading.NORTH, 3);
        var all =
                EquipmentInstruments.of(shape).probes().stream()
                        .map(EquipmentInstruments.Probe::id)
                        .collect(java.util.stream.Collectors.toSet());
        for (var detail : RenderDetail.values()) {
            var drawing = ShapeRasterizer.instrumentWiring(shape, all, detail);
            var finish = new ServiceSurface(drawing.polygons());
            var baseline =
                    drawing.runs().stream()
                            .filter(r -> r.source().equals("baseline"))
                            .findFirst()
                            .orElseThrow();
            int checked = 0;
            for (int i = 1; i + 1 < baseline.points().size(); i++)
                for (double dx : new double[] {-.0001, .0001})
                    for (double dz : new double[] {-.3, .3}) {
                        var point = baseline.points().get(i).clone();
                        point[0] += dx;
                        point[2] += dz * baseline.width();
                        assertDoesNotThrow(
                                () ->
                                        finish.ray(
                                                1,
                                                point,
                                                1,
                                                Set.of(Mesh.Material.INSTRUMENT_CONDUIT)),
                                detail + " has a ribbon-width gap at " + Arrays.toString(point));
                        checked++;
                    }
            assertTrue(checked >= 4, "The test must sample real native facet joints");
        }
    }

    @Test
    void exchangerConstructorPreviewIncludesAllFactoryTransmitters() {
        var shape = EquipmentShape.unit(
                EquipmentShape.Kind.EXCHANGER, 1.5, 8, EquipmentShape.Heading.NORTH, 2);
        var probes = EquipmentInstruments.of(shape).probes();
        assertEquals(4, probes.size());
        for (var detail : RenderDetail.values()) {
            var preview = new ServiceSurface(ShapeRasterizer.renderPreview(shape, detail));
            for (var probe : probes) {
                var face = preview.ray(0, probe.centre(), 1, Set.of(Mesh.Material.OPENING));
                assertEquals(probe.centre()[0] + .072, face[0], 1e-6, detail + " " + probe.id());
            }
        }
    }
}
