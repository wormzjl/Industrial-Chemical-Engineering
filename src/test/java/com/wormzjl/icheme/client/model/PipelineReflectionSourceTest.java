package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.LineGeometry;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.equipment.SightGlassGeometry;
import com.wormzjl.icheme.science.equipment.ValveGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock.Shutoff;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

class PipelineReflectionSourceTest {
    private static final int NORTH = 2, SOUTH = 3, EAST = 5, STRAIGHT = (1 << NORTH) | (1 << SOUTH);

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void laidPipesUseTheirDrawnSpoolBendJunctionAndOffsetReducer(RenderDetail detail) {
        var spool = new LineGeometry.Key(Kind.PIPE, NORTH, STRAIGHT, PipeSizes.code(.50), 0, 0, true);
        var bend = new LineGeometry.Key(Kind.PIPE, NORTH, 1 << NORTH | 1 << EAST, PipeSizes.code(.50), 0, 0, false);
        var junction = bend.withConnection(SOUTH, PipeSizes.code(.25), 0, 0);
        var reducer = spool.withConnection(SOUTH, PipeSizes.code(.25), 3, 0);
        for (var key : List.of(spool, bend, junction, reducer)) {
            var source = line(new SightGlassGeometry.Key(key), false, Shutoff.NONE, 1 << Paint.BODY);
            assertFans(LineGeometry.polygons(key, detail), source.mesh(detail),
                    part -> part == Mesh.Material.PIPE ? ReflectionClass.PAINT : ReflectionClass.of(part));
        }
        assertTrue(LineGeometry.polygons(spool, detail).stream().anyMatch(p -> p.material() == Mesh.Material.FLANGE));
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void rackLaneUsesItsOwnPaintedFlangeAndBarePipe(RenderDetail detail) {
        var rack = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
        var lane = new RackGeometry.Lane(0, 1, RackGeometry.runs(rack), 0, PipeSizes.code(.25));
        var polygons = RackGeometry.lane(rack, lane, false, detail);
        assertTrue(polygons.stream().anyMatch(p -> p.material() == Mesh.Material.FLANGE));
        assertTrue(polygons.stream().anyMatch(p -> p.material() == Mesh.Material.PIPE));
        var source = new PipeRackModel.LineLook(rack, lane, false, 1 << Paint.STRUCTURE);
        assertFans(polygons, source.mesh(detail),
                part -> part == Mesh.Material.FLANGE ? ReflectionClass.PAINT : ReflectionClass.of(part));
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void sightGlassKeepsOnlyItsMetalAndHandValveKeepsItsFixedBody(RenderDetail detail) {
        var pipe = new LineGeometry.Key(Kind.PIPE, NORTH, STRAIGHT, PipeSizes.code(.50), 0, 0, false);
        var key = new SightGlassGeometry.Key(pipe, SightGlassGeometry.Axis.Y);
        var glass = SightGlassGeometry.build(key, false, detail);
        assertFalse(glass.glass().isEmpty());
        assertFans(glass.metal(), line(key, true, Shutoff.NONE, 0).mesh(detail), ReflectionClass::of);

        var open = line(key, false, Shutoff.OPEN, 0).mesh(detail);
        var closed = line(key, false, Shutoff.CLOSED, 0).mesh(detail);
        var fixed = ValveGeometry.shutoff(pipe, true, false, detail, false);
        assertTrue(ReflectionMesh.of(ValveGeometry.shutoff(pipe, true, false, detail)).vertices() > open.vertices());
        assertFans(fixed, open, ReflectionClass::of);
        assertFans(fixed, closed, ReflectionClass::of);
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void standaloneBoundaryReflectsConnectionHardwareButLeavesItsHousing(RenderDetail detail) {
        var plain = new LineGeometry.Key(Kind.GENERATOR, NORTH, 0, PipeSizes.code(.50), 0, 0, false);
        assertTrue(LineGeometry.polygons(plain, detail).stream().anyMatch(p -> p.material() == Mesh.Material.PIPE));
        assertEquals(0, line(new SightGlassGeometry.Key(plain), false, Shutoff.NONE, 0).mesh(detail).vertices());

        var connected = plain.withConnection(EAST, PipeSizes.code(.75), 0, 0);
        var drawn = LineGeometry.polygons(connected, detail);
        var connection = LineGeometry.connectionPolygons(connected, detail);
        assertTrue(connection.stream().anyMatch(p -> p.material() == Mesh.Material.BOLT || p.material() == Mesh.Material.BOLT_FACE));
        assertTrue(connection.size() < drawn.size());
        assertTrue(connection.stream().allMatch(p -> drawn.stream().anyMatch(q -> samePolygon(p, q))));
        assertFans(connection, line(new SightGlassGeometry.Key(connected), false, Shutoff.NONE, 0).mesh(detail),
                ReflectionClass::of);
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void nozzleUsesTheCurrentConnectedBoreAndTheActualChunkClips(RenderDetail detail) {
        var shape = EquipmentShape.drum(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 5,
                EquipmentShape.defaultConnections(1.5, 4, EquipmentShape.Orientation.HORIZONTAL, 5, true), true);
        var port = ShapeRasterizer.ports(shape).getFirst();
        var cell = port.cell();
        var outside = new double[shape.nozzles().size()];
        outside[port.nozzle()] = .75;
        var connected = ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z(), ShapeRasterizer.cellCodes(shape, cell, outside));
        var unconnected = ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z());
        assertTrue(ShapeRasterizer.hasNozzles(connected));
        assertTrue(ShapeRasterizer.hasNozzles(unconnected));
        var nozzle = new PipeSurface.Nozzle(connected).mesh(detail);
        var stock = new PipeSurface.Nozzle(unconnected).mesh(detail);
        assertFalse(Arrays.equals(nozzle.positions(), stock.positions()));

        var nozzles = ShapeRasterizer.nozzleSurface(connected, detail);
        var chunk = ShapeRasterizer.chunkSurface(connected, detail);
        assertFalse(nozzles.isEmpty());
        var end = chunk.subList(chunk.size() - nozzles.size(), chunk.size());
        for (int i = 0; i < end.size(); i++) assertTrue(samePolygon(nozzles.get(i), end.get(i)));
        assertFans(end, nozzle, ReflectionClass::of);
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void exchangerNozzleFlangesUseSteelUntilItsPipeFlangesArePainted(RenderDetail detail) {
        var shape = EquipmentShape.unit(EquipmentShape.Kind.EXCHANGER, 2, 6, EquipmentShape.Heading.NORTH, 2);
        var port = ShapeRasterizer.ports(shape).getFirst();
        var cell = port.cell();
        var outside = new double[shape.nozzles().size()];
        outside[port.nozzle()] = .4;
        var connected = ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z(), ShapeRasterizer.cellCodes(shape, cell, outside));
        int slot = Arrays.binarySearch(ShapeRasterizer.nozzleIndices(connected), port.nozzle());
        assertTrue(slot >= 0);
        var polygons = ShapeRasterizer.nozzleSurface(connected, detail, slot);
        assertTrue(polygons.stream().anyMatch(polygon -> polygon.material() == Mesh.Material.FLANGE));
        assertTrue(polygons.stream().allMatch(polygon -> polygon.material().channel() == -1));
        assertFans(polygons, new PipeSurface.FinishedNozzle(connected, slot, 0).mesh(detail), ReflectionClass::of);
        var painted = new PipeSurface.FinishedNozzle(connected, slot, 1 << Paint.STRUCTURE).mesh(detail);
        assertFans(polygons, painted, material -> material == Mesh.Material.FLANGE ? ReflectionClass.PAINT : ReflectionClass.of(material));
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void twinHeaterManifoldsUseTheirOwnNozzleFinishBeyondTheNozzleCells(RenderDetail detail) {
        var heater = EquipmentShape.unit(EquipmentShape.Kind.CABIN_HEATER, 4, 25, EquipmentShape.Heading.EAST, 3);
        var nozzles = heater.nozzles();
        var ports = ShapeRasterizer.ports(heater);
        int inlet = ports.stream().filter(port -> nozzles.get(port.nozzle()).role() == EquipmentShape.Role.RADIANT_INLET)
                .findFirst().orElseThrow().nozzle();
        int outlet = ports.stream().filter(port -> nozzles.get(port.nozzle()).role() == EquipmentShape.Role.RADIANT_OUTLET)
                .findFirst().orElseThrow().nozzle();

        assertManifoldFinish(heater, inlet, outlet, detail);
        assertManifoldFinish(heater, outlet, inlet, detail);
    }

    private static void assertManifoldFinish(EquipmentShape heater, int nozzle, int other, RenderDetail detail) {
        var physicalCells = ShapeRasterizer.nozzleCells(heater, nozzle);
        var finishCells = ShapeRasterizer.nozzleFinishCells(heater, nozzle);
        var otherFinishCells = ShapeRasterizer.nozzleFinishCells(heater, other);
        assertTrue(finishCells.containsAll(physicalCells), "the finish still reaches the nozzle itself");
        var cell = finishCells.stream()
                .filter(at -> !physicalCells.contains(at) && !otherFinishCells.contains(at))
                .findFirst().orElseThrow(() -> new AssertionError("no manifold cell specific to nozzle " + nozzle));

        var key = ShapeRasterizer.key(heater, cell.x(), cell.y(), cell.z());
        assertTrue(ShapeRasterizer.hasNozzles(key), "the finish is drawn even without a connected bore");
        var slots = ShapeRasterizer.nozzleIndices(key);
        int slot = java.util.stream.IntStream.range(0, slots.length).filter(index -> slots[index] == nozzle)
                .findFirst().orElseThrow();
        assertFalse(Arrays.stream(slots).anyMatch(index -> index == other), "the other radiant stream cannot color this cell");

        var polygons = ShapeRasterizer.nozzleSurface(key, detail, slot);
        assertTrue(polygons.stream().anyMatch(polygon -> polygon.material() == Mesh.Material.PIPE && polygon.pipework()));
        var body = ShapeRasterizer.chunkBodySurface(key, detail);
        assertFalse(polygons.stream().anyMatch(pipe -> body.stream().anyMatch(part -> samePolygon(pipe, part))),
                "the body layer must not draw a second copy of the manifold");

        var bare = PipeSurface.nozzles(key, 0).getFirst().mesh(detail);
        assertFans(ShapeRasterizer.nozzleSurface(key, detail), bare, ReflectionClass::of);
        var painted = PipeSurface.nozzles(key, 1 << (2 * slot + Paint.BODY)).get(slot).mesh(detail);
        assertFans(polygons, painted, material -> material == Mesh.Material.PIPE ? ReflectionClass.PAINT : ReflectionClass.of(material));
    }

    private static FluidDeviceModel.LineLook line(SightGlassGeometry.Key key, boolean sightGlass, Shutoff valve, int painted) {
        return new FluidDeviceModel.LineLook(key, sightGlass, valve, false, false, Kind.PIPE, painted, "");
    }

    private static boolean samePolygon(Mesh.Polygon a, Mesh.Polygon b) {
        return a.material() == b.material() && Arrays.equals(a.positions(), b.positions())
                && Arrays.equals(a.normals(), b.normals()) && Arrays.equals(a.uvs(), b.uvs());
    }

    private static void assertFans(List<Mesh.Polygon> polygons, ReflectionMesh mesh,
                                   Function<Mesh.Material, ReflectionClass> finish) {
        assertTrue(mesh.vertices() > 0);
        int vertex = 0;
        for (var polygon : polygons) {
            var type = finish.apply(polygon.material());
            if (type == null) continue;
            for (int i = 1; i + 1 < polygon.size(); i++) {
                for (int corner : new int[]{0, i, i + 1}) {
                    assertEquals((byte) type.ordinal(), mesh.classes()[vertex]);
                    for (int axis = 0; axis < 3; axis++) {
                        assertEquals((float) polygon.positions()[3 * corner + axis], mesh.positions()[3 * vertex + axis]);
                        assertEquals((float) polygon.normals()[3 * corner + axis], mesh.normals()[3 * vertex + axis]);
                    }
                    vertex++;
                }
            }
        }
        assertEquals(mesh.vertices(), vertex);
    }
}
