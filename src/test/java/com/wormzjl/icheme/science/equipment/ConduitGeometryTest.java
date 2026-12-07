package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ConduitGeometryTest {
    @Test
    void motorServiceCornersSweepBetweenTheSavedCollarRings() {
        // Fresh yard: M-103 and the pumparound power run turn between DOWN and NORTH.
        int down = 0, north = 2;
        var centered = new ConduitGeometry.Key(1 << down, 0);
        for (var medium : CableMedium.values()) {
            for (int sideways : new int[]{1, 9}) {
                var key = new ConduitGeometry.Key(centered.joints(), 0, medium)
                        .connect(north, sideways, -10);
                var bend = ConduitBend.fit(key.joints(), key.offsets(), medium.outside());
                assertNotNull(bend, "The saved connection should fit without a joint sphere");
                var first = bend.rings().getFirst();
                var last = bend.rings().getLast();
                assertArrayEquals(new double[]{.5, 0, .5}, first.origin(), 1e-9);
                assertArrayEquals(new double[]{.5 + sideways / 32.0, .1875, 0}, last.origin(), 1e-9);
                assertArrayEquals(new double[]{0, 1, 0}, first.axis(), 1e-9);
                assertArrayEquals(new double[]{0, 0, -1}, last.axis(), 1e-9);

                var body = ConduitGeometry.polygons(key, false).stream()
                        .filter(p -> p.material() == Mesh.Material.PIPE).toList();
                var boxes = ConduitGeometry.boxes(key);
                for (int face : new int[]{down, north}) {
                    var collar = new Mesh.Frame(key.point(face), LineGeometry.step(face), LineGeometry.ref(face));
                    int sides = PipeSizes.sides(medium.outside());
                    for (int side = 0; side < sides; side++) {
                        var point = collar.at(2 * Math.PI * side / sides, medium.outside() / 2, 0);
                        assertTrue(body.stream().anyMatch(p -> hasVertex(p, point)),
                                "The conduit must meet every vertex on the collar ring");
                    }
                }
                var interior = bend.rings().get(bend.rings().size() / 2).at(0, bend.radius(), 0);
                assertTrue(body.stream().anyMatch(p -> hasVertex(p, interior)));
                for (var facet : body) {
                    var vertices = facet.positions();
                    for (int i = 0; i < vertices.length; i += 3) {
                        double x = vertices[i], y = vertices[i + 1], z = vertices[i + 2];
                        assertTrue(boxes.stream().anyMatch(b -> x >= b[0] - 1e-9 && x <= b[3] + 1e-9
                                && y >= b[1] - 1e-9 && y <= b[4] + 1e-9
                                && z >= b[2] - 1e-9 && z <= b[5] + 1e-9));
                    }
                }
            }
        }
    }

    private static int pack(int u, int v) {
        return (u & 31) | (v & 31) << 5;
    }

    @Test
    void anAirCoolersGlandOffsetIsCarriedThroughTheTurnIntoTheFirstStraightCell() {
        // Gland on the south face of the entry cell, 11 steps west and 10 down; the run drops, then heads east.
        int[] in = {3, 1, 4}, out = {0, 5, 5};
        var points = ConduitGeometry.carried(in, out, pack(-11, -10), 0);
        // On faces 0 and 1, u is z and v is x: the drop keeps x = -11 and starts at the centre along z.
        assertArrayEquals(new int[] {pack(0, -11), 0}, points);
    }

    @Test
    void aCarriedOffsetTowardALaterTurnsExitIsLimited() {
        var east = ConduitGeometry.carried(new int[] {3, 1, 4}, new int[] {0, 5, 5}, pack(14, -10), 0);
        assertEquals(pack(0, ConduitGeometry.KEEP), east[0]);
        var west = ConduitGeometry.carried(new int[] {3, 1, 5}, new int[] {0, 4, 4}, pack(14, -10), 0);
        assertEquals(pack(0, 14), west[0]);
    }

    @Test
    void aStraightFirstCellTakesTheWholeOffset() {
        assertArrayEquals(new int[] {0}, ConduitGeometry.carried(new int[] {3, 3}, new int[] {2, 2}, pack(-11, -10), 0));
    }

    @Test
    void withTwoOffCentreEndsAndOnlyTurnsBetweenTheFirstEndHolds() {
        // Cell 0 enters from the south and drops; cell 1 enters from above and leaves east, both ends off-centre and each
        // 4/32 m or 6/32 m from the face its turn leaves through, so neither turn fits one bend.
        int first = pack(-11, -10), last = pack(12, 9);
        assertArrayEquals(new int[] {pack(0, -11)},
                ConduitGeometry.carried(new int[] {3, 1}, new int[] {0, 5}, first, last));
        // Reversed, the east end holds: the rise keeps z = 9 and starts at the centre along x.
        assertArrayEquals(new int[] {pack(9, 0)},
                ConduitGeometry.carried(new int[] {5, 0}, new int[] {1, 3}, last, first));
    }

    @Test
    void aTurnWhereOneBendFitsTakesTheWholeOffset() {
        // The cooler's gland turning up, away from the face it lies near: one continuous bend fits, nothing is carried.
        assertArrayEquals(new int[] {0}, ConduitGeometry.carried(new int[] {3, 0}, new int[] {1, 1}, pack(-11, -10), 0));
    }

    @Test
    void theCarriedEntryCellDrawsAsOneFlatElbow() {
        var entry = new ConduitGeometry.Key(0, 0, CableMedium.POWER).connect(3, -11, -10).connect(0, 0, -11);
        var drop = new ConduitGeometry.Key(0, 0, CableMedium.POWER).connect(1, 0, -11).connect(5, 0, 0);
        var run = new ConduitGeometry.Key(0, 0, CableMedium.POWER).connect(4, 0, 0).connect(5, 0, 0);
        for (var key : new ConduitGeometry.Key[] {entry, drop, run})
            assertFalse(ConduitGeometry.polygons(key).isEmpty());
        assertEquals(entry.point(3)[0], entry.point(0)[0], 1e-9);
        assertEquals(entry.point(0)[0], drop.point(1)[0], 1e-9);
        assertEquals(.5 - 11 / 32.0, entry.point(0)[0], 1e-9);
        assertFalse(ConduitGeometry.polygons(entry.connect(4, 0, 0)).isEmpty());
    }

    private static boolean hasVertex(Mesh.Polygon polygon, double[] point) {
        var vertices = polygon.positions();
        for (int i = 0; i < vertices.length; i += 3)
            if (Math.abs(vertices[i] - point[0]) + Math.abs(vertices[i + 1] - point[1])
                    + Math.abs(vertices[i + 2] - point[2]) < 1e-8) return true;
        return false;
    }

    @Test
    void branchingAnOffsetLineKeepsEveryBuiltFaceConnectedToItsBody() {
        for (int missing = 0; missing < 6; missing++)
            for (int shifted = 0; shifted < 6; shifted++)
                if (shifted != missing)
                    for (int u : new int[] {-12, 0, 12})
                        for (int v : new int[] {-12, 12}) {
                            int mask = 63 & ~(1 << missing) & ~(1 << (missing ^ 1));
                            if ((mask & 1 << shifted) == 0) continue;
                            var key =
                                    new ConduitGeometry.Key(
                                            mask, LineGeometry.Key.offsets(shifted, u, v));
                            var polygons = ConduitGeometry.polygons(key, false);
                            var point = key.point(shifted);
                            int axis = LineGeometry.axis(shifted);
                            for (int corner = 0; corner < PipeSizes.sides(.125); corner++) {
                                var expected =
                                        new Mesh.Frame(
                                                        point,
                                                        LineGeometry.step(shifted),
                                                        LineGeometry.ref(shifted))
                                                .at(
                                                        2
                                                                * Math.PI
                                                                * corner
                                                                / PipeSizes.sides(.125),
                                                        .0625,
                                                        0);
                                boolean found = false;
                                for (var p : polygons)
                                    if (p.material() == Mesh.Material.PIPE)
                                        for (int k = 0; k < p.positions().length; k += 3)
                                            if (Math.abs(p.positions()[k] - expected[0])
                                                            + Math.abs(
                                                                    p.positions()[k + 1]
                                                                            - expected[1])
                                                            + Math.abs(
                                                                    p.positions()[k + 2]
                                                                            - expected[2])
                                                    < 1e-8) found = true;
                                assertTrue(
                                        found,
                                        "Junction body stops short of offset connector: "
                                                + key
                                                + " / axis="
                                                + axis
                                                + " corner="
                                                + corner);
                            }
                        }
    }

    @Test
    void drumTerminalPadsTouchTheShellAndPreferFaceCentres() {
        for (var heading : EquipmentShape.Heading.values())
            for (var orientation :
                    new EquipmentShape.Orientation[] {
                        EquipmentShape.Orientation.VERTICAL, EquipmentShape.Orientation.HORIZONTAL
                    })
                for (double diameter : new double[] {EquipmentShape.minDiameter(EquipmentShape.Kind.DRUM, orientation), 2, 10})
                    for (int length : new int[] {1, 4, 12}) {
                        var s =
                                EquipmentShape.drum(
                                        diameter,
                                        length,
                                        orientation,
                                        heading,
                                        EquipmentShape.defaultSupport(diameter, orientation));
                        var socket = SocketGeometry.data(s);
                        assertNotNull(socket);
                        var n = LineGeometry.step(socket.face());
                        var back =
                                new double[] {
                                    socket.x() - .04 * n[0],
                                    socket.y() - .04 * n[1],
                                    socket.z() - .04 * n[2]
                                };
                        assertTrue(
                                ShapeRasterizer.inside(
                                        s,
                                        back[0] - .02 * n[0],
                                        back[1] - .02 * n[1],
                                        back[2] - .02 * n[2]),
                                s.toString());
                        assertFalse(
                                ShapeRasterizer.inside(
                                        s,
                                        back[0] + .06 * n[0],
                                        back[1] + .06 * n[1],
                                        back[2] + .06 * n[2]),
                                s.toString());
                        assertTrue(Double.isFinite(socket.x() + socket.y() + socket.z()));
                        int axis = LineGeometry.axis(socket.face());
                        double[] p = {socket.x(), socket.y(), socket.z()};
                        var housing = ShapeRasterizer.services(s).enclosures().getFirst().centre();
                        for (int k = 0; k < 3; k++)
                            if (k != axis)
                                assertEquals(
                                        housing[k],
                                        p[k],
                                        1e-10,
                                        "Gland is centred on the actual enclosure face");
                    }
    }

    @Test
    void motorAndGeneratorConnectorsFaceOppositeSidesAtEveryHeading() {
        for (var kind :
                new EquipmentShape.Kind[] {
                    EquipmentShape.Kind.MOTOR, EquipmentShape.Kind.GENERATOR
                })
            for (var heading : EquipmentShape.Heading.values())
                for (double size : new double[] {.75, 22, 400, 500, 1000, 20000}) {
                    var shape = EquipmentShape.unit(kind, size, 1, heading, 0);
                    var data = SocketGeometry.data(shape);
                    var power = SocketGeometry.power(shape);
                    assertNotNull(data, shape.toString());
                    assertNotNull(power, shape.toString());
                    assertEquals(data.face() ^ 1, power.face(), shape.toString());
                    assertEquals(data.y(), power.y(), 1e-12, shape.toString());
                    var transverse = LineGeometry.step(data.face());
                    if (transverse[0] != 0)
                        assertEquals(data.z(), power.z(), 1e-12, shape.toString());
                    else assertEquals(data.x(), power.x(), 1e-12, shape.toString());
                    var n = LineGeometry.step(power.face());
                    assertTrue(
                            (power.x() - data.x()) * n[0] + (power.z() - data.z()) * n[2] > .25,
                            shape.toString());
                }
    }

    @Test
    void everyMediumBuildsWellFormedStraightElbowAndTeeMeshes() {
        for (var medium : CableMedium.values())
            for (int joints : new int[] {48, 36, 52})
                for (var p : ConduitGeometry.polygons(new ConduitGeometry.Key(joints, 0, medium))) {
                    for (double v : p.positions()) assertTrue(Double.isFinite(v));
                    assertEquals(p.size() * 2, p.uvs().length);
                    assertEquals(p.size() * 3, p.normals().length);
                }
    }

    @Test
    void insulatedEndsAreClosedAndBothKindsCarryDifferentSymbolsOnEveryStraightHeading() {
        for (int axis = 0; axis < 3; axis++) {
            int face = 2 * axis, mask = 3 << face;
            var data = ConduitGeometry.polygons(new ConduitGeometry.Key(mask, 0, CableMedium.DATA));
            var power =
                    ConduitGeometry.polygons(new ConduitGeometry.Key(mask, 0, CableMedium.POWER));
            for (var medium : CableMedium.values()) {
                var polygons = medium == CableMedium.DATA ? data : power;
                var ends =
                        polygons.stream()
                                .filter(p -> p.material() == Mesh.Material.OPENING && p.size() == 8)
                                .toList();
                assertEquals(
                        2,
                        ends.size(),
                        "Both insulated cut ends must block the view through the conduit");
                assertTrue(
                        polygons.stream()
                                        .filter(
                                                p ->
                                                        p.material() == Mesh.Material.OPENING
                                                                && p.size() != 8)
                                        .count()
                                >= 12,
                        "Repeating symbols must be visible from all four sides");
                for (var end : ends)
                    for (int v = 0; v < end.size(); v++) {
                        int dim = LineGeometry.axis(face);
                        double at = end.positions()[3 * v + dim];
                        assertTrue(
                                Math.abs(at - .002) < 1e-9 || Math.abs(at - .998) < 1e-9,
                                "Caps are recessed to avoid shared coplanar faces");
                        assertEquals(0, Math.abs(end.normals()[3 * v + dim]) - 1, 1e-12);
                    }
            }
            assertNotEquals(
                    data.stream()
                            .filter(p -> p.material() == Mesh.Material.OPENING)
                            .map(p -> java.util.Arrays.toString(p.positions()))
                            .toList(),
                    power.stream()
                            .filter(p -> p.material() == Mesh.Material.OPENING)
                            .map(p -> java.util.Arrays.toString(p.positions()))
                            .toList(),
                    "Power and data symbols differ geometrically");
        }
    }

    @Test
    void wideningSavedRackCablesKeepsTheirEndCoordinates() {
        for (int facing = 2; facing < 6; facing++)
            for (int corner = RackGeometry.STRAIGHT; corner <= RackGeometry.TEE; corner++) {
                var rack = new RackGeometry.Rack(facing, corner);
                int arms = RackGeometry.runs(rack);
                if (Integer.bitCount(arms) != 2) continue;
                var old = new RackGeometry.Lane(0, 1, arms, arms, PipeSizes.code(.0625));
                var current =
                        new RackGeometry.Lane(
                                0, 1, arms, arms, PipeSizes.code(CableMedium.DATA.outside()));
                var saved = new ConduitGeometry.Key(arms, 0, CableMedium.DATA);
                for (int face = 0; face < 6; face++)
                    if ((arms & 1 << face) != 0) {
                        int point =
                                RackGeometry.point(
                                        rack, old.option(), old.width(), old.diameter(), face);
                        saved = saved.connect(face, signed(point & 31), signed(point >> 5 & 31));
                    }
                var caps =
                        ConduitGeometry.lane(rack, current, saved).stream()
                                .filter(p -> p.material() == Mesh.Material.OPENING && p.size() == 8)
                                .toList();
                assertEquals(2, caps.size());
                for (int face = 0; face < 6; face++)
                    if ((arms & 1 << face) != 0) {
                        var expected = saved.point(face);
                        var normal = LineGeometry.step(face);
                        var matching =
                                caps.stream()
                                        .filter(
                                                p ->
                                                        p.normals()[0] * normal[0]
                                                                        + p.normals()[1] * normal[1]
                                                                        + p.normals()[2] * normal[2]
                                                                > .99)
                                        .findFirst()
                                        .orElseThrow();
                        var centre = new double[3];
                        for (int v = 0; v < matching.size(); v++)
                            for (int k = 0; k < 3; k++)
                                centre[k] += matching.positions()[3 * v + k] / matching.size();
                        for (int k = 0; k < 3; k++)
                            assertEquals(
                                    expected[k] - .002 * normal[k],
                                    centre[k],
                                    1e-10,
                                    "Saved cable end moved with its diameter");
                    }
            }
    }

    private static int signed(int value) {
        return value >= 16 ? value - 32 : value;
    }

    @Test
    void serviceSocketsClearTheCastingsAcrossEveryEquipmentFamily() {
        var kinds = java.util.EnumSet.noneOf(EquipmentShape.Kind.class);
        var buried = new java.util.ArrayList<String>();
        for (var shape : EquipmentLayoutGoldenTest.shapes()) {
            kinds.add(shape.kind());
            var data = SocketGeometry.data(shape);
            var power = SocketGeometry.power(shape);
            if (data != null) {
                checkClear(shape, data, buried);
            }
            if (power != null) {
                checkClear(shape, power, buried);
            }
            var node = ShapeRasterizer.fluidCell(shape);
            for (var socket : InstrumentGeometry.sockets(shape, node)) {
                assertTrue(Double.isFinite(socket.x() + socket.y() + socket.z()), shape.toString());
            }
        }
        assertEquals(java.util.EnumSet.allOf(EquipmentShape.Kind.class), kinds);
        assertTrue(buried.isEmpty(), "Sockets buried in castings:\n" + String.join("\n", buried));
    }

    /** A large machine's data and FE glands sit on the two sides of its one standard case (K-A), level and opposite. */
    @Test
    void largeMotorPortsShareTheStandardCase() {
        for (var kind :
                new EquipmentShape.Kind[] {
                    EquipmentShape.Kind.MOTOR, EquipmentShape.Kind.GENERATOR
                })
            for (double kw : new double[] {500, 1000, 20000}) {
                var shape = EquipmentShape.unit(kind, kw, 1, EquipmentShape.Heading.NORTH, 0);
                var service = ShapeRasterizer.services(shape);
                var data = service.data();
                var power = service.power();
                assertEquals(data.face() ^ 1, power.face());
                assertFalse(data.junctionBox());
                assertFalse(power.junctionBox());
                assertEquals(1, service.enclosures().size());
                var centre = service.enclosures().getFirst().centre();
                assertEquals(data.y(), power.y(), 1e-10);
                assertEquals(centre[0], (data.x() + power.x()) / 2, 1e-10);
                assertEquals(centre[2], (data.z() + power.z()) / 2, 1e-10);
            }
    }

    @Test
    void shortConnectorLeadsDoNotFoldBackAndOverlappingGlandsNeedNoExtraLead() {
        for (var medium : CableMedium.values()) {
            var n = new double[] {1, 0, 0};
            assertTrue(ConduitGeometry.lead(n, new double[] {-.02, 0, 0}, n, medium).isEmpty());
            for (double distance : new double[] {.065, .2}) {
                var end = new double[] {distance, 0, 0};
                var lead = ConduitGeometry.lead(n, end, n, medium);
                assertFalse(lead.isEmpty(), "a conduit end beyond the gland gets a lead");
                double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
                for (var polygon : lead)
                    for (int i = 0; i < polygon.positions().length; i += 3) {
                        low = Math.min(low, polygon.positions()[i]);
                        high = Math.max(high, polygon.positions()[i]);
                    }
                assertEquals(0, low, 1e-9, "the lead starts at the socket face");
                assertEquals(distance, high, 1e-9, "the lead reaches the conduit end and does not fold past it");
            }
        }
    }

    @Test
    void shortOffsetLeadMeetsThePlacedConduitFace() {
        var outward = new double[] {1, 0, 0};
        var entry = new double[] {.065, .0153, 0};
        for (var medium : CableMedium.values()) {
            var polygons = ConduitGeometry.lead(outward, entry, outward, medium);
            assertFalse(polygons.isEmpty());
            boolean reachesEntry = false;
            for (var polygon : polygons) {
                var positions = polygon.positions();
                for (int i = 0; i < positions.length; i += 3) {
                    assertTrue(positions[i] <= entry[0] + 1e-9);
                    if (Math.abs(positions[i] - entry[0]) < 1e-9) reachesEntry = true;
                }
            }
            assertTrue(reachesEntry);
        }
    }

    @Test
    void socketOpeningIsRecessedBehindTheIdentificationRing() {
        for (var medium : CableMedium.values()) {
            var ring = medium == CableMedium.DATA ? Mesh.Material.GUARD : Mesh.Material.ACTUATOR;
            for (boolean compact : new boolean[] {false, true}) {
                var polygons =
                        SocketGeometry.polygons(
                                new double[3], new double[] {1, 0, 0},
                                false, medium, RenderDetail.NORMAL, compact);
                var darkFaces =
                        polygons.stream().filter(p -> p.material() == Mesh.Material.OPENING).toList();
                assertFalse(darkFaces.isEmpty());
                double ringFront = Double.NEGATIVE_INFINITY;
                for (var p : polygons)
                    if (p.material() == ring)
                        for (int i = 0; i < p.positions().length; i += 3) ringFront = Math.max(ringFront, p.positions()[i]);
                assertTrue(Double.isFinite(ringFront), "the socket draws its identification ring");
                for (var p : darkFaces)
                    for (int i = 0; i < p.positions().length; i += 3)
                        assertTrue(p.positions()[i] < ringFront - 1e-6, "the dark opening sits behind the ring's front");
            }
        }
    }

    private static void checkClear(
            EquipmentShape shape, SocketGeometry.Socket socket, java.util.List<String> buried) {
        assertTrue(Double.isFinite(socket.x() + socket.y() + socket.z()), shape.toString());
        var n = LineGeometry.step(socket.face());
        if (ShapeRasterizer.inside(
                shape, socket.x() + .06 * n[0], socket.y() + .06 * n[1], socket.z() + .06 * n[2]))
            buried.add(shape + " / " + socket);
    }
}
