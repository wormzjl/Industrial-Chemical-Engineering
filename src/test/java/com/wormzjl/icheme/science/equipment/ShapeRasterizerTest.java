package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Clash;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Connection;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import com.wormzjl.icheme.science.math.DeterministicMath;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static com.wormzjl.icheme.science.equipment.EquipmentShape.drum;
import static org.junit.jupiter.api.Assertions.*;

class ShapeRasterizerTest {
    /**
     * What the client and the server ask of every machine once a second (its node's cell, ports, shafts, instrument places)
     * stays known in a plant of more shapes than the facets' cache holds; so do the parts drawn every frame (batch
     * 2026-12-30-reactor-world-crash: a refinery of 107 shapes rebuilt them all each second, 90 to 200 ms on the render thread).
     */
    @Test
    void aPlantOfManyShapesKeepsWhatIsAskedOfThemEachTick() {
        var design = UnitDesign.of(Kind.AIR_COOLER);
        int span = design.defaultLength(design.minSize());
        var cooler = EquipmentShape.designed(Kind.AIR_COOLER, design.minSize(), span, Heading.NORTH, design.defaultSupport(design.minSize(), span), ProcessUnit.Bank.ONE);
        var layout = ShapeRasterizer.layout(cooler);
        var ports = ShapeRasterizer.ports(cooler);
        var shafts = ShapeRasterizer.shafts(cooler);
        var nodes = ShapeRasterizer.fluidCells(cooler);
        var instruments = ShapeRasterizer.instruments(cooler);
        var moving = ShapeRasterizer.moving(cooler);
        assertFalse(moving.isEmpty());
        var asked = new HashSet<EquipmentShape>();
        for (var heading : Heading.values())
            for (int size = 3; size <= 7; size++)
                for (int length = 4; length <= 8; length++) {
                    var vessel = drum(.5 * size, length, Orientation.HORIZONTAL, heading, 2, List.of(), false);
                    assertNotNull(ShapeRasterizer.fluidCell(vessel));
                    asked.add(vessel);
                }
        assertEquals(100, asked.size());
        assertSame(layout, ShapeRasterizer.layout(cooler));
        assertSame(ports, ShapeRasterizer.ports(cooler));
        assertSame(shafts, ShapeRasterizer.shafts(cooler));
        assertSame(nodes, ShapeRasterizer.fluidCells(cooler));
        assertSame(instruments, ShapeRasterizer.instruments(cooler));
        assertSame(moving, ShapeRasterizer.moving(cooler));
    }

    @Test
    void aDrumBootShadowsTheJointAndKeepsTheStraightWallLitBelowIt() {
        var shape = drum(4, 10, Orientation.HORIZONTAL, Heading.EAST, 6, List.of(), true);
        var boot = shape.bootPlace();
        assertNotNull(boot);
        double radius = shape.radius(), bootRadius = boot.diameter() / 2;
        var transform = shape.transform();
        for (var detail : RenderDetail.values()) {
            int shadedSides = 0, litSides = 0;
            for (var polygon : ShapeRasterizer.renderBody(shape, detail)) {
                if (polygon.material() != Material.SHELL) continue;
                var positions = polygon.positions();
                for (int corner = 0; corner < polygon.size(); corner++) {
                    int i = 3 * corner;
                    var local = transform.local(new double[]{positions[i], positions[i + 1], positions[i + 2]});
                    double axial = local[1] - boot.station(), across = local[2] - shape.axis();
                    double down = shape.axis() - local[0], light = polygon.contactLight(corner);
                    int side = 1 << ((axial > 0 ? 1 : 0) + (across > 0 ? 2 : 0));
                    if (light < 1 - 1e-9) {
                        assertTrue(Math.hypot(axial, across) <= bootRadius + 1e-9);
                        assertTrue(down < radius + .25);
                        assertEquals(0, polygon.normals()[i + 1], 1e-9, "the boot's normal stays horizontal");
                        if (Math.abs(axial) > .02 && Math.abs(across) > .02 && light <= .71) shadedSides |= side;
                    } else if (down > radius + .25 && Math.abs(Math.hypot(axial, across) - bootRadius) < 1e-9
                            && Math.abs(axial) > .02 && Math.abs(across) > .02) {
                        litSides |= side;
                    }
                }
            }
            assertEquals(0b1111, shadedSides, detail + " shades all quadrants at the joint");
            assertEquals(0b1111, litSides, detail + " leaves all quadrants lit farther down");
        }
    }

    /**
     * W5 (batch 2026-11-03-rotating-machinery, reading A58; K-A, batch 2026-12-01-equipment-visual-refinements): an air
     * cooler's and an induced-draft tower's FE port, the cell inside its service case behind the FE gland, is a cell of its
     * layout at the case's height (1.2 m) on an outside face, with one free block between it and every nozzle's pipe block,
     * in every size, bank and heading.
     */
    @Test
    void aFanUnitsTerminalIsAnOutsideCellAtTheCaseClearOfItsNozzles() {
        var shapes = new java.util.ArrayList<EquipmentShape>();
        for (var heading : Heading.values()) {
            var cooler = UnitDesign.of(Kind.AIR_COOLER);
            for (double d : new double[]{cooler.minSize(), cooler.maxSize()})
                for (var bank : List.of(ProcessUnit.Bank.ONE, new ProcessUnit.Bank(3, 2), new ProcessUnit.Bank(ProcessUnit.Bank.MAX_PARALLEL, ProcessUnit.Bank.MAX_SERIES))) {
                    int length = cooler.defaultLength(d);
                    shapes.add(EquipmentShape.designed(Kind.AIR_COOLER, d, length, heading, cooler.defaultSupport(d, length), bank));
                }
            var tower = UnitDesign.of(Kind.INDUCED_DRAFT_COOLING_TOWER);
            for (double d : new double[]{tower.minSize(), tower.maxSize()})
                for (var bank : List.of(TowerBank.ONE, new TowerBank(3, 2)))
                    shapes.add(EquipmentShape.designed(Kind.INDUCED_DRAFT_COOLING_TOWER, d, tower.defaultLength(d), heading, 0, ProcessUnit.Bank.ONE).withTowerBank(bank));
        }
        for (var shape : shapes) {
            var terminal = ShapeRasterizer.terminal(shape);
            assertNotNull(terminal, shape.toString());
            var layout = ShapeRasterizer.layout(shape);
            var occupied = new HashSet<ShapeRasterizer.Cell>(layout.shell());
            occupied.addAll(layout.interior());
            assertTrue(layout.shell().contains(terminal), shape + ": its terminal " + terminal + " is a shell cell");
            assertEquals(1, terminal.y(), shape + ": at the standard case's height");
            boolean outside = false;
            for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}})
                outside |= !occupied.contains(new ShapeRasterizer.Cell(terminal.x() + d[0], terminal.y(), terminal.z() + d[2]));
            assertTrue(outside, shape + ": on an outside face");
            for (var port : ShapeRasterizer.ports(shape)) {
                int dx = Math.abs(terminal.x() - port.cell().x() - port.dx()), dy = Math.abs(terminal.y() - port.cell().y() - port.dy()), dz = Math.abs(terminal.z() - port.cell().z() - port.dz());
                assertTrue(Math.max(dx, Math.max(dy, dz)) >= 2, shape + ": a free block between its terminal and a nozzle's pipe");
            }
        }
        assertNull(ShapeRasterizer.terminal(EquipmentShape.designed(Kind.NATURAL_DRAFT_COOLING_TOWER, 40, com.wormzjl.icheme.science.fluid.network.CoolingTower.naturalHeight(40), Heading.NORTH, 0, ProcessUnit.Bank.ONE)),
                "a natural-draught tower has no fans");
    }

    @Test
    void aDedicatedServerLaysOutKeysAndCollidesWithoutFacets() {
        // ShapeRasterizer.serverOnly (2026-10-16): a dedicated server drops a geometry's facets once it is laid out. Its
        // layout, cell keys, ports and solids must be the drawing side's, and it must refuse to draw a cell.
        var shapes = List.of(drum(3, 9, Orientation.VERTICAL, Heading.NORTH, 4), drum(2, 6, Orientation.HORIZONTAL, Heading.EAST, 1),
                EquipmentShape.column(3, ColumnTrays.simple(12, 6), Heading.NORTH, 4), EquipmentShape.unit(Kind.AIR_COOLER, 3, 6, Heading.NORTH, 4));
        var drawn = new java.util.ArrayList<Object>();
        for (var shape : shapes) drawn.add(serverView(shape));
        try {
            ShapeRasterizer.drawing(false);
            for (int k = 0; k < shapes.size(); k++) assertEquals(drawn.get(k), serverView(shapes.get(k)), shapes.get(k).toString());
            var cell = ShapeRasterizer.layout(shapes.getFirst()).shell().getFirst();
            assertThrows(IllegalStateException.class, () -> ShapeRasterizer.surface(ShapeRasterizer.key(shapes.getFirst(), cell.x(), cell.y(), cell.z())));
        } finally {
            ShapeRasterizer.drawing(true);
        }
    }

    /** What a server reads of a vessel: its layout, each shell cell's key and solid with a 0.1 m pipe on every nozzle, and its ports. */
    private static List<Object> serverView(EquipmentShape shape) {
        var layout = ShapeRasterizer.layout(shape);
        var keys = new java.util.ArrayList<Object>();
        var piped = new double[shape.nozzles().size()];
        java.util.Arrays.fill(piped, .1);
        for (var cell : layout.shell()) {
            var key = ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z(), ShapeRasterizer.cellCodes(shape, cell, piped));
            keys.add(List.of(key, ShapeRasterizer.solid(key)));
        }
        return List.of(layout, keys, ShapeRasterizer.ports(shape));
    }

    /**
     * Bare drums (small, odd, half-metre and largest), drums on skirts, lying drums on saddles facing each way, columns
     * (a crude column with two pumparounds on its least skirt, and the smallest diameter with four pumparounds, two draws
     * and steam), and units at their smallest, odd and largest sizes. (0.5, 5) lying puts a saddle face exactly on a cell
     * plane; (10, 60) is the report's largest vessel.
     */
    private static final List<EquipmentShape> SHAPES = List.of(new EquipmentShape(1, 1), new EquipmentShape(2, 3),
            new EquipmentShape(2.5, 2), new EquipmentShape(3, 9), new EquipmentShape(4, 5), new EquipmentShape(10, 60),
            drum(2, 3, Orientation.VERTICAL, Heading.NORTH, 4), drum(6, 10, Orientation.VERTICAL, Heading.EAST, 5),
            drum(2.5, 2, Orientation.HORIZONTAL, Heading.WEST, 1), drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2),
            drum(1.5, 5, Orientation.HORIZONTAL, Heading.SOUTH, 1), drum(4, 12, Orientation.HORIZONTAL, Heading.EAST, 1),
            drum(3, 9, Orientation.HORIZONTAL, Heading.EAST, EquipmentShape.minimumBootSupport(3, 9),
                    EquipmentShape.defaultConnections(3, 9, Orientation.HORIZONTAL, EquipmentShape.minimumBootSupport(3, 9), true), true),
            // Boot drums (owner decision 2026-10-25: the outlets at the front end, the oil between the boot and the front head):
            // the least lying drum 6 m long (owner request: a boot from 6 m; its oil leaves the front head) and an 8 m drum 7 m long.
            drum(1.5, 6, Orientation.HORIZONTAL, Heading.SOUTH, EquipmentShape.minimumBootSupport(1.5, 6), List.of(), true),
            drum(8, 7, Orientation.HORIZONTAL, Heading.WEST, EquipmentShape.minimumBootSupport(8, 7),
                    EquipmentShape.defaultConnections(8, 7, Orientation.HORIZONTAL, EquipmentShape.minimumBootSupport(8, 7), true), true),
            // Bottom outlets turned (owner request 2026-10-25) to the left, the back and the right.
            drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4, EquipmentShape.defaultConnections(3, 4, Orientation.VERTICAL, 4, false, 1), false, 1),
            drum(6, 10, Orientation.VERTICAL, Heading.EAST, 5, EquipmentShape.defaultConnections(6, 10, Orientation.VERTICAL, 5, false, 2), false, 2),
            drum(1, 4, Orientation.VERTICAL, Heading.SOUTH, EquipmentShape.minimumSkirt(1),
                    EquipmentShape.defaultConnections(1, 4, Orientation.VERTICAL, EquipmentShape.minimumSkirt(1), false, 3), false, 3),
            EquipmentShape.column(3, ColumnTrays.simple(12, 6), Heading.SOUTH, 4),
            EquipmentShape.column(1.5, new ColumnTrays(25, 13, List.of(8), List.of(26), List.of(new ColumnTrays.Pumparound(6, 4), new ColumnTrays.Pumparound(15, 13))),
                    Heading.EAST, EquipmentShape.minimumSkirt(1.5)),
            EquipmentShape.column(.5, new ColumnTrays(30, 15, List.of(8, 20), List.of(31), List.of(new ColumnTrays.Pumparound(6, 4),
                    new ColumnTrays.Pumparound(12, 10), new ColumnTrays.Pumparound(18, 16), new ColumnTrays.Pumparound(26, 24))), Heading.NORTH, EquipmentShape.minimumSkirt(.5)),
            EquipmentShape.unit(Kind.EXCHANGER, .75, 3, Heading.NORTH, 2), EquipmentShape.unit(Kind.EXCHANGER, .75, 3, Heading.EAST, 2),
            EquipmentShape.unit(Kind.EXCHANGER, 2.5, 12, Heading.WEST, 3), EquipmentShape.unit(Kind.KETTLE, .5, 2, Heading.SOUTH, 2),
            EquipmentShape.unit(Kind.KETTLE, 2, 10, Heading.EAST, 2), EquipmentShape.unit(Kind.AIR_COOLER, 3, 6, Heading.NORTH, 5),
            EquipmentShape.unit(Kind.EJECTOR, .1, 1, Heading.NORTH, 1), EquipmentShape.unit(Kind.EJECTOR, .3, 1, Heading.EAST, 5),
            EquipmentShape.unit(Kind.EJECTOR, PipeSizes.MAX_OUTSIDE, 1, Heading.WEST, 2), EquipmentShape.unit(Kind.PUMP, .05, 1, Heading.NORTH, 0),
            EquipmentShape.unit(Kind.PUMP, .4, 1, Heading.EAST, 0), EquipmentShape.unit(Kind.COMPRESSOR, .15, 2, Heading.SOUTH, ProcessUnit.minSupport(Kind.COMPRESSOR, .15, 2)),
            EquipmentShape.unit(Kind.COMPRESSOR, .8, 6, Heading.NORTH, ProcessUnit.minSupport(Kind.COMPRESSOR, .8, 6)),
            EquipmentShape.unit(Kind.VERTICAL_HEATER, 4, 8, Heading.NORTH, 3), EquipmentShape.unit(Kind.CABIN_HEATER, 6, 12, Heading.WEST, 3),
            // Storage (owner request 2026-10-21): the least tank, a mid one turned, the least sphere on its highest legs, the concept sheet's sphere.
            EquipmentShape.storage(Kind.TANK, 4, 4, Heading.NORTH, 0), EquipmentShape.storage(Kind.TANK, 20, 12, Heading.EAST, 0),
            EquipmentShape.storage(Kind.SPHERE, 4, 1, Heading.SOUTH, 8), EquipmentShape.storage(Kind.SPHERE, 14, 1, Heading.NORTH, 2),
            // The tall ladder forms (owner change 2026-10-21): up a tall small tank, beside a small sphere.
            EquipmentShape.storage(Kind.TANK, 5, 22, Heading.WEST, 0), EquipmentShape.storage(Kind.SPHERE, 9, 1, Heading.EAST, 8));

    /** The drums, columns, units and storage sampled here. */
    static List<EquipmentShape> shapes() {
        return SHAPES;
    }

    @Test
    void rejectsShapesOffTheGrid() {
        for (double[] bad : new double[][]{{.25, 3}, {2.25, 3}, {10.5, 3}, {Double.NaN, 3}, {2, 0}, {2, 1.5}, {2, 65}, {2, Double.POSITIVE_INFINITY}})
            assertThrows(IllegalArgumentException.class, () -> new EquipmentShape(bad[0], bad[1]), bad[0] + " x " + bad[1]);
        // A skirt shorter than the bottom head, saddles on the ground, supports above 16 m.
        for (var bad : List.of(new Object[]{6., Orientation.VERTICAL, 1}, new Object[]{2., Orientation.VERTICAL, -1}, new Object[]{2., Orientation.VERTICAL, 17},
                new Object[]{2., Orientation.HORIZONTAL, 0}, new Object[]{2., Orientation.HORIZONTAL, 17}))
            assertThrows(IllegalArgumentException.class, () -> drum((double) bad[0], 3, (Orientation) bad[1], Heading.NORTH, (int) bad[2]), List.of(bad).toString());
        // Columns reach 15 m, drums 10 m; a column stands on a skirt and takes its length from its trays.
        assertDoesNotThrow(() -> EquipmentShape.column(12, ColumnTrays.simple(20, 10), Heading.NORTH, 6));
        assertThrows(IllegalArgumentException.class, () -> drum(12, 5, Orientation.VERTICAL, Heading.NORTH, 3));
        assertThrows(IllegalArgumentException.class, () -> EquipmentShape.column(3, ColumnTrays.simple(12, 6), Heading.NORTH, 0));
        assertThrows(IllegalArgumentException.class, () -> new EquipmentShape(EquipmentShape.Kind.COLUMN, 3, 4, Orientation.VERTICAL, Heading.NORTH, 2, ColumnTrays.simple(12, 6), List.of(),
                ProcessUnit.Bank.ONE, false, 0, TowerBank.ONE, MachineDuty.NONE));
        // Owner decision 2026-10-25: a lower skirt, the bottom line on the lowest row: ceil(0.5 + 0.8 + 0.05 + D/4).
        assertEquals(2, EquipmentShape.minimumSkirt(2.5));
        assertEquals(3, EquipmentShape.minimumSkirt(6));
        assertEquals(6, EquipmentShape.minimumSkirt(15));
        assertEquals(3, EquipmentShape.defaultSupport(6, Orientation.VERTICAL));
        assertEquals(4, EquipmentShape.defaultSupport(10, Orientation.VERTICAL));
        assertEquals(1, EquipmentShape.defaultSupport(10, Orientation.HORIZONTAL));
    }

    @Test
    void surfacePiecesAddUpToTheFacetedArea() {
        for (var shape : SHAPES) {
            double area = 0;
            for (var cell : ShapeRasterizer.layout(shape).shell())
                for (var polygon : ShapeRasterizer.surface(ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z()))) area += area(polygon);
            // Every facet is drawn once, whole: clipping to cells and splitting at texture tiles neither lose nor double area,
            // but for a few slivers under Mesh.MIN_AREA, which are not drawn.
            double facets = ShapeRasterizer.facetArea(shape);
            assertEquals(facets, area, 1e-9 * facets + 20 * Mesh.MIN_AREA, shape.toString());
            if (shape.drum() && !shape.skirt() && !shape.saddles())
                assertEquals(vesselArea(shape), facets - ShapeRasterizer.nozzleArea(shape) - manwayArea(shape) - ShapeRasterizer.services(shape).polygons().stream().mapToDouble(ShapeRasterizerTest::area).sum(), 1e-9 * facets, shape.toString());
        }
    }

    @Test
    void partsCarryTheirMaterials() {
        // Skirt row 0 (base ring, chairs, floor plate, the bottom outlet with its flange and bolts leaving through its port
        // on the lowest row: owner decision 2026-10-25, a lower skirt), the skirt row under the head seam (the head inside
        // it, the band over the seam, the vents' dark bores), a shell row, the top head with its nozzle.
        var standing = drum(6, 10, Orientation.VERTICAL, Heading.NORTH, 3);
        assertEquals(EnumSet.of(Material.SUPPORT, Material.PIPE, Material.FLANGE, Material.BOLT), materials(standing, 0, 1));
        assertEquals(EnumSet.of(Material.SUPPORT, Material.HEAD, Material.FLANGE, Material.OPENING), materials(standing, 2, 3));
        assertEquals(Set.of(Material.SHELL), materials(standing, 5, 6));
        assertTrue(materials(standing, standing.sizeY() - 1, standing.sizeY()).containsAll(Set.of(Material.HEAD, Material.PIPE, Material.FLANGE)));
        // A lying drum's lowest row holds only its saddles.
        assertEquals(Set.of(Material.SUPPORT), materials(drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2), 0, 1));
    }

    /**
     * A vessel whose skirt shows its inside lets skylight through its interior cells (owner request 2026-10-27: "Remove
     * the shadow in drum/vessel skirt", the floor inside a skirt dark, worse the wider the drum); every other vessel keeps
     * its interior opaque and its shadow on the ground.
     */
    @Test
    void aSkirtShowingItsInsideLetsSkylightThrough() {
        for (var shape : List.of(drum(3, 6, Orientation.VERTICAL, Heading.NORTH, 3), drum(10, 12, Orientation.VERTICAL, Heading.EAST, 4),
                EquipmentShape.column(3, ColumnTrays.simple(12, 6), Heading.NORTH, 4), leastUnit(Kind.TRICKLE_BED_REACTOR), leastUnit(Kind.EBULLATED_BED_REACTOR)))
            assertTrue(ShapeRasterizer.skylight(shape), shape.toString());
        for (var shape : List.of(drum(3, 6, Orientation.VERTICAL, Heading.NORTH, 0), drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2),
                leastUnit(Kind.SPHERE), leastUnit(Kind.TANK), leastUnit(Kind.ADSORBER), leastUnit(Kind.DELAYED_COKER), leastUnit(Kind.PUMP), leastUnit(Kind.AIR_COOLER)))
            assertFalse(ShapeRasterizer.skylight(shape), shape.toString());
    }

    private static EquipmentShape leastUnit(Kind kind) {
        double d = UnitDesign.of(kind).minSize();
        int length = UnitDesign.of(kind).minLength(d);
        return EquipmentShape.designed(kind, d, length, Heading.NORTH, ProcessUnit.minSupport(kind, d, length), ProcessUnit.Bank.ONE);
    }

    @Test
    void everyPieceStaysInsideItsCellAndFacesOutwards() {
        for (var shape : SHAPES)
            for (var cell : ShapeRasterizer.layout(shape).shell()) {
                var polygons = ShapeRasterizer.surface(ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z()));
                // A cell only a nozzle's largest flange reaches is empty while the nozzle is drawn at its default size; a
                // drum's fluid node inside its skirt is empty too, and so is a cell only a ladder's climb zone reaches.
                assertTrue(!polygons.isEmpty() || reachedByNozzle(shape, cell) || cell.equals(ShapeRasterizer.fluidCell(shape)) || reachedByClimb(shape, cell), shape + " " + cell);
                for (var polygon : polygons) {
                    assertTrue(polygon.size() >= 3);
                    for (double v : polygon.positions()) assertTrue(v >= 0 && v <= 1, shape + " " + cell + " position " + v);
                    for (double v : polygon.uvs()) assertTrue(v >= 0 && v <= 1, shape + " " + cell + " uv " + v);
                    double[] face = newell(polygon), smooth = new double[3];
                    for (int i = 0; i < polygon.size(); i++) {
                        double nx = polygon.normals()[3 * i], ny = polygon.normals()[3 * i + 1], nz = polygon.normals()[3 * i + 2];
                        assertEquals(1, nx * nx + ny * ny + nz * nz, 1e-9);
                        smooth[0] += nx;
                        smooth[1] += ny;
                        smooth[2] += nz;
                    }
                    assertTrue(face[0] * smooth[0] + face[1] * smooth[1] + face[2] * smooth[2] > 0, shape + " " + cell + " winding " + polygon.material());
                }
            }
    }

    @Test
    void bodyKeyGeometryRepeatsAlongTheAxis() {
        for (var shape : SHAPES) {
            int bodies = 0;
            for (var cell : ShapeRasterizer.layout(shape).shell()) {
                var key = ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z());
                if (axial(key) > ShapeRasterizer.CellKey.BODY) continue;
                bodies++;
                var shared = ShapeRasterizer.surface(key);
                var actual = ShapeRasterizer.surface(shape, cell.x(), cell.y(), cell.z(), 0);
                assertEquals(actual.size(), shared.size(), shape + " " + cell);
                // Clipping may start a polygon at another vertex on another row: equal up to a cyclic shift.
                for (int i = 0; i < actual.size(); i++)
                    assertTrue(sameUpToRotation(actual.get(i), shared.get(i)), shape + " " + cell + " polygon " + i);
            }
            // A long drum has plain rows; a column only where its platforms and nozzles leave some, a unit none. A boot drum's
            // boot and its liquid outlet behind it (owner request 2026-10-25) take its middle rows up to 9 m.
            if (shape.drum() && shape.tangentLength() >= (shape.boot() ? 10 : 9) || shape.kind() == Kind.TANK && shape.tangentLength() >= 8) assertTrue(bodies > 0, shape + " has no body rows");
        }
    }

    @Test
    void interiorIsSealedByTheShell() {
        for (var shape : SHAPES) {
            var layout = ShapeRasterizer.layout(shape);
            var occupied = new HashSet<ShapeRasterizer.Cell>(layout.shell());
            occupied.addAll(layout.interior());
            for (var cell : layout.interior())
                for (int[] d : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}}) {
                    // A floating-roof tank is open at its top and stands on its foundation.
                    if (shape.kind() == Kind.TANK && d[1] != 0) continue;
                    assertTrue(occupied.contains(new ShapeRasterizer.Cell(cell.x() + d[0], cell.y() + d[1], cell.z() + d[2])),
                            shape + " interior " + cell + " touches the outside");
                }
        }
    }

    @Test
    void solidMatchesTheFacetedVolume() {
        int s = ShapeRasterizer.SOLID_RESOLUTION;
        for (var shape : SHAPES) {
            var layout = ShapeRasterizer.layout(shape);
            double volume = layout.interior().stream().filter(c -> ShapeRasterizer.insideVessel(shape, c.x() + .5, c.y() + .5, c.z() + .5)).count();
            for (var cell : layout.shell()) {
                int parts = 0, sampled = 0;
                for (var box : ShapeRasterizer.solid(ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z()))) {
                    assertTrue(box.x0() < box.x1() && box.x1() <= s && box.y0() < box.y1() && box.y1() <= s && box.z0() < box.z1() && box.z1() <= s);
                    parts += (box.x1() - box.x0()) * (box.y1() - box.y0()) * (box.z1() - box.z0());
                }
                for (int a = 0; a < s; a++) for (int b = 0; b < s; b++) for (int c = 0; c < s; c++)
                    if (ShapeRasterizer.inside(shape, cell.x() + (a + .5) / s, cell.y() + (b + .5) / s, cell.z() + (c + .5) / s)) sampled++;
                assertEquals(sampled, parts, shape + " " + cell + ": boxes overlap or miss samples");
                // The vessel's own solid: a column's platforms, ladders and manways are checked by ColumnStructureTest.
                int vessel = 0;
                for (int a = 0; a < s; a++) for (int b = 0; b < s; b++) for (int c = 0; c < s; c++)
                    if (ShapeRasterizer.insideVessel(shape, cell.x() + (a + .5) / s, cell.y() + (b + .5) / s, cell.z() + (c + .5) / s)) vessel++;
                volume += vessel / (double) (s * s * s);
            }
            // A unit has no vessel formula: its boxes match its samples above, its parts are checked by ProcessUnitTest.
            if (shape.designed()) continue;
            // A misclassified sample lies within half a sample diagonal of the surface.
            double exact = facetedVolume(shape) + nozzleVolume(shape), band = ShapeRasterizer.facetArea(shape) * Math.sqrt(3) / (2 * s);
            assertEquals(exact, volume, band, shape.toString());
            // Lattice alignment alone moves a 2 m cross-section by 2 % (16 facets centred on a cell midline sampled +2.1 %).
            if (shape.diameter() >= 2.5) assertEquals(exact, volume, .02 * exact, shape.toString());
        }
    }

    /** A drum's fluid node carries its identity (a block entity), so it is a shell cell even inside a skirt, where nothing is drawn. */
    @Test
    void aDrumsFluidNodeIsAShellCell() {
        for (var shape : SHAPES)
            if (shape.reservoir()) assertTrue(ShapeRasterizer.layout(shape).shell().contains(ShapeRasterizer.fluidCell(shape)), shape.toString());
            // A mover's node is its suction nozzle's port cell (batch 2026-10-23-functional-pumps-compressors).
            else if (shape.kind().mover()) assertTrue(ShapeRasterizer.ports(shape).stream().anyMatch(p -> p.cell().equals(ShapeRasterizer.fluidCell(shape))), shape.toString());
            // A steam ejector's node is its suction nozzle's port cell, as a mover's (batch 2026-11-10-steam-ejector-flow).
            else if (shape.kind() == EquipmentShape.Kind.EJECTOR) assertTrue(ShapeRasterizer.ports(shape).stream()
                    .anyMatch(p -> shape.nozzles().get(p.nozzle()).role() == EquipmentShape.Role.SUCTION && p.cell().equals(ShapeRasterizer.fluidCell(shape))), shape.toString());
            // A steam turbine's node is its steam inlet's port cell (batch 2026-11-03-rotating-machinery W3, reading A37).
            else if (shape.kind() == EquipmentShape.Kind.STEAM_TURBINE) assertTrue(ShapeRasterizer.ports(shape).stream()
                    .anyMatch(p -> shape.nozzles().get(p.nozzle()).role() == EquipmentShape.Role.STEAM && p.cell().equals(ShapeRasterizer.fluidCell(shape))), shape.toString());
            // A heat-exchanging unit has a node per side, at its first inlet's port cell (batch 2026-10-27-heat-exchanger-design).
            else if (HeatSides.unit(shape.kind()) != null) {
                var sides = HeatSides.of(shape);var cells = ShapeRasterizer.fluidCells(shape);
                // A kettle's shell registers after its sides, at a shell cell (W7).
                // A fired heater's burners register after its coils, at the fuel nozzle's port cell (batch 2026-11-09-furnace-fuel-power).
                assertEquals(sides.size() + (HeatSides.pool(shape.kind()) || HeatSides.burners(shape.kind()) ? 1 : 0), cells.size(), shape.toString());
                if (HeatSides.pool(shape.kind())) assertTrue(ShapeRasterizer.layout(shape).shell().contains(cells.getLast()), shape.toString());
                for (int i = 0; i < sides.size(); i++) {
                    var inlet = sides.get(i).inlet();
                    var first = ShapeRasterizer.ports(shape).stream().filter(p -> shape.nozzles().get(p.nozzle()).role() == inlet).findFirst().orElseThrow();
                    assertEquals(first.cell(), cells.get(i), shape.toString());
                }
            }
            // A batch still (batch 2026-11-09-batch-distiller, W3): its pot at a shell cell, then each device at its nozzle's port cell.
            else if (shape.kind() == EquipmentShape.Kind.BATCH_STILL) {
                var cells = ShapeRasterizer.fluidCells(shape);
                assertTrue(ShapeRasterizer.layout(shape).shell().contains(cells.getFirst()), shape.toString());
                for (int i = 1; i < cells.size(); i++) {var cell = cells.get(i);assertTrue(ShapeRasterizer.ports(shape).stream().anyMatch(p -> p.cell().equals(cell)), shape.toString());}
                assertEquals(cells.size(), new java.util.HashSet<>(cells).size(), shape.toString());
            }
            else assertNull(ShapeRasterizer.fluidCell(shape), shape.toString());
    }

    @Test
    void controllerIsTheLowestShellCellThenWestThenNorth() {
        for (var shape : SHAPES) {
            var layout = ShapeRasterizer.layout(shape);
            var controller = layout.controller();
            assertTrue(layout.shell().contains(controller), shape.toString());
            for (var cell : layout.shell()) {
                assertTrue(cell.y() >= controller.y(), shape + " " + cell);
                if (cell.y() == controller.y()) assertTrue(cell.x() > controller.x() || cell.x() == controller.x() && cell.z() >= controller.z(), shape + " " + cell);
            }
        }
    }

    @Test
    void vesselStandsOnTheGroundAndFillsItsBox() {
        for (var shape : SHAPES) {
            // An odd width puts the axis, and every nozzle's centre line, through cell centres.
            assertEquals(1, shape.width() % 2, shape.toString());
            int[] min = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE}, max = {-1, -1, -1};
            for (var cell : ShapeRasterizer.layout(shape).shell()) {
                int[] c = {cell.x(), cell.y(), cell.z()};
                for (int a = 0; a < 3; a++) {
                    min[a] = Math.min(min[a], c[a]);
                    max[a] = Math.max(max[a], c[a]);
                }
            }
            ProcessUnitTest.occupiesPlacementFrame(shape, min, max);
        }
    }

    @Test
    void turningTheFrontTurnsTheVessel() {
        // Quarter turns are exact: every heading gives the same cells, sizes and area, with x and z swapped.
        for (var orientation : Orientation.values()) {
            double[] first = null;
            for (var heading : Heading.values()) {
                var shape = drum(2.5, 5, orientation, heading, orientation.horizontal() ? 1 : 4);
                var layout = ShapeRasterizer.layout(shape);
                boolean alongX = heading.dx != 0;
                double[] seen = {layout.shell().size(), layout.interior().size(), shape.sizeY(),
                        alongX ? shape.sizeX() : shape.sizeZ(), alongX ? shape.sizeZ() : shape.sizeX(), ShapeRasterizer.facetArea(shape)};
                if (first == null) first = seen;
                else assertArrayEquals(first, seen, 1e-9, orientation + " " + heading);
            }
        }
    }

    @Test
    void nozzlesEndOnBlockFacesWithRoomForAPipe() {
        for (var shape : SHAPES) {
            var layout = ShapeRasterizer.layout(shape);
            var occupied = new HashSet<ShapeRasterizer.Cell>(layout.shell());
            occupied.addAll(layout.interior());
            var transform = shape.transform();
            for (var port : ShapeRasterizer.ports(shape)) {
                var nozzle = shape.nozzles().get(port.nozzle());
                double[] face = transform.point(nozzle.face()), out = transform.direction(nozzle.direction());
                int[] cell = {port.cell().x(), port.cell().y(), port.cell().z()}, step = {port.dx(), port.dy(), port.dz()};
                for (int a = 0; a < 3; a++) {
                    assertEquals(out[a], step[a], 0, shape + " " + nozzle.role());
                    // On the plane between the port cell and its neighbour, centred on that cell face.
                    double expected = step[a] == 0 ? cell[a] + .5 : cell[a] + (step[a] > 0 ? 1 : 0);
                    assertEquals(expected, face[a], 1e-9, shape + " " + nozzle.role() + " axis " + a);
                }
                assertTrue(occupied.contains(port.cell()), shape + " " + nozzle.role());
                var front = new ShapeRasterizer.Cell(cell[0] + step[0], cell[1] + step[1], cell[2] + step[2]);
                assertFalse(occupied.contains(front), shape + " " + nozzle.role() + ": no room for a pipe at " + front);
                // The flange stands clear of the vessel: just behind the flange, off the neck, is outside.
                double reach = PipeSizes.flange(PipeSizes.MAX_OUTSIDE) / 2 + .02, behind = PipeSizes.flangeThickness(PipeSizes.MAX_OUTSIDE) + .02;
                var beside = nozzle.face().clone();
                beside[nozzle.axis()] -= nozzle.sign() * behind;
                beside[(nozzle.axis() + 1) % 3] += reach;
                var p = transform.point(beside);
                assertFalse(ShapeRasterizer.inside(shape, p[0], p[1], p[2]), shape + " " + nozzle.role() + " flange against the vessel");
            }
            assertEquals(shape.nozzles().size(), ShapeRasterizer.ports(shape).size(), shape.toString());
        }
    }

    @Test
    void drumNozzlesArePortsByPosition() {
        // Owner decision 2026-10-16: the top nozzle is a vapour port, the lowest a liquid port, the rest bulk ports.
        for (var heading : Heading.values()) {
            var standing = drum(3, 4, Orientation.VERTICAL, heading, 4);
            var lying = drum(3, 6, Orientation.HORIZONTAL, heading, 1);
            for (var shape : List.of(standing, lying)) {
                var ports = ShapeRasterizer.ports(shape);
                assertEquals(Set.of(EquipmentShape.PortClass.VAPOUR, EquipmentShape.PortClass.LIQUID, EquipmentShape.PortClass.BULK), Set.copyOf(ports.stream().map(ShapeRasterizer.Port::port).toList()), shape.toString());
                int lowest = Integer.MAX_VALUE, liquid = 0;
                for (var port : ports) {
                    int[] d = {port.dx(), port.dy(), port.dz()};
                    switch (port.port()) {
                        case VAPOUR -> assertArrayEquals(new int[]{0, 1, 0}, d, shape.toString());
                        // A standing drum's bottom outlet leaves its skirt through the access opening on the front (owner
                        // report 2026-10-16); a lying drum's leaves its front head.
                        case LIQUID -> {
                            assertArrayEquals(new int[]{heading.dx, 0, heading.dz}, d, shape.toString());
                            liquid = port.cell().y();
                        }
                        case BULK -> assertArrayEquals(shape.saddles() ? new int[]{0, 1, 0}
                                : new int[]{heading.counterClockwise().dx, 0, heading.counterClockwise().dz}, d, shape.toString());
                    }
                    lowest = Math.min(lowest, port.cell().y());
                }
                assertEquals(lowest, liquid, shape.toString());
            }
        }
    }

    @Test
    void aGasBlanketingValvesSupplyPipeStandsClearOfTheDrumAndItsNozzlePipes() {
        // Batch 2026-11-11-gas-blanketing: the pipe cell at the valve's inlet is no cell of the drum and no nozzle's pipe
        // cell (it may stand beside one: nozzle pipes may touch); the valve stands no taller than the drum's box.
        for (var heading : Heading.values()) {
            // A standing drum 1.5 m across has one roof cell, its vapour nozzle's: no valve.
            org.junit.jupiter.api.Assertions.assertNull(BlanketValveGeometry.of(drum(1.5, 3, Orientation.VERTICAL, heading, 3)));
            for (var shape : List.of(drum(1.5, 4, Orientation.HORIZONTAL, heading, 1), drum(3, 6, Orientation.HORIZONTAL, heading, 1),
                    drum(5.5, 8, Orientation.HORIZONTAL, heading, 1), drum(3, 4, Orientation.VERTICAL, heading, 4), drum(5.5, 8, Orientation.VERTICAL, heading, 3))) {
                var place = BlanketValveGeometry.of(shape);
                org.junit.jupiter.api.Assertions.assertNotNull(place, shape.toString());
                int[] cell = place.cell(), face = place.face();
                int x = cell[0] + face[0], y = cell[1] + face[1], z = cell[2] + face[2];
                var layout = ShapeRasterizer.layout(shape);
                for (var cells : List.of(layout.shell(), layout.interior()))
                    for (var c : cells) assertTrue(c.x() != x || c.y() != y || c.z() != z, shape + ": the supply pipe's cell " + x + "," + y + "," + z + " is the drum's");
                for (var port : ShapeRasterizer.ports(shape)) {
                    int away = Math.abs(port.cell().x() + port.dx() - x) + Math.abs(port.cell().y() + port.dy() - y) + Math.abs(port.cell().z() + port.dz() - z);
                    assertTrue(away > 0, shape + ": the supply pipe's cell " + x + "," + y + "," + z + " is the pipe cell of nozzle " + port.nozzle());
                }
                assertTrue(place.bounds()[4] <= shape.sizeY() + 1e-9, shape + ": the valve stands " + place.bounds()[4] + " high in a box of " + shape.sizeY());
            }
        }
    }

    @Test
    void aSafetyValvesOutletPipeStandsClearOfTheDrumItsNozzlePipesAndTheBlanketingValve() {
        // Batch 2026-11-11-gas-blanketing, the pressure safety valve on reservation F2: the pipe cell at its outlet is no cell of
        // the drum and no nozzle's pipe cell; the valve stands no taller than the drum's box, in its own cell beside the
        // blanketing valve and clear of it. A standing drum 3 m across puts both flanges in one cell: the safety valve takes
        // the next free roof cell; one 1.5 m across has none.
        for (var heading : Heading.values()) {
            org.junit.jupiter.api.Assertions.assertNull(ReliefValveGeometry.of(drum(1.5, 3, Orientation.VERTICAL, heading, 3)));
            for (var shape : List.of(drum(1.5, 4, Orientation.HORIZONTAL, heading, 1), drum(3, 6, Orientation.HORIZONTAL, heading, 1),
                    drum(5.5, 8, Orientation.HORIZONTAL, heading, 1), drum(3, 4, Orientation.VERTICAL, heading, 4), drum(5.5, 8, Orientation.VERTICAL, heading, 3))) {
                var place = ReliefValveGeometry.of(shape);
                org.junit.jupiter.api.Assertions.assertNotNull(place, shape.toString());
                int[] cell = place.cell(), face = place.face();
                assertEquals(0, face[1], shape + ": the outlet points to the side");
                // Asked for a face (the player's), the valve takes it where its cell is free, else none.
                for (int[] way : new int[][] {{0, 1}, {0, -1}, {2, 1}, {2, -1}}) {
                    var asked = ReliefValveGeometry.of(shape, way[0], way[1]);
                    if (asked != null) assertEquals(way[1], asked.face()[way[0]], shape + ": the outlet faces the way asked");
                }
                int x = cell[0] + face[0], y = cell[1] + face[1], z = cell[2] + face[2];
                var layout = ShapeRasterizer.layout(shape);
                for (var cells : List.of(layout.shell(), layout.interior()))
                    for (var c : cells) assertTrue(c.x() != x || c.y() != y || c.z() != z, shape + ": the outlet pipe's cell " + x + "," + y + "," + z + " is the drum's");
                for (var port : ShapeRasterizer.ports(shape)) {
                    int away = Math.abs(port.cell().x() + port.dx() - x) + Math.abs(port.cell().y() + port.dy() - y) + Math.abs(port.cell().z() + port.dz() - z);
                    assertTrue(away > 0, shape + ": the outlet pipe's cell " + x + "," + y + "," + z + " is the pipe cell of nozzle " + port.nozzle());
                }
                double[] b = place.bounds();
                // It stays in its own cell, no higher than the layer of the nozzles' pipe cells (a crown that fills every cell beside the flange lifts it a cell).
                assertTrue(b[4] <= cell[1] + 1 + 1e-9 && cell[1] <= shape.sizeY(), shape + ": the valve stands " + b[4] + " high in cell " + cell[1] + ", box " + shape.sizeY());
                var blanket = BlanketValveGeometry.of(shape);
                if (blanket == null) continue;
                assertTrue(blanket.cell()[0] != cell[0] || blanket.cell()[2] != cell[2], shape + ": both valves in one cell");
                double[] o = blanket.bounds();
                assertTrue(b[0] >= o[3] || o[0] >= b[3] || b[2] >= o[5] || o[2] >= b[5], shape + ": the valves overlap");
            }
        }
    }

    @Test
    void aSafetyValveOnAPipeStandsInsideThePipesBlock() {
        for (double outside : new double[] {.06, .17, .33})
            for (int face = 0; face < 3; face++)
                for (int axis = 0; axis < 3; axis++) {
                    if (axis == face || face == 1) continue;
                    for (int sign : new int[] {-1, 1}) {
                        var b = ReliefValveGeometry.onPipe(face, sign, axis, outside).bounds();
                        for (int k = 0; k < 3; k++) assertTrue(b[k] >= -1e-9 && b[k + 3] <= 1 + 1e-9, "outside " + outside + " face " + face + "/" + sign + ": " + java.util.Arrays.toString(b));
                        assertEquals(sign > 0 ? 1 : 0, sign > 0 ? b[face + 3] : b[face], 1e-9, "its outlet is the block's face");
                    }
                }
    }

    @Test
    void nozzleDrawsAtTheConnectedPipeSize() {
        var standing = drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4);
        int k = 0;
        while (standing.nozzles().get(k).role() != EquipmentShape.Role.LIQUID_OUTLET) k++;
        var nozzle = standing.nozzles().get(k);
        double[][] outside = new double[3][standing.nozzles().size()];
        outside[0][k] = .1;
        outside[1][k] = .3;
        outside[2][k] = 2;
        double[] area = new double[3];
        int[] solid = new int[3];
        long large = 0;
        for (var cell : ShapeRasterizer.nozzleCells(standing, k)) {
            // Unconnected nozzles carry no code.
            assertEquals(0, ShapeRasterizer.cellCodes(standing, cell, new double[standing.nozzles().size()]), cell.toString());
            for (int i = 0; i < 3; i++) {
                long codes = ShapeRasterizer.cellCodes(standing, cell, outside[i]);
                assertNotEquals(0, codes, cell.toString());
                if (i == 2) large = codes;
                var key = ShapeRasterizer.key(standing, cell.x(), cell.y(), cell.z(), codes);
                assertEquals(codes, key.nozzles(), cell.toString());
                for (var polygon : ShapeRasterizer.surface(key)) area[i] += area(polygon);
                for (var box : ShapeRasterizer.solid(key)) solid[i] += (box.x1() - box.x0()) * (box.y1() - box.y0()) * (box.z1() - box.z0());
            }
        }
        // Bigger pipes draw bigger nozzles: the neck and the flange at the pipe's size.
        assertTrue(area[0] < area[1] && area[1] < area[2], List.of(area[0], area[1], area[2]).toString());
        // A thin neck collides as wide as the collision samples lie apart, so a small line is no way through.
        assertTrue(solid[0] > 0 && solid[0] <= solid[1] && solid[1] < solid[2], List.of(solid[0], solid[1], solid[2]).toString());
        // A cell no nozzle reaches drops any codes, so body rows still share one key.
        int unreached = 0;
        for (var cell : ShapeRasterizer.layout(standing).shell())
            if (!reachedByNozzle(standing, cell)) {
                unreached++;
                assertEquals(ShapeRasterizer.key(standing, cell.x(), cell.y(), cell.z()), ShapeRasterizer.key(standing, cell.x(), cell.y(), cell.z(), large), cell.toString());
            }
        assertTrue(unreached > 0);
    }

    /**
     * Owner report 2026-12-25: a line too thin for the collision samples on a cell's middle let a player through. Every
     * neck is solid at the sample nearest its axis, however thin, half way to its flange.
     */
    @Test
    void aThinNeckIsSolid() {
        int thin = 0;
        for (var shape : EquipmentLayoutGoldenTest.shapes())
            for (var nozzle : shape.nozzles()) {
                if (nozzle.defaultOd() > .17) continue;
                thin++;
                var at = nozzle.base().clone();
                at[nozzle.axis()] += nozzle.sign() * nozzle.length() / 2;
                var box = shape.transform().point(at);
                for (int a = 0; a < 3; a++) box[a] = (Math.floor(box[a] * ShapeRasterizer.SOLID_RESOLUTION) + .5) / ShapeRasterizer.SOLID_RESOLUTION;
                assertTrue(ShapeRasterizer.inside(shape, box[0], box[1], box[2]), shape + " " + nozzle.role());
            }
        assertTrue(thin > 50, "thin necks: " + thin);
    }

    /**
     * Owner request 2026-10-16: every nozzle takes the size of its pipe, also where several reach one cell. A cell's key
     * keeps one code per reaching nozzle in nozzle order, so two nozzles in one cell draw at their own pipes' sizes; a
     * column's nozzles scale too, though only a drum is a reservoir.
     */
    @Test
    void nozzlesSharingACellEachKeepTheirPipeSize() {
        for (var shape : SHAPES) {
            int n = shape.nozzles().size();
            var shared = new java.util.HashMap<ShapeRasterizer.Cell, List<Integer>>();
            for (int k = 0; k < n; k++)
                for (var cell : ShapeRasterizer.nozzleCells(shape, k)) shared.computeIfAbsent(cell, c -> new java.util.ArrayList<>()).add(k);
            for (var entry : shared.entrySet()) {
                var cell = entry.getKey();
                var reaching = entry.getValue();
                assertTrue(reaching.size() <= 9, shape + " " + cell + " reached by " + reaching.size());
                // Each nozzle alone at a pipe of 0.3 m sets its own seven bits only.
                for (int j = 0; j < reaching.size(); j++) {
                    double[] outside = new double[n];
                    outside[reaching.get(j)] = .3;
                    long codes = ShapeRasterizer.cellCodes(shape, cell, outside);
                    assertEquals(codes, codes & (0x7FL << (7 * j)), shape + " " + cell + " nozzle " + reaching.get(j));
                    assertNotEquals(0, codes);
                }
            }
            // A column's nozzles are ports that scale, but only a drum is a reservoir.
            if (shape.column()) assertTrue(n > 0 && ShapeRasterizer.ports(shape).size() == n, shape.toString());
        }
    }

    @Test
    void aPipeOfAnySizeHasANeckOfItsOwnSize() {
        // Owner decision 2026-10-16: resizing starts where the port meets the vessel, never at the flange; 2026-10-21: "if I
        // have a 1m pipe then the root needs to be 1m"; 2026-10-25: pipes at most 0.8 m. A line of a pipe's largest on the
        // bottom outlet: the flange is the line's, and so is the neck from its root to the flange's hub, with no reducer.
        var standing = drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4);
        int k = 0;
        while (standing.nozzles().get(k).role() != EquipmentShape.Role.LIQUID_OUTLET) k++;
        var nozzle = standing.nozzles().get(k);
        double[] line = new double[standing.nozzles().size()];
        // Drawn in 1/64 m steps: 0.8 m is drawn at 51/64.
        double max = PipeSizes.outsideOf(PipeSizes.code(PipeSizes.MAX_OUTSIDE));
        line[k] = max;
        double flange = 0, neck = 0, hub = 0, taper = nozzle.length() - PipeSizes.flangeThickness(max) - PipeSizes.hub(max);
        for (var cell : ShapeRasterizer.nozzleCells(standing, k))
            for (var polygon : ShapeRasterizer.surface(ShapeRasterizer.key(standing, cell.x(), cell.y(), cell.z(), ShapeRasterizer.cellCodes(standing, cell, line))))
                for (int i = 0; i < polygon.size(); i++) {
                    var pos = polygon.positions();
                    var f = standing.transform().local(new double[]{cell.x() + pos[3 * i], cell.y() + pos[3 * i + 1], cell.z() + pos[3 * i + 2]});
                    var base = nozzle.base();
                    double s = (f[nozzle.axis()] - base[nozzle.axis()]) * nozzle.sign(), rho = 0;
                    for (int a = 0; a < 3; a++) if (a != nozzle.axis()) rho += (f[a] - base[a]) * (f[a] - base[a]);
                    rho = Math.sqrt(rho);
                    if (polygon.material() == Material.FLANGE && s > taper) flange = Math.max(flange, rho);
                    else if (polygon.material() == Material.PIPE && s >= 0)
                        if (s <= taper + 1e-9) neck = Math.max(neck, rho);
                        else hub = Math.max(hub, rho);
                }
        assertEquals(PipeSizes.flange(max) / 2, flange, 1e-6);
        assertEquals(max / 2, neck, 1e-6);
        assertEquals(PipeSizes.hubOutside(max) / 2, hub, 1e-6);
    }

    @Test
    void bottomLineCarriesAPipesLargestOnEverySkirt() {
        // Owner requests 2026-10-16 ("1m pipe on the bottom of drum & column still looks weird", decided: the line rises
        // with the skirt), 2026-10-21 ("Skirt hole needs to adapt to the size of the pipe to max 1m"; the skirt gives way)
        // and 2026-10-25 (pipes at most 0.8 m, a lower skirt): every skirted drum and column carries a line of a pipe's
        // largest on SKIRT_OUTLET, its flange clear of grade, the line and its hole clear of the base plate, the hole and
        // collar under the head seam, its elbow (bend 1 D) under the head's pole, its riser up from the elbow at the axis,
        // and its neck's hub before its flange face. One metre less skirt is refused.
        double max = PipeSizes.MAX_OUTSIDE, port = EquipmentShape.portRadius(max);
        for (boolean column : new boolean[]{false, true})
            for (double d = EquipmentShape.minDiameter(column ? Kind.COLUMN : Kind.DRUM, Orientation.VERTICAL); d <= (column ? EquipmentShape.MAX_COLUMN_DIAMETER : EquipmentShape.MAX_DIAMETER); d += .5) {
                double size = d;
                int least = EquipmentShape.minimumSkirt(d);
                assertThrows(IllegalArgumentException.class, () -> {
                        if (column) EquipmentShape.column(size, ColumnTrays.simple(12, 6), Heading.NORTH, least - 1);
                        else drum(size, 4, Orientation.VERTICAL, Heading.NORTH, least - 1);
                        }, d + " on " + (least - 1));
                for (int s = least; s <= EquipmentShape.MAX_SUPPORT; s++) {
                    var shape = column ? EquipmentShape.column(d, ColumnTrays.simple(12, 6), Heading.NORTH, s) : drum(d, 4, Orientation.VERTICAL, Heading.NORTH, s);
                    var line = shape.nozzles().stream().filter(n -> n.riser() > 0).findFirst().orElseThrow(() -> new AssertionError(shape + " has no bottom line"));
                    double c = line.base()[1], pole = shape.bottomTangent() - shape.headDepth();
                    String at = shape + " line at " + c;
                    assertEquals(EquipmentShape.SKIRT_OUTLET, c, 0, at);
                    assertEquals(c, shape.openingHeight(), 0, at);
                    assertEquals(port, shape.openingRadius(), 1e-12, at);
                    assertTrue(c - PipeSizes.flange(max) / 2 >= -1e-12, at);
                    assertTrue(c - port >= EquipmentShape.PLATE, at);
                    assertTrue(port >= max / 2 + .03, at);
                    assertTrue(c + port + EquipmentShape.PORT_COLLAR <= shape.bottomTangent() - .1, at);
                    assertTrue(c + max + EquipmentShape.ELBOW_CLEARANCE <= pole + 1e-9, at);
                    assertTrue(line.riser() > c + max, at);
                    assertEquals(shape.axis(), line.base()[2] + max, 1e-12, at);
                    assertTrue(line.length() >= PipeSizes.flangeThickness(max) + PipeSizes.hub(max), at);
                }
            }
    }

    @Test
    void skirtShowsItsInsideThroughTheOpeningAndSlots() {
        // Owner reports 2026-10-16: the bottom outlet leaves through its skirt port on the front, centred on the outlet
        // line, the port 5 cm wider than the line drawn, and slots on the left, back and right show the skirt's inside.
        // Sight lines (frame points) between the default line (r 0.15 m) and its port (r 0.2 m), and through each slot's
        // middle, cross nothing; one between the slots meets both faces of the plate.
        double between = Math.toRadians(302.5);
        for (var heading : Heading.values()) {
            var standing = drum(3, 4, Orientation.VERTICAL, heading, 4);
            double a = standing.axis(), out = standing.radius() + .05, slot = 1.1, port = EquipmentShape.SKIRT_OUTLET;
            assertEquals(EquipmentShape.SKIRT_OUTLET, standing.openingHeight(), 0);
            assertTrue(standing.openingRadius() > .25, heading.toString());
            assertEquals(0, crossings(standing, new double[]{a + .175, port, a}, new double[]{a + .175, port, a - out}), heading + " port");
            for (double[] d : new double[][]{{1, 0}, {0, 1}, {-1, 0}})
                assertEquals(0, crossings(standing, new double[]{a + d[0], slot, a + d[1]}, new double[]{a + out * d[0], slot, a + out * d[1]}),
                        heading + " slot " + d[0] + "," + d[1]);
            double c = Math.cos(between), s = Math.sin(between);
            assertEquals(2, crossings(standing, new double[]{a + c, slot, a + s}, new double[]{a + out * c, slot, a + out * s}), heading + " plate");
            // The outlet line inside the skirt is drawn: its cells are shell cells.
            int k = 0;
            while (standing.nozzles().get(k).role() != EquipmentShape.Role.LIQUID_OUTLET) k++;
            assertTrue(ShapeRasterizer.layout(standing).shell().containsAll(ShapeRasterizer.nozzleCells(standing, k)), heading.toString());
            // Owner request 2026-10-16: a column's bottoms leave through its skirt's port on the front, like the drum's
            // outlet, and a sight line between the default line and the port crosses nothing.
            var column = EquipmentShape.column(3, ColumnTrays.simple(12, 6), heading, 4);
            var bottoms = column.nozzles().stream().filter(n -> n.role() == EquipmentShape.Role.BOTTOMS).findFirst().orElseThrow();
            assertEquals(EquipmentShape.SKIRT_OUTLET, bottoms.base()[1], 0, heading.toString());
            assertEquals(2, bottoms.axis());
            assertEquals(-1, bottoms.sign());
            assertTrue(column.openingRadius() > bottoms.defaultOd() / 2, heading.toString());
            double c0 = column.axis(), wall = column.radius() + .05, gap = bottoms.defaultOd() / 2 + EquipmentShape.PORT_CLEARANCE / 2;
            assertEquals(0, crossings(column, new double[]{c0 + gap, port, c0}, new double[]{c0 + gap, port, c0 - wall}), heading + " column port");
            assertTrue(openingCentres(column).isEmpty(), heading + " the column's access opening gave way to its port");
        }
        // A port only where a bottom outlet line leaves a skirt: none on a bare or lying drum; at its largest a pipe's
        // largest and its clearance, on a small drum too (owner decision 2026-10-21: the hole takes the pipe's size).
        assertEquals(0, new EquipmentShape(3, 4).openingRadius());
        assertEquals(0, drum(3, 4, Orientation.HORIZONTAL, Heading.NORTH, 2).openingRadius());
        assertEquals(EquipmentShape.portRadius(PipeSizes.MAX_OUTSIDE), drum(EquipmentShape.MIN_DRUM_DIAMETER, 4, Orientation.VERTICAL, Heading.NORTH, EquipmentShape.minimumSkirt(EquipmentShape.MIN_DRUM_DIAMETER)).openingRadius(), 1e-12);
    }

    @Test
    void aTurnedBottomOutletTurnsItsPortAndSlots() {
        // Owner request 2026-10-25 ("make drum/reactor bottom outlet rotatable"): a skirted drum's bottom outlet turns a
        // quarter at a time from the front. Its line, its port and its collar face that side, and its face sits on a block
        // face there; sight lines inside the line at 0.3 m and at a pipe's largest cross no plate, and just outside its
        // collar the plate's two faces; the slots keep to the other three sides (the chairs, in fours between them, map onto
        // themselves); the default connections meet none of it.
        for (int q = 0; q < EquipmentShape.CONNECTION_SIDES; q++)
            for (var heading : List.of(Heading.NORTH, Heading.EAST)) {
                var standing = drum(3, 4, Orientation.VERTICAL, heading, 4, EquipmentShape.defaultConnections(3, 4, Orientation.VERTICAL, 4, false, q), false, q);
                String at = standing + " turned " + q;
                assertTrue(standing.outletTurns(), at);
                assertEquals(List.of(), standing.clashes(), at);
                int[] side = EquipmentShape.side(q);
                int k = 0;
                while (standing.nozzles().get(k).role() != EquipmentShape.Role.LIQUID_OUTLET) k++;
                var line = standing.nozzles().get(k);
                assertEquals(side[0], line.axis(), at);
                assertEquals(side[1], line.sign(), at);
                assertEquals(Math.rint(line.face()[side[0]]), line.face()[side[0]], 1e-9, at);
                double[] out = new double[3];
                out[side[0]] = side[1];
                var world = standing.transform().direction(out);
                final int nozzle = k;
                var port = ShapeRasterizer.ports(standing).stream().filter(p -> p.nozzle() == nozzle).findFirst().orElseThrow();
                assertArrayEquals(new int[]{(int) Math.rint(world[0]), (int) Math.rint(world[1]), (int) Math.rint(world[2])}, new int[]{port.dx(), port.dy(), port.dz()}, at);
                double c = EquipmentShape.SKIRT_OUTLET, r0 = standing.radius(), inner = r0 * DeterministicMath.cos(Math.PI / standing.facets()) - EquipmentShape.SKIRT_WALL;
                for (double wanted : new double[]{.3, PipeSizes.MAX_OUTSIDE}) {
                    double od = PipeSizes.outsideOf(PipeSizes.code(wanted)), r = od / 2, rim = EquipmentShape.portRadius(od) + EquipmentShape.PORT_COLLAR + .02;
                    var sizes = new double[standing.nozzles().size()];
                    sizes[k] = od;
                    for (int j = 0; j < 16; j++) {
                        double t = 2 * Math.PI * j / 16, x = Math.cos(t), y = Math.sin(t);
                        assertEquals(0, crossings(standing, toward(standing, q, od + .02, .95 * r * x, c + .95 * r * y), toward(standing, q, r0 + .07, .95 * r * x, c + .95 * r * y), sizes),
                                at + " line " + od + " inside at " + j);
                        if (Math.abs(rim * x) < .5 * r0 && c + rim * y > EquipmentShape.PLATE + .01)
                            assertEquals(2, crossings(standing, toward(standing, q, Math.sqrt(inner * inner - rim * x * rim * x) - .02, rim * x, c + rim * y),
                                    toward(standing, q, Math.sqrt(r0 * r0 - rim * x * rim * x) + .02, rim * x, c + rim * y), sizes), at + " line " + od + " collar at " + j);
                    }
                }
                // Through each slot's middle nothing; on the port's side above the port, the plate's two faces.
                for (int other = 0; other < EquipmentShape.CONNECTION_SIDES; other++)
                    assertEquals(other == q ? 2 : 0, crossings(standing, toward(standing, other, 1, 0, 1.1), toward(standing, other, r0 + .05, 0, 1.1)), at + " side " + other);
            }
        // Every skirted drum at every turn: its defaults meet nothing.
        for (double d = EquipmentShape.MIN_DRUM_DIAMETER; d <= EquipmentShape.MAX_DIAMETER; d += .5)
            for (int length : new int[]{1, 2, 4, 12})
                for (int q = 0; q < EquipmentShape.CONNECTION_SIDES; q++) {
                    int skirt = EquipmentShape.minimumSkirt(d);
                    var drum = drum(d, length, Orientation.VERTICAL, Heading.NORTH, skirt, EquipmentShape.defaultConnections(d, length, Orientation.VERTICAL, skirt, false, q), false, q);
                    assertEquals(List.of(), drum.clashes(), drum + " turned " + q);
                }
        // Only a skirt's outlet turns: not a bare or lying drum's, nor a column's (the owner leaves columns alone), nor past
        // three quarter turns.
        var trays = ColumnTrays.simple(12, 6);
        for (Runnable bad : List.<Runnable>of(() -> drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4, List.of(), false, 4),
                () -> drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4, List.of(), false, -1), () -> drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 0, List.of(), false, 1),
                () -> drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2, List.of(), false, 2),
                () -> new EquipmentShape(Kind.COLUMN, 3, trays.tangentLength(3), Orientation.VERTICAL, Heading.NORTH, 4, trays, List.of(), ProcessUnit.Bank.ONE, false, 1, TowerBank.ONE, MachineDuty.NONE)))
            assertThrows(IllegalArgumentException.class, bad::run);
        assertFalse(EquipmentShape.column(3, trays, Heading.NORTH, 4).outletTurns());
        assertFalse(drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2).outletTurns());
        assertFalse(new EquipmentShape(3, 4).outletTurns());
    }

    /** A frame point {@code along} out from a standing vessel's axis towards {@link EquipmentShape#SIDES}[{@code side}], {@code across} beside that line, at height {@code y}. */
    private static double[] toward(EquipmentShape shape, int side, double along, double across, double y) {
        int[] s = EquipmentShape.side(side);
        var p = new double[]{shape.axis(), y, shape.axis()};
        p[s[0]] += s[1] * along;
        p[2 - s[0]] += across;
        return p;
    }

    @Test
    void sideConnectionsAreValidatedAndClash() {
        // A new drum's side connection is its former inlet: 0.4 D below the top tangent line, facing frame -x.
        assertEquals(List.of(new Connection(3, 6, 0)), drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4).connections());
        var placed = List.of(new Connection(3, 6, 0), new Connection(1, 6, 0), new Connection(2, 6, 1));
        assertEquals(placed, Connection.decode(Connection.encode(placed)));
        assertThrows(IllegalArgumentException.class, () -> Connection.decode(new int[]{0, 3}));
        assertThrows(IllegalArgumentException.class, () -> Connection.decode(new int[3 * (EquipmentShape.MAX_CONNECTIONS + 1)]));
        assertThrows(IllegalArgumentException.class, () -> new Connection(EquipmentShape.CONNECTION_SIDES, 3, 0));
        // D 3 m on a 4 m skirt, T/T 4 m: centre lines 0.1 m inside the tangent lines at 4 and 8 m, offsets within 0.85 R.
        assertArrayEquals(new int[]{4, 7}, EquipmentShape.stations(3, 4, Orientation.VERTICAL, 4));
        assertEquals(1, EquipmentShape.maximumOffset(3));
        for (var bad : List.of(new Connection(0, 3, 0), new Connection(0, 8, 0), new Connection(0, 5, 2)))
            assertThrows(IllegalArgumentException.class, () -> drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4, List.of(bad)), bad.toString());
        assertThrows(IllegalArgumentException.class, () -> drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4,
                java.util.Collections.nCopies(EquipmentShape.MAX_CONNECTIONS + 1, new Connection(0, 5, 0))));
        var trays = ColumnTrays.simple(12, 6);
        assertThrows(IllegalArgumentException.class, () -> new EquipmentShape(EquipmentShape.Kind.COLUMN, 3, trays.tangentLength(3), Orientation.VERTICAL,
                Heading.NORTH, 4, trays, List.of(new Connection(0, 5, 0)), ProcessUnit.Bank.ONE, false, 0, TowerBank.ONE, MachineDuty.NONE));
        // Right, left and a hillside nozzle at the back over the manway: clear of each other, of the outlets and of the
        // manway, the hillside one off centre.
        var drum = drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4, placed);
        assertEquals(List.of(), drum.clashes());
        var nozzles = drum.nozzles();
        assertEquals(5, nozzles.size());
        assertEquals(5, ShapeRasterizer.ports(drum).size());
        var hillside = nozzles.get(4);
        assertEquals(EquipmentShape.Role.SIDE, hillside.role());
        assertEquals(drum.axis() + 1, hillside.base()[0], 0);
        assertEquals(6.5, hillside.base()[1], 0);
        // Two on one place; two on neighbouring rows, clear since the owner lifted the one-free-block rule (2026-11-10):
        // their flanges at the largest pipe (1 m) only touch; one beside the bare
        // drum's liquid outlet; one on a saddle; one facing a ground too near.
        assertEquals(List.of(new Clash(1, 0)), drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4, List.of(new Connection(1, 5, 0), new Connection(1, 5, 0))).clashes());
        assertEquals(List.of(), drum(3, 6, Orientation.VERTICAL, Heading.NORTH, 4, List.of(new Connection(1, 5, 0), new Connection(1, 6, 0))).clashes());
        assertEquals(List.of(), drum(3, 6, Orientation.VERTICAL, Heading.NORTH, 4, List.of(new Connection(1, 5, 0), new Connection(1, 7, 0))).clashes());
        assertEquals(List.of(new Clash(0, Clash.LIQUID)), drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 0, List.of(new Connection(0, 1, 0))).clashes());
        assertTrue(drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2, List.of(new Connection(3, 2, 0))).clashes().contains(new Clash(0, Clash.SADDLE)));
        assertEquals(List.of(new Clash(0, Clash.GROUND)), drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 1, List.of(new Connection(3, 5, 0))).clashes());
        assertEquals(List.of(), drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2, List.of(new Connection(3, 5, 0))).clashes());
    }

    @Test
    void connectionsFitEveryDrumDesign() {
        // Owner report 2026-10-16: the default lying drum's connection met a saddle. Every new drum's connection meets
        // nothing, and a connection put where a saddle stands moves to the nearest free station on its own side.
        for (var orientation : List.of(Orientation.VERTICAL, Orientation.HORIZONTAL))
            for (double d = EquipmentShape.minDiameter(Kind.DRUM, orientation); d <= EquipmentShape.MAX_DIAMETER; d += .5)
                for (int length = 1; length <= 24; length += length < 8 ? 1 : 4)
                    for (int support : orientation.horizontal() ? new int[]{1, 2, 3} : new int[]{0, EquipmentShape.minimumSkirt(d), EquipmentShape.defaultSupport(d, orientation)}) {
                        var drum = drum(d, length, orientation, Heading.NORTH, support);
                        assertEquals(List.of(), drum.clashes(), drum.toString());
                    }
        var onSaddle = List.of(new Connection(3, 2, 0));
        assertTrue(drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2, onSaddle).clashes().contains(new Clash(0, Clash.SADDLE)));
        var fitted = EquipmentShape.fit(onSaddle, drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2));
        assertEquals(List.of(), drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2, fitted).clashes());
        assertEquals(3, fitted.getFirst().side());
        // A connection that meets nothing stays where it is; the standing drum's own default fits as it is.
        var clear = List.of(new Connection(3, 6, 0), new Connection(1, 6, 0), new Connection(2, 6, 1));
        assertEquals(clear, EquipmentShape.fit(clear, drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4)));
        // One put on the standing drum's manway moves up its own side, clear of the cover and the davit.
        assertEquals(List.of(new Connection(2, 6, 0)), EquipmentShape.fit(List.of(new Connection(2, 4, 1)), drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4)));
    }

    @Test
    void bootsAndManwaysStandClear() {
        // Owner request 2026-10-16 (photo survey A, D): a boot hangs inboard of the front saddle and 0.05 m clear of it,
        // its drain facing down with a block for its pipe above the ground; every drum from 0.9 m carries a manway; the
        // default connections meet neither.
        int boots = 0;
        for (var orientation : List.of(Orientation.VERTICAL, Orientation.HORIZONTAL))
            for (double d = EquipmentShape.minDiameter(Kind.DRUM, orientation); d <= EquipmentShape.MAX_DIAMETER; d += .5)
                for (int length = 1; length <= 24; length += length < 8 ? 1 : 4) {
                    var plain = drum(d, length, orientation, Heading.NORTH, EquipmentShape.defaultSupport(d, orientation));
                    assertEquals(d >= .9 && (orientation.horizontal() || length >= 2), plain.manway() != null, plain.toString());
                    var boot = EquipmentShape.bootFor(d, length);
                    if (!orientation.horizontal() || boot == null) continue;
                    boots++;
                    int support = EquipmentShape.minimumBootSupport(d, length);
                    var drum = drum(d, length, orientation, Heading.NORTH, support, EquipmentShape.defaultConnections(d, length, orientation, support, true), true);
                    assertEquals(List.of(), drum.clashes(), drum.toString());
                    for (double saddle : drum.saddleCentres())
                        assertTrue(Math.abs(boot.station() - saddle) >= EquipmentShape.SADDLE_WIDTH / 2 + .05 + boot.diameter() / 2 - 1e-9, drum.toString());
                    assertEquals(1, drum.nozzles().stream().filter(n -> n.role() == EquipmentShape.Role.BOOT_DRAIN).count(), drum.toString());
                    // Its drain's face a unit's neck beyond where a pipe's largest leaves the boot's head, its root 0.03 m
                    // inside it (owner decision 2026-10-21: a 0.8 m pipe has a 0.8 m root).
                    var drain = drum.nozzles().stream().filter(n -> n.role() == EquipmentShape.Role.BOOT_DRAIN).findFirst().orElseThrow();
                    assertTrue(drain.length() >= ProcessUnit.NECK + .03 - 1e-9, drum + " drain neck " + drain.length());
                    if (support > 1) assertThrows(IllegalArgumentException.class, () -> drum(drum.diameter(), drum.tangentLength(), orientation, Heading.NORTH, support - 1, List.of(), true));
                }
        assertTrue(boots > 50, "boots checked: " + boots);
        assertThrows(IllegalArgumentException.class, () -> drum(3, 9, Orientation.VERTICAL, Heading.NORTH, 2, List.of(), true));
        assertNull(EquipmentShape.bootFor(3, 1));
        // The boot, its drain's port facing down, and the manways' covers are solid.
        var lying = drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, EquipmentShape.minimumBootSupport(3, 9), List.of(), true);
        var boot = lying.bootPlace();
        assertTrue(in(lying, lying.axis() - 1.5 - boot.length() / 2, boot.station(), lying.axis()));
        int drain = 0;
        while (lying.nozzles().get(drain).role() != EquipmentShape.Role.BOOT_DRAIN) drain++;
        final int k = drain;
        assertTrue(ShapeRasterizer.ports(lying).stream().anyMatch(p -> p.nozzle() == k && p.dy() == -1 && p.port() == EquipmentShape.PortClass.LIQUID));
        for (var shape : List.of(lying, drum(3, 4, Orientation.VERTICAL, Heading.NORTH, 4), drum(1, 3, Orientation.VERTICAL, Heading.EAST, 3))) {
            var m = shape.manway();
            var p = m.at(m.face() + .03, 0, 0);
            assertTrue(in(shape, p[0], p[1], p[2]), "manway cover of " + shape);
        }
    }

    @Test
    void aBootDrumsOilLeavesBetweenItsBootAndTheFrontHead() {
        // Owner decision 2026-10-25 (a three-phase drum: Arnold and Stewart's separator, a reflux drum's general
        // arrangement): the outlets leave at the front end, the feed enters at the far end. The boot hangs inboard of the
        // front saddle; the liquid outlet faces down from the bottom centre line beyond that saddle, on the shell or on the
        // head's bottom within 0.6 of its depth from the tangent line, its root inside the drum, its face on a block face
        // under the shell with a block for its pipe above the ground. Its largest flange (0.8 m, at most D / 2, or a
        // smaller line's on the cell beside the saddle's column, owner decision 2026-10-28) stands 0.15 m clear of both saddles; the boot stands whole cells behind it, at least two (one free block between their
        // pipes), its shell clear of that flange. The vapour outlet stands on top nearer the front head than the default
        // inlet. Owner request 2026-10-25: every drum from 6 m long takes a boot; where the outlet has no room beyond the
        // front saddle it stays low on the front head (a 0.5 m drum has room on neither). The boot's and the outlet's pipes
        // drop through block columns clear of the saddles' blocks. A drum whose saddles cannot keep the boot clear takes none.
        double saddle = EquipmentShape.SADDLE_WIDTH / 2 + .15;
        int boots = 0;
        for (double d = EquipmentShape.MIN_LYING_DRUM_DIAMETER; d <= EquipmentShape.MAX_DIAMETER; d += .5)
            for (int length = 1; length <= 40; length++) {
                var b = EquipmentShape.bootFor(d, length);
                if (length >= 6 && d >= 1) assertNotNull(b, d + " x " + length);
                double size = d;
                int tangent = length;
                if (b == null) {
                    assertThrows(IllegalArgumentException.class, () -> drum(size, tangent, Orientation.HORIZONTAL, Heading.NORTH, EquipmentShape.MAX_SUPPORT, List.of(), true),
                            d + " x " + length);
                    continue;
                }
                boots++;
                int support = EquipmentShape.minimumBootSupport(d, length);
                var drum = drum(d, length, Orientation.HORIZONTAL, Heading.NORTH, support, EquipmentShape.defaultConnections(d, length, Orientation.HORIZONTAL, support, true), true);
                String at = drum + " boot " + b.station() + " outlet " + b.outlet();
                assertEquals(List.of(), drum.clashes(), at);
                var outlet = drum.nozzles().stream().filter(n -> n.role() == EquipmentShape.Role.LIQUID_OUTLET).findFirst().orElseThrow();
                assertEquals(1, drum.nozzles().stream().filter(n -> n.role() == EquipmentShape.Role.LIQUID_OUTLET).count(), at);
                if (Double.isNaN(b.outlet())) {
                    assertArrayEquals(new double[]{1, -1}, new double[]{outlet.axis(), outlet.sign()}, 0, at + " on the front head");
                    continue;
                }
                assertArrayEquals(new double[]{0, -1, b.outlet(), drum.axis()}, new double[]{outlet.axis(), outlet.sign(), outlet.base()[1], outlet.base()[2]}, 0, at);
                // Its largest line: the drum's, or less beside the saddle (owner decision 2026-10-28), what a pipe laid on it may take.
                var nozzles = drum.nozzles();
                int k = 0;
                while (nozzles.get(k).role() != EquipmentShape.Role.LIQUID_OUTLET) k++;
                assertEquals(b.largest(), NozzleBore.largest(drum, k), 1e-12, at);
                assertTrue(b.largest() >= NozzleBore.STEP && outlet.defaultOd() <= PipeSizes.outside(b.largest()) + 1e-9, at);
                double flange = PipeSizes.flange(Math.min(Math.min(PipeSizes.MAX_OUTSIDE, d / 2), PipeSizes.outside(b.largest()))) / 2;
                double face = outlet.face()[0];
                assertEquals(Math.rint(face), face, 1e-9, at);
                assertTrue(face <= drum.axis() - drum.radius() - EquipmentShape.STAND_OUT + 1e-9 && face - 1 >= -support - 1e-9, at + " face at " + face);
                assertTrue(drum.bottomTangent() - b.outlet() <= .6 * drum.headDepth() + 1e-9 && outlet.base()[0] > drum.axis() - drum.radius(), at);
                // Its depth within a block of the preferred, less up to 0.07 m for its drain's neck.
                double preferred = Math.max(.9, .6 * d);
                assertTrue(b.length() >= .4 - 1e-9 && b.length() < preferred && b.length() > preferred - 1.07 - 1e-5, at + " boot depth " + b.length());
                double gap = b.station() - b.outlet();
                assertEquals(Math.rint(gap), gap, 1e-9, at);
                assertTrue(gap >= 2 && gap >= b.diameter() / 2 + flange - 1e-9, at);
                double[] saddles = drum.saddleCentres();
                for (double c : saddles)
                    for (double pipe : new double[]{b.station(), b.outlet()}) {
                        int column = (int) Math.floor(pipe);
                        assertTrue(column < Math.floor(c - EquipmentShape.SADDLE_WIDTH / 2) || column > Math.floor(c + EquipmentShape.SADDLE_WIDTH / 2 - 1e-9), at + " pipe at " + pipe + " over the saddle at " + c);
                    }
                double front = Math.min(saddles[0], saddles[1]);
                assertTrue(b.outlet() < front && front < b.station(), at);
                for (double c : saddles) assertTrue(Math.abs(b.outlet() - c) >= saddle + flange - 1e-9, at + " saddle at " + c);
                var vapour = drum.nozzles().stream().filter(n -> n.role() == EquipmentShape.Role.VAPOUR_OUTLET).findFirst().orElseThrow();
                for (var c : drum.connections()) assertTrue(vapour.base()[1] < c.station() + .5, at + " connection at " + c.station());
            }
        assertTrue(boots > 650, boots + " boots");
        // Owner decision 2026-10-25 (a reflux drum's drawing: saddles 500 mm inside the tangent lines of a 4000 mm drum, the
        // boot leaning to the outlet end, its centre about a quarter of T/T from the tangent line): the 3 x 9 drum's boot
        // hangs 2.75 m from its front tangent line, its oil outlet on its head's bottom beyond the saddle at 1.875 m; the
        // 2 x 7 drum's 2 m (0.29 T/T), its outlet on the tangent line; the 2 x 6 drum's beside its saddle (below); a
        // 3 x 2 drum has no room for a boot between its saddles.
        assertArrayEquals(new double[]{3.5, .5}, new double[]{EquipmentShape.bootFor(3, 9).station(), EquipmentShape.bootFor(3, 9).outlet()}, 1e-12);
        assertArrayEquals(new double[]{2.5, .5}, new double[]{EquipmentShape.bootFor(2, 7).station(), EquipmentShape.bootFor(2, 7).outlet()}, 1e-12);
        assertEquals(2.5, EquipmentShape.bootFor(2, 6).station(), 1e-12);
        // Owner decision 2026-10-28 (option A of batch 2026-10-28-drum-outlet-placement): the 2 x 6 drum's oil left its front
        // head on the axis row; it faces down on its tangent line beside the saddle's column, a 0.5 m bore at most there.
        assertArrayEquals(new double[]{.5, .5}, new double[]{EquipmentShape.bootFor(2, 6).outlet(), EquipmentShape.bootFor(2, 6).largest()}, 1e-12);
        assertEquals(PipeSizes.MAX_BORE, EquipmentShape.bootFor(2, 7).largest(), 1e-12);
        assertNull(EquipmentShape.bootFor(3, 2));
        // Owner request 2026-10-25: a boot stops short of the block line its preferred depth (0.9 m or 0.6 D) would reach,
        // so its drum stands a block lower: 3 x 9 on 3 m saddles (were 4), 2 x 6 on 2 m (were 3).
        assertArrayEquals(new int[]{3, 2}, new int[]{EquipmentShape.minimumBootSupport(3, 9), EquipmentShape.minimumBootSupport(2, 6)});
    }

    @Test
    void outlineFollowsTheViewer() {
        // Owner report 2026-10-16: a fixed meridian down the drum's front cut it in half. The silhouette's two lines stand
        // where the sight lines touch the shell, at φ ± acos(R / d), and turn with the viewer; they run between the tangent
        // lines and never over a head (owner, 2026-12-01: "weird outline" across a drum's head; RoundOutline).
        var standing = drum(3, 4, Orientation.VERTICAL, Heading.EAST, 4);
        double a = standing.axis(), facet = 360.0 / standing.facets();
        for (double[] eye : new double[][]{{0, -20}, {20, 0}, {-14, 14}}) {
            double d = Math.hypot(eye[0], eye[1]), towards = Math.toDegrees(Math.atan2(eye[1], eye[0])), spread = Math.toDegrees(Math.acos(standing.outerRadius() / d));
            var p = standing.transform().point(new double[]{a + eye[0], 3, a + eye[1]});
            var meridians = new java.util.ArrayList<Double>();
            for (var s : ShapeRasterizer.outline(standing, p[0], p[1], p[2]))
                if (Math.abs(s[4] - s[1]) >= standing.tangentLength() - 1e-9) {
                    var f = standing.transform().local(new double[]{s[0], s[1], s[2]});
                    meridians.add(Math.toDegrees(Math.atan2(f[2] - a, f[0] - a)));
                }
            assertEquals(2, meridians.size(), List.of(eye[0], eye[1]).toString());
            for (double side : new double[]{-1, 1}) {
                double expected = towards + side * spread;
                assertTrue(meridians.stream().anyMatch(m -> Math.abs(Math.IEEEremainder(m - expected, 360)) <= facet / 2 + 1e-9), meridians + " for " + expected);
            }
        }
    }

    @Test
    void supportsCarryTheVessel() {
        // A skirt continues the shell to the ground on a base ring 1/8 m wider; a bare vessel touches it only at its lower apex.
        var skirted = drum(6, 10, Orientation.VERTICAL, Heading.NORTH, 5);
        double a = skirted.axis();
        assertEquals(7, skirted.width());
        assertEquals(5 + 10 + 1.5, skirted.topElevation(), 0);
        assertEquals(12, skirted.anchorChairs());
        // A drum's skirt is drawn hollow but stays solid to collision, so nothing spawns or is placed inside it.
        assertTrue(in(skirted, a - 2.8, .5, a));
        assertFalse(in(skirted, a - 3.05, .5, a));
        assertTrue(in(skirted, a + 3.1, .03, a));
        assertFalse(in(skirted, a + 3.2, .03, a));
        var bare = new EquipmentShape(6, 10);
        assertFalse(in(bare, bare.axis() + 2.8, .5, bare.axis()));
        // Saddles an eighth of T/T in from each tangent line (owner decision 2026-10-25), under the axis; nothing under the
        // vessel between them.
        for (var lying : List.of(drum(3, 9, Orientation.HORIZONTAL, Heading.NORTH, 2), drum(4, 12, Orientation.HORIZONTAL, Heading.EAST, 1))) {
            double bottom = lying.bottomTangent(), length = lying.tangentLength(), under = -lying.support() / 2.0;
            assertEquals(lying.support() + lying.width() / 2.0 + lying.radius(), lying.topElevation(), 0);
            double at = EquipmentShape.SADDLE_POSITION * length;
            for (double along : new double[]{bottom + at, bottom + length - at, bottom + .5 * length}) {
                boolean saddle = along != bottom + .5 * length;
                assertEquals(saddle, in(lying, under, along, lying.axis()), lying + " at " + along);
            }
        }
    }

    @Test
    void datasheetVolumeAndAreaBoundTheFacetedVessel() {
        // D 2 m, T/T 3 m: π·1·3 + π·8/12 = 11π/3 m³; 6π + 8 × 1.08398 m².
        var drum = new EquipmentShape(2, 3);
        assertEquals(11 * Math.PI / 3, drum.volume(), 1e-12);
        assertEquals(1.08398, EquipmentShape.HEAD_AREA_FACTOR, 1e-5);
        assertEquals(6 * Math.PI + 8 * EquipmentShape.HEAD_AREA_FACTOR, drum.surfaceArea(), 1e-12);
        assertEquals(4, drum.overallLength(), 0);
        assertEquals(4, drum.topElevation(), 0);
        // The liquid head stands over the apex-to-apex height, or a lying drum's diameter.
        assertEquals(4, drum.levelHeight(), 0);
        assertEquals(2, drum(2, 3, Orientation.HORIZONTAL, Heading.NORTH, 1).levelHeight(), 0);
        // The faceted vessel is inscribed in the smooth one: smaller, and closer for finer facets. Supports are not vessel.
        for (var shape : SHAPES) {
            if (shape.designed()) continue;
            double volume = vesselVolume(shape), area = vesselArea(shape);
            assertTrue(volume < shape.volume() && volume > .88 * shape.volume(), shape + " volume " + volume + " of " + shape.volume());
            assertTrue(area < shape.surfaceArea() && area > .9 * shape.surfaceArea(), shape + " area " + area + " of " + shape.surfaceArea());
        }
    }

    // ---- Storage vessels (owner request 2026-10-21, batch 2026-10-21-floating-roof-tanks, plan sections 3.3 and 3.5) ---

    /** Every floating-roof tank (D 4 to 40 m by 1 m, shell 4 to 24 m) and every sphere (D 4 to 24 m by 1 m, 2 to 8 m under it). */
    static List<EquipmentShape> everyStorageSize() {
        var out = new java.util.ArrayList<EquipmentShape>();
        for (int d = 4; d <= 40; d++) for (int shell = 4; shell <= 24; shell++) out.add(EquipmentShape.storage(Kind.TANK, d, shell, Heading.NORTH, 0));
        for (int d = 4; d <= 24; d++) for (int s = 2; s <= 8; s++) out.add(EquipmentShape.storage(Kind.SPHERE, d, 1, Heading.NORTH, s));
        return out;
    }

    @Test
    void storageGridsRefuseWhatThePlanLeavesOut() {
        for (double[] bad : new double[][]{{3, 8}, {41, 8}, {12.5, 8}, {12, 3}, {12, 25}, {Double.NaN, 8}})
            assertThrows(IllegalArgumentException.class, () -> EquipmentShape.storage(Kind.TANK, bad[0], bad[1], Heading.NORTH, 0), "tank " + bad[0] + " x " + bad[1]);
        assertThrows(IllegalArgumentException.class, () -> EquipmentShape.storage(Kind.TANK, 12, 8, Heading.NORTH, 1), "a tank stands at grade");
        for (double[] bad : new double[][]{{3, 2}, {25, 2}, {8.5, 2}, {8, 1}, {8, 9}})
            assertThrows(IllegalArgumentException.class, () -> EquipmentShape.storage(Kind.SPHERE, bad[0], 1, Heading.NORTH, (int) bad[1]), "sphere " + bad[0] + " on " + bad[1]);
        assertThrows(IllegalArgumentException.class, () -> EquipmentShape.storage(Kind.SPHERE, 8, 2, Heading.NORTH, 2), "a sphere has no second size");
        assertThrows(IllegalArgumentException.class, () -> EquipmentShape.storage(Kind.DRUM, 2, 3, Heading.NORTH, 0));
        // Neither takes side connections or trays: their ports are fixed.
        assertThrows(IllegalArgumentException.class, () -> new EquipmentShape(Kind.TANK, 12, 8, Orientation.VERTICAL, Heading.NORTH, 0, null,
                List.of(new Connection(0, 1, 0)), ProcessUnit.Bank.ONE, false, 0, TowerBank.ONE, MachineDuty.NONE));
        assertThrows(IllegalArgumentException.class, () -> new EquipmentShape(Kind.SPHERE, 8, 1, Orientation.VERTICAL, Heading.NORTH, 2, ColumnTrays.simple(12, 6),
                List.of(), ProcessUnit.Bank.ONE, false, 0, TowerBank.ONE, MachineDuty.NONE));
        assertEquals(37 * 21 + 21 * 7, everyStorageSize().size());
    }

    @Test
    void storageHoldsWhatThePlanSays() {
        // A tank holds liquid up to its fill height, the shell less the roof's 1 m; a sphere as a drum, its head over its diameter.
        var tank = EquipmentShape.storage(Kind.TANK, 20, 12, Heading.NORTH, 0);
        assertEquals(11, tank.fillHeight(), 0);
        assertEquals(Math.PI * 100 * 11, tank.volume(), 1e-9);
        assertEquals(11, tank.levelHeight(), 0);
        assertEquals(37.7, EquipmentShape.storage(Kind.TANK, 4, 4, Heading.NORTH, 0).volume(), .05);
        assertEquals(28_903, EquipmentShape.storage(Kind.TANK, 40, 24, Heading.NORTH, 0).volume(), 1);
        var sphere = EquipmentShape.storage(Kind.SPHERE, 14, 1, Heading.NORTH, 2);
        assertEquals(Math.PI * 14 * 14 * 14 / 6, sphere.volume(), 1e-9);
        assertEquals(14, sphere.levelHeight(), 0);
        assertEquals(33.5, EquipmentShape.storage(Kind.SPHERE, 4, 1, Heading.NORTH, 2).volume(), .05);
        assertEquals(7238.2, EquipmentShape.storage(Kind.SPHERE, 24, 1, Heading.NORTH, 2).volume(), .05);
        // Its interior cells fill its inside but the cells its shell passes through.
        for (var shape : List.of(tank, sphere)) {
            double inside = shape.kind() == Kind.TANK ? Math.PI * 100 * 12 : shape.volume(), cells = ShapeRasterizer.layout(shape).interior().size();
            assertTrue(cells < inside && cells > .65 * inside, shape + ": " + cells + " interior cells for " + inside + " m3 inside");
        }
    }

    @Test
    void storagePortsStandWhereThePlanPutsThem() {
        for (var heading : Heading.values()) for (var dimensions : new int[][]{{4, 4}, {20, 12}}) {
            // A tank: centered front/back outlets on the lowest row; its inlets on the sides; front overflow above the fill height.
            var tank = EquipmentShape.storage(Kind.TANK, dimensions[0], dimensions[1], heading, 0);
            var ports = ShapeRasterizer.ports(tank);
            boolean wide = dimensions[0] >= 6;
            int outlets = wide ? 4 : 2, inlets = wide ? 4 : 2;
            var roles = new java.util.ArrayList<EquipmentShape.Role>(java.util.Collections.nCopies(outlets, EquipmentShape.Role.LIQUID_OUTLET));
            roles.addAll(java.util.Collections.nCopies(inlets, EquipmentShape.Role.FEED));
            roles.add(EquipmentShape.Role.OVERFLOW);
            assertEquals(roles, tank.nozzles().stream().map(EquipmentShape.Nozzle::role).toList());
            assertEquals(roles.stream().map(r -> r.port).toList(), ports.stream().map(ShapeRasterizer.Port::port).toList(), tank.toString());
            for (int i = 0; i < ports.size(); i++) {
                var port = ports.get(i);
                if (roles.get(i) == EquipmentShape.Role.FEED) {
                    // Three on one side and the fourth, or both of a small tank's on one side: square to the front.
                    assertEquals(0, port.dx() * heading.dx + port.dz() * heading.dz, tank.toString());
                    assertEquals(0, port.cell().y(), tank.toString());
                    continue;
                }
                int sign = i == 0 || i == ports.size() - 1 ? 1 : -1;
                assertArrayEquals(new int[]{sign * heading.dx, 0, sign * heading.dz}, new int[]{port.dx(), port.dy(), port.dz()}, tank.toString());
            }
            var sides = ports.subList(outlets, outlets + inlets).stream().collect(java.util.stream.Collectors.groupingBy(p -> List.of(p.dx(), p.dz()), java.util.stream.Collectors.counting()));
            assertEquals(wide ? Set.of(3L, 1L) : Set.of(2L), Set.copyOf(sides.values()), tank.toString());
            // Two nozzles on a side leave a block free between their pipes.
            for (var p : ports) for (var q : ports) if (p != q && p.cell().y() == q.cell().y() && p.dx() == q.dx() && p.dz() == q.dz())
                assertTrue(Math.abs(p.cell().x() - q.cell().x()) + Math.abs(p.cell().z() - q.cell().z()) >= 2, tank.toString());
            var a = ports.get(0).cell();
            var b = ports.get(1).cell();
            var overflow = ports.getLast().cell();
            assertEquals(List.of(0, 0, dimensions[1] - 1), List.of(a.y(), b.y(), overflow.y()), tank.toString());
            // Both bottom ports share the overflow's centerline; the second ends at the opposite side of the tank.
            assertEquals(heading.dx != 0 ? overflow.z() : overflow.x(), heading.dx != 0 ? a.z() : a.x(), tank.toString());
            assertEquals(heading.dx != 0 ? a.z() : a.x(), heading.dx != 0 ? b.z() : b.x(), tank.toString());
            assertEquals(heading.dx != 0 ? overflow.x() : overflow.z(), heading.dx != 0 ? a.x() : a.z(), tank.toString());
            var frontFace = tank.transform().point(tank.nozzles().get(0).face());
            var backFace = tank.transform().point(tank.nozzles().get(1).face());
            assertTrue((frontFace[0] - backFace[0]) * heading.dx + (frontFace[2] - backFace[2]) * heading.dz > tank.diameter(), tank.toString());
            var gauge = ShapeRasterizer.floating(tank);
            assertArrayEquals(new double[]{heading.dx, 0, heading.dz}, gauge.facing(), 0, "gauge stays on the front: " + tank);
            double side = (gauge.glass()[0] - frontFace[0]) * heading.dz - (gauge.glass()[1] - frontFace[2]) * heading.dx;
            assertEquals(.85, Math.abs(side), 1e-9, "gauge stays beside the ports: " + tank);
            // A sphere: the vapour outlet up at its top, the liquid outlet on the lowest row at the box's front edge.
            var sphere = EquipmentShape.storage(Kind.SPHERE, 14, 1, heading, 2);
            var sp = ShapeRasterizer.ports(sphere);
            assertEquals(List.of(EquipmentShape.PortClass.VAPOUR, EquipmentShape.PortClass.LIQUID), sp.stream().map(ShapeRasterizer.Port::port).toList(), sphere.toString());
            assertArrayEquals(new int[]{0, 1, 0}, new int[]{sp.get(0).dx(), sp.get(0).dy(), sp.get(0).dz()}, sphere.toString());
            assertTrue(sp.get(0).cell().y() >= sphere.support() + sphere.diameter(), sphere.toString());
            assertArrayEquals(new int[]{heading.dx, 0, heading.dz}, new int[]{sp.get(1).dx(), sp.get(1).dy(), sp.get(1).dz()}, sphere.toString());
            var front = sp.get(1).cell();
            int fx = front.x() + heading.dx, fz = front.z() + heading.dz;
            assertEquals(0, front.y(), sphere.toString());
            assertTrue(fx < 0 || fz < 0 || fx >= sphere.sizeX() || fz >= sphere.sizeZ(), sphere + ": the liquid outlet ends at the front edge");
        }
    }

    /**
     * Every size: its decks and access are walked (at frame level), its pipes kept one block apart. Tanks use straight
     * ladders, spheres retain their wound stair from {@link SphereDesign#STAIR_SIZE}. Every tank's roof and any rolling
     * ladder are drawn apart. Compact tanks omit the top platform,
     * and neither compact nor tall narrow tanks have a rolling ladder.
     */
    @Test
    void everyStorageSizeIsWalkedAndKeepsItsPipesApart() {
        for (var shape : everyStorageSize()) {
            var unit = ProcessUnit.of(shape);
            ProcessUnitTest.walkedInFrame(unit);
            boolean tank = shape.kind() == Kind.TANK, stair = !tank && shape.diameter() >= SphereDesign.STAIR_SIZE;
            assertEquals(stair ? 1 : 0, unit.woundStairs().size(), shape.toString());
            assertEquals(stair, unit.ladders().isEmpty(), shape.toString());
            if (tank) {
                assertEquals(1, unit.ladders().size(), "one continuous external ladder: " + shape);
                assertEquals(0, unit.ladders().getFirst().base(), 0, "tank ladder starts at grade: " + shape);
                boolean compact = shape.diameter() < 6 && shape.tangentLength() < 6;
                boolean rolling = !compact && shape.tangentLength() <= shape.diameter();
                assertEquals(rolling ? shape.fillHeight() : 0, unit.floating.length(), 0, shape.toString());
                if (compact) assertTrue(unit.decks.isEmpty(), "compact tanks have no top platform");
                if (rolling) innerRailFlanksTheLadder(shape, unit.floating);
                else assertTrue(ShapeRasterizer.floating(shape).ladder().isEmpty(), "compact and tall narrow tanks have no rolling ladder");
                var centre = unit.roofPlan.centre();
                assertEquals(!rolling, unit.inside(new double[]{centre[0], shape.tangentLength() + Access.DECK / 2, centre[2]}),
                        "tanks without a rolling ladder have a solid safety grating at the rim: " + shape);
            }
            var nozzles = shape.nozzles();
            assertEquals(shape.kind() == Kind.TANK ? 3 : 2, nozzles.size(), shape.toString());
            for (int i = 0; i < nozzles.size(); i++)
                for (int j = i + 1; j < nozzles.size(); j++) assertFalse(nozzles.get(i).crowds(nozzles.get(j)), shape + ": " + nozzles.get(i).role() + " and " + nozzles.get(j).role());
        }
    }

    /**
     * The platform's inner rail stands in its band either side of the rolling ladder's opening, a rail band beyond it
     * (owner report 2026-10-25: on a 7 m tank the opening took the whole inner edge, its rail and posts were left out).
     */
    private static void innerRailFlanksTheLadder(EquipmentShape shape, ProcessUnit.Floating f) {
        double[] pivot = f.pivot(), along = f.along();
        double inner = shape.diameter() / 2 - FloatingRoofParts.OVERHANG, cx = pivot[0] + inner * along[0], cz = pivot[2] + inner * along[2];
        double hinge = Math.atan2(-along[2], -along[0]), rho = inner + Access.RAIL_BAND / 2;
        for (int side : new int[]{-1, 1}) {
            double t = hinge + side * (FloatingRoofParts.LADDER_OPENING + Access.RAIL_BAND) / 2 / inner;
            assertTrue(in(shape, cx + rho * Math.cos(t), pivot[1] + .7, cz + rho * Math.sin(t)), shape + ": no inner rail on side " + side);
        }
    }

    /** The sampled sizes walked in the box: decks, closed ends stopping and railed, and the wound stair at the game's collision. */
    @Test
    void storageDecksAndStairsAreWalkedInTheBox() {
        for (var shape : SHAPES) if (shape.storage()) ProcessUnitTest.walkedAndClimbed(shape);
    }

    @Test
    void aTanksRoofAndLadderAreDrawnApart() {
        var tank = EquipmentShape.storage(Kind.TANK, 20, 12, Heading.NORTH, 0);
        var f = ShapeRasterizer.floating(tank);
        assertNotNull(f);
        assertFalse(f.roof().isEmpty());
        assertFalse(f.ladder().isEmpty());
        // The roof floats on the liquid between its legs' 1.8 m and the fill height; the ladder turns down as it sinks.
        assertEquals(1.8, f.underside(0), 0);
        assertEquals(6, f.underside(6), 0);
        assertEquals(11, f.underside(50), 0);
        assertTrue(f.pitch(11) < f.pitch(6) && f.pitch(6) < f.pitch(0), f.pitch(11) + " " + f.pitch(6) + " " + f.pitch(0));
        assertEquals(tank.fillHeight(), f.length(), 0);
        double roof = 0;
        for (var p : f.roof()) roof += area(p);
        assertTrue(roof > Math.PI * 100, "the roof's area " + roof);
        assertTrue(f.roof().stream().anyMatch(p -> p.material() == Material.OPENING && p.normals()[1] > 0), "rim seal faces the opening above");
        assertNull(ShapeRasterizer.floating(EquipmentShape.storage(Kind.SPHERE, 14, 1, Heading.NORTH, 2)));
    }

    /** A frame point inside the solid. */
    private static boolean in(EquipmentShape shape, double x, double y, double z) {
        var p = shape.transform().point(new double[]{x, y, z});
        return ShapeRasterizer.inside(shape, p[0], p[1], p[2]);
    }

    private static int axial(ShapeRasterizer.CellKey key) {
        var along = key.shape().transform().direction(new double[]{0, 1, 0});
        return along[0] != 0 ? key.x() : along[1] != 0 ? key.y() : key.z();
    }

    /** Whether a point of the cell, on a 0.02 m grid, is where a ladder is climbed. */
    private static boolean reachedByClimb(EquipmentShape shape, ShapeRasterizer.Cell cell) {
        for (int i = 0; i <= 50; i++)
            for (int j = 0; j <= 50; j++)
                for (double y : new double[]{.02, .5, .98})
                    if (ShapeRasterizer.climbable(shape, cell.x() + i / 50.0, cell.y() + y, cell.z() + j / 50.0)) return true;
        return false;
    }

    private static boolean reachedByNozzle(EquipmentShape shape, ShapeRasterizer.Cell cell) {
        for (int k = 0; k < shape.nozzles().size(); k++) if (ShapeRasterizer.nozzleCells(shape, k).contains(cell)) return true;
        return false;
    }

    /** Surface pieces the segment between frame points {@code from} and {@code to} crosses. */
    private static int crossings(EquipmentShape shape, double[] from, double[] to) {
        return crossings(shape, from, to, new double[shape.nozzles().size()]);
    }

    /** As {@link #crossings(EquipmentShape, double[], double[])}, with each nozzle drawn at the pipe of outside {@code outside} (0: unconnected). */
    private static int crossings(EquipmentShape shape, double[] from, double[] to, double[] outside) {
        double[] p = shape.transform().point(from), q = shape.transform().point(to), d = {q[0] - p[0], q[1] - p[1], q[2] - p[2]};
        int count = 0;
        for (var cell : ShapeRasterizer.layout(shape).shell())
            for (var polygon : ShapeRasterizer.surface(ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z(), ShapeRasterizer.cellCodes(shape, cell, outside)))) {
                // Newell's normal, the plane through the first vertex, and the crossing point in cell coordinates.
                double[] pos = polygon.positions(), n = new double[3];
                int size = polygon.size();
                for (int i = 0; i < size; i++) {
                    int j = (i + 1) % size;
                    n[0] += (pos[3 * i + 1] - pos[3 * j + 1]) * (pos[3 * i + 2] + pos[3 * j + 2]);
                    n[1] += (pos[3 * i + 2] - pos[3 * j + 2]) * (pos[3 * i] + pos[3 * j]);
                    n[2] += (pos[3 * i] - pos[3 * j]) * (pos[3 * i + 1] + pos[3 * j + 1]);
                }
                double[] o = {p[0] - cell.x(), p[1] - cell.y(), p[2] - cell.z()};
                double denominator = n[0] * d[0] + n[1] * d[1] + n[2] * d[2];
                if (Math.abs(denominator) < 1e-12) continue;
                double t = (n[0] * (pos[0] - o[0]) + n[1] * (pos[1] - o[1]) + n[2] * (pos[2] - o[2])) / denominator;
                if (t < 0 || t > 1) continue;
                double[] x = {o[0] + t * d[0], o[1] + t * d[1], o[2] + t * d[2]};
                // Even-odd test in the plane of the normal's two smaller components.
                int drop = Math.abs(n[0]) >= Math.abs(n[1]) && Math.abs(n[0]) >= Math.abs(n[2]) ? 0 : Math.abs(n[1]) >= Math.abs(n[2]) ? 1 : 2, u = (drop + 1) % 3, v = (drop + 2) % 3;
                boolean in = false;
                for (int i = 0, j = size - 1; i < size; j = i++) {
                    double ui = pos[3 * i + u], vi = pos[3 * i + v], uj = pos[3 * j + u], vj = pos[3 * j + v];
                    if ((vi > x[v]) != (vj > x[v]) && x[u] < (uj - ui) * (x[v] - vi) / (vj - vi) + ui) in = !in;
                }
                if (in) count++;
            }
        return count;
    }

    /** Box positions of the access opening's dark back, one per polygon piece. */
    private static List<double[]> openingCentres(EquipmentShape shape) {
        var out = new java.util.ArrayList<double[]>();
        for (var cell : ShapeRasterizer.layout(shape).shell())
            for (var polygon : ShapeRasterizer.surface(ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z())))
                if (polygon.material() == Material.OPENING) {
                    var c = new double[]{cell.x(), cell.y(), cell.z()};
                    for (int i = 0; i < polygon.size(); i++) for (int a = 0; a < 3; a++) c[a] += polygon.positions()[3 * i + a] / polygon.size();
                    out.add(c);
                }
        return out;
    }

    /** Area of the faceted pressure vessel: the N-gon prism over T/T and two banded heads. */
    /** The area of a drum's manway, which stands on its shell or head. */
    private static double manwayArea(EquipmentShape shape) {
        var manway = shape.manway();
        if (manway == null) return 0;
        var mesh = new Mesh().equipment(); // drawn on the vessel's mesh: its nuts are the relief faces (R-W4)
        manway.draw(mesh);
        return mesh.area();
    }

    private static double vesselArea(EquipmentShape shape) {
        return shellArea(shape, shape.tangentLength()) + 2 * headArea(shape);
    }

    private static double vesselVolume(EquipmentShape shape) {
        return prismVolume(shape, shape.tangentLength()) + 2 * headVolume(shape);
    }

    /**
     * Volume of the faceted solid without nozzles: a skirt's prism to the ground, its base ring (an annular N-gon prism
     * 1/8 m wider) and chairs; or the vessel and two saddles, each a top plate around the contact sector, a web and two
     * ribs under the top plate's outer edge, and a base plate, and its boot. The skirt's access opening is drawn but not
     * cut from it.
     */
    private static double facetedVolume(EquipmentShape shape) {
        int n = shape.facets();
        double sin = DeterministicMath.sin(2 * Math.PI / n), cos = DeterministicMath.cos(Math.PI / n), r = shape.radius();
        if (shape.skirt()) {
            double ring = r + EquipmentShape.BASE_RING / cos;
            // A column's shell and top head are clad: the skirt stands at the shell radius, the cladding over it.
            return prismVolume(shape, shape.support(), r) + prismVolume(shape, shape.tangentLength(), shape.outerRadius())
                    + headVolume(shape, rings(shape, shape.outerRadius(), shape.outerHeadDepth()))
                    + EquipmentShape.PLATE * n / 2.0 * sin * (ring * ring - r * r)
                    + shape.anchorChairs() * EquipmentShape.BASE_RING * EquipmentShape.CHAIR * EquipmentShape.CHAIR;
        }
        if (!shape.saddles()) return vesselVolume(shape);
        int m = (int) Math.round(n * EquipmentShape.SADDLE_CONTACT_DEGREES / 720);
        double outer = r + EquipmentShape.PLATE / cos, lateral = outer * DeterministicMath.sin(2 * Math.PI * m / n), web = lateral - EquipmentShape.SADDLE_RIB;
        double width = EquipmentShape.SADDLE_WIDTH;
        double saddle = width * m * sin * (outer * outer - r * r)
                + EquipmentShape.SADDLE_WEB * underChain(shape, -web, web) + 2 * width * underChain(shape, web, lateral)
                + width * 2 * lateral * EquipmentShape.PLATE;
        return vesselVolume(shape) + 2 * saddle + bootVolume(shape);
    }

    /**
     * A lying drum's boot under the shell's bottom line: its faceted prism down to its tangent line and its 2:1 head, two
     * thirds of a prism its depth (the sliver over the line, where the shell curves up, is left out).
     */
    private static double bootVolume(EquipmentShape shape) {
        var b = shape.bootPlace();
        if (b == null) return 0;
        int sides = Math.max(12, 4 * (int) Math.ceil(.75 * Math.PI * b.diameter()));
        return sides / 2.0 * DeterministicMath.sin(2 * Math.PI / sides) * b.diameter() * b.diameter() / 4 * (b.length() + b.diameter() / 6);
    }

    /**
     * The unconnected nozzles outside the vessel: each neck from the vessel's surface on its centre line to the back of
     * its flange, and the flange. The surface across the neck differs from that on its centre line by a sliver.
     */
    private static double nozzleVolume(EquipmentShape shape) {
        double total = 0, a = shape.axis();
        for (var nozzle : shape.nozzles()) {
            double od = nozzle.defaultOd(), t = PipeSizes.flangeThickness(od), flange = PipeSizes.flange(od) / 2;
            var base = nozzle.base();
            double surface;
            if (nozzle.role() == EquipmentShape.Role.BOOT_DRAIN) surface = a - shape.radius() - shape.bootPlace().length() - shape.bootPlace().diameter() / 4; // the boot's pole
            else if (nozzle.axis() != 1) surface = a + nozzle.sign() * shape.outerRadius(); // a shell (cladding) vertex ridge
            else {
                double off = headOffset(shape, Math.hypot(base[0] - a, base[2] - a)); // the head, on a vertex meridian
                surface = nozzle.sign() > 0 ? shape.topTangent() + off : shape.bottomTangent() - off;
            }
            double depth = (surface - base[nozzle.axis()]) * nozzle.sign();
            total += Math.PI * od * od / 4 * (nozzle.length() - t - depth) + Math.PI * flange * flange * t;
        }
        return total;
    }

    /** Distance from the tangent line at which the faceted head's circumradius falls to {@code e}. */
    private static double headOffset(EquipmentShape shape, double e) {
        var rings = rings(shape, shape.outerRadius(), shape.outerHeadDepth());
        for (int k = 0; k + 1 < rings.length; k++)
            if (e >= rings[k + 1][1]) return rings[k][0] + (rings[k + 1][0] - rings[k][0]) * (rings[k][1] - e) / (rings[k][1] - rings[k + 1][1]);
        return shape.headDepth();
    }

    /** Area between a saddle's deck and its top plate's outer edge, over lateral offsets [low, high] from the axis. */
    private static double underChain(EquipmentShape shape, double low, double high) {
        int n = shape.facets(), m = (int) Math.round(n * EquipmentShape.SADDLE_CONTACT_DEGREES / 720);
        double outer = shape.radius() + EquipmentShape.PLATE / DeterministicMath.cos(Math.PI / n), area = 0;
        for (int j = n / 2 - m; j < n / 2 + m; j++) {
            double z0 = outer * DeterministicMath.sin(2 * Math.PI * j / n), z1 = outer * DeterministicMath.sin(2 * Math.PI * (j + 1) / n);
            double h0 = shape.support() + shape.width() / 2.0 + outer * DeterministicMath.cos(2 * Math.PI * j / n) - EquipmentShape.PLATE;
            double h1 = shape.support() + shape.width() / 2.0 + outer * DeterministicMath.cos(2 * Math.PI * (j + 1) / n) - EquipmentShape.PLATE;
            // The edge runs from z0 down to z1 < z0; take its part within [low, high].
            double a = Math.max(z1, low), b = Math.min(z0, high);
            if (b <= a) continue;
            double ha = h1 + (h0 - h1) * (a - z1) / (z0 - z1), hb = h1 + (h0 - h1) * (b - z1) / (z0 - z1);
            area += (b - a) * (ha + hb) / 2;
        }
        return area;
    }

    private static Set<Material> materials(EquipmentShape shape, int low, int high) {
        var found = EnumSet.noneOf(Material.class);
        for (var cell : ShapeRasterizer.layout(shape).shell())
            if (cell.y() >= low && cell.y() < high)
                for (var polygon : ShapeRasterizer.surface(ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z()))) found.add(polygon.material());
        return found;
    }

    private static double shellArea(EquipmentShape shape, double length) {
        int n = shape.facets();
        return n * 2 * shape.radius() * DeterministicMath.sin(Math.PI / n) * length;
    }

    private static double prismVolume(EquipmentShape shape, double length) {
        return prismVolume(shape, length, shape.radius());
    }

    private static double prismVolume(EquipmentShape shape, double length, double r) {
        int n = shape.facets();
        return n / 2.0 * DeterministicMath.sin(2 * Math.PI / n) * r * r * length;
    }

    private static double headArea(EquipmentShape shape) {
        int n = shape.facets();
        double sin = DeterministicMath.sin(Math.PI / n), cos = DeterministicMath.cos(Math.PI / n), area = 0;
        double[][] rings = rings(shape);
        for (int k = 0; k + 1 < rings.length; k++) {
            double dh = rings[k + 1][0] - rings[k][0], dr = (rings[k][1] - rings[k + 1][1]) * cos;
            area += n * (rings[k][1] + rings[k + 1][1]) * sin * Math.sqrt(dh * dh + dr * dr);
        }
        return area;
    }

    private static double headVolume(EquipmentShape shape) {
        return headVolume(shape, rings(shape));
    }

    private static double headVolume(EquipmentShape shape, double[][] rings) {
        int n = shape.facets();
        double polygon = n / 2.0 * DeterministicMath.sin(2 * Math.PI / n), volume = 0; // area of the N-gon of unit circumradius
        for (int k = 0; k + 1 < rings.length; k++) {
            double a = polygon * rings[k][1] * rings[k][1], b = polygon * rings[k + 1][1] * rings[k + 1][1];
            volume += (rings[k + 1][0] - rings[k][0]) / 3 * (a + b + Math.sqrt(a * b));
        }
        return volume;
    }

    /** The steel head's rings. */
    private static double[][] rings(EquipmentShape shape) {
        return rings(shape, shape.radius(), shape.headDepth());
    }

    /** Rings of a head of radius {@code r} and depth {@code depth}: a column's clad head has the outer ones. */
    private static double[][] rings(EquipmentShape shape, double r, double depth) {
        int bands = shape.bands();
        var rings = new double[bands + 1][];
        for (int k = 0; k <= bands; k++) {
            double phi = Math.PI / 2 * k / bands;
            rings[k] = new double[]{depth * DeterministicMath.sin(phi), k == bands ? 0 : r * DeterministicMath.cos(phi)};
        }
        return rings;
    }

    private static boolean sameUpToRotation(Mesh.Polygon a, Mesh.Polygon b) {
        int m = a.size();
        if (m != b.size() || a.material() != b.material()) return false;
        rotation:
        for (int r = 0; r < m; r++) {
            for (int i = 0; i < m; i++) {
                int j = (i + r) % m;
                for (int c = 0; c < 3; c++)
                    if (Math.abs(a.positions()[3 * i + c] - b.positions()[3 * j + c]) > 1e-12
                            || Math.abs(a.normals()[3 * i + c] - b.normals()[3 * j + c]) > 1e-12) continue rotation;
                for (int c = 0; c < 2; c++)
                    if (Math.abs(a.uvs()[2 * i + c] - b.uvs()[2 * j + c]) > 1e-12) continue rotation;
            }
            return true;
        }
        return false;
    }

    private static double area(Mesh.Polygon polygon) {
        var n = newell(polygon);
        return .5 * Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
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

    /**
     * A unit's round body outlines its rims on or outside its drawn shell (owner, 2026-12-01: the desalter's head seam
     * "had some glitch when being pointed at"): a rim inscribed in the radius, 24 steps, dipped under the 48-facet shell
     * between its corners. Every rim chord's middle stands at the shell's radius or past it.
     */
    @Test
    void aUnitsRoundRimNeverDipsUnderItsShell() {
        var shape = EquipmentShape.unit(Kind.DESALTER, 3.5, 16, Heading.NORTH, 0);
        double r = 1.75, a = ProcessUnit.centre(r), y = DesalterDesign.SADDLE + r;
        int rims = 0;
        for (var s : ShapeRasterizer.outline(shape, 1e3, 1e3, 1e3)) {
            var p = shape.transform().local(new double[]{s[0], s[1], s[2]});
            var q = shape.transform().local(new double[]{s[3], s[4], s[5]});
            if (Math.abs(p[2] - q[2]) > 1e-9 || Math.abs(Math.hypot(p[0] - a, p[1] - y) - r) > .02 * r) continue;
            rims++;
            double middle = Math.hypot((p[0] + q[0]) / 2 - a, (p[1] + q[1]) / 2 - y);
            assertTrue(middle >= r - 1e-7, "a rim chord's middle " + middle + " m from the axis, under the shell's " + r + " m");
        }
        assertTrue(rims >= 96, "both rims found: " + rims);
    }

    /** A drum's outline has the units' framework: rims at its tangent lines outside its shell, no line over a head. */
    @Test
    void aDrumsOutlineRimsItsTangentLinesAndCrossesNoHead() {
        var standing = drum(3, 4, Orientation.VERTICAL, Heading.EAST, 4);
        double a = standing.axis(), r = standing.outerRadius(), yB = standing.bottomTangent(), yT = standing.topTangent();
        int rims = 0;
        for (double[] eye : new double[][]{{a + 20, 1, a}, {a, yT + 6, a}, {a - 3, -2, a + 3}}) {
            var w = standing.transform().point(eye);
            for (var s : ShapeRasterizer.outline(standing, w[0], w[1], w[2])) {
                var p = standing.transform().local(new double[]{s[0], s[1], s[2]});
                var q = standing.transform().local(new double[]{s[3], s[4], s[5]});
                double rp = Math.hypot(p[0] - a, p[2] - a), rq = Math.hypot(q[0] - a, q[2] - a);
                if (rp > 1.05 * r || rq > 1.05 * r) continue; // the skirt's base ring, nozzle flanges
                if (Math.abs(p[1] - q[1]) > 1.2) assertTrue(Math.max(p[1], q[1]) <= yT + 1e-9, "an outline line above the top tangent line, over the head: " + java.util.Arrays.toString(s));
                if (Math.abs(p[1] - q[1]) < 1e-9 && (Math.abs(p[1] - yB) < 1e-9 || Math.abs(p[1] - yT) < 1e-9)) {
                    rims++;
                    assertTrue(Math.hypot((p[0] + q[0]) / 2 - a, (p[2] + q[2]) / 2 - a) >= r - 1e-7, "a rim chord under the shell");
                }
            }
        }
        assertTrue(rims >= 3 * 96, "both rims from every eye: " + rims);
    }
}
