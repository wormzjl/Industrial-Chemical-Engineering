package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.function.LongToIntFunction;

import static org.junit.jupiter.api.Assertions.*;

class DrumSurfaceLightTest {
    private static final BlockPos ORIGIN = new BlockPos(-33, 70, -17);

    @Test
    void shadowCoreStaysDarkAndSkyAndTorchlightJoinIndependentlyAtTheEdge() {
        int border = ORIGIN.getX() + 2;
        LongToIntFunction light = pos -> BlockPos.getX(pos) < border ? LightTexture.pack(14, 9) : LightTexture.pack(2, 15);
        var left = ORIGIN.offset(1, 0, 0);
        var right = ORIGIN.offset(2, 0, 0);
        assertEquals(LightTexture.pack(14, 9), DrumSurfaceLight.sample(left, .5, .5, .5, light));
        assertEquals(LightTexture.pack(2, 15), DrumSurfaceLight.sample(right, .5, .5, .5, light));
        assertEquals(LightTexture.pack(14, 12), DrumSurfaceLight.sample(left, .75, .5, .5, light));
        assertEquals(LightTexture.pack(8, 15), DrumSurfaceLight.sample(right, .25, .5, .5, light));
        for (double y : new double[]{0, .3, .5, .8, 1}) {
            for (double z : new double[]{0, .35, .7, 1}) {
                int expected = LightTexture.pack(14, 15);
                assertEquals(expected, DrumSurfaceLight.sample(left, 1, y, z, light));
                assertEquals(expected, DrumSurfaceLight.sample(right, 0, y, z, light));
            }
        }
    }

    /**
     * A block at (0, 10, 0) over a shell leaves the column under it at sky light 14, the open air round it at 15 (the
     * desalter's band, owner 2026-12-01). A facet facing sideways in the column takes the 15 beside it, a facet facing the
     * block keeps the column's 14, one facing the ground keeps its cell's light, and a cell with no brighter face neighbour
     * keeps its own light everywhere.
     */
    @Test
    void aFacetInAShadedColumnTakesTheLightOfTheCellsItFaces() {
        LongToIntFunction light = pos -> BlockPos.getX(pos) == 0 && BlockPos.getZ(pos) == 0
                ? BlockPos.getY(pos) == 10 ? 0 : BlockPos.getY(pos) < 2 ? 0 : LightTexture.pack(0, 14)
                : BlockPos.getY(pos) < 2 ? 0 : LightTexture.pack(0, 15);
        assertEquals(LightTexture.pack(0, 15), DrumSurfaceLight.facing(0, 5, 0, 0, 0, 1, light));
        assertEquals(LightTexture.pack(0, 15), DrumSurfaceLight.facing(0, 5, 0, -1, 0, 0, light));
        assertEquals(LightTexture.pack(0, 14), DrumSurfaceLight.facing(0, 9, 0, 0, 1, 0, light));
        assertEquals(LightTexture.pack(0, 14), DrumSurfaceLight.facing(0, 2, 0, 0, -1, 0, light));
        // Half way between the column above and the open side: the mean of 14 and 15 in the lightmap's sixteenths.
        assertEquals((14 * 16 + 15 * 16) / 2, DrumSurfaceLight.facing(0, 5, 0, 0, .7071, .7071, light) >>> 16);
        assertTrue(DrumSurfaceLight.brighterNeighbour(0, 5, 0, light));
        assertFalse(DrumSurfaceLight.brighterNeighbour(3, 5, 3, light));
        for (var n : new double[][]{{1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {.6, .8, 0}})
            assertEquals(LightTexture.pack(0, 15), DrumSurfaceLight.facing(3, 5, 3, n[0], n[1], n[2], light));
    }

    @Test
    void normalDrumQuadsKeepPaintAndGeometryWithIdenticalLightAtSharedVertices() {
        var shape = EquipmentShape.drum(4, 10, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 6,
                List.of(), true);
        var seen = new HashMap<Point, Vertex>();
        LongToIntFunction light = pos -> LightTexture.pack(
                BlockPos.getX(pos) < ORIGIN.getX() + 2 ? 7 : 0,
                BlockPos.getY(pos) < ORIGIN.getY() + 9 ? 13 : 15);
        int shared = 0, mixedLight = 0;
        for (var cell : ShapeRasterizer.layout(shape).shell()) {
            var key = ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z());
            var world = ORIGIN.offset(cell.x(), cell.y(), cell.z());
            for (var polygon : ShapeRasterizer.chunkSurface(key)) {
                if (!ReflectionMesh.isDrumSkinMaterial(polygon.material())) continue;
                var input = fixtureQuad(polygon.positions(), polygon.size());
                var result = EquipmentShellModel.lightSkin(List.of(input), world, light).getFirst();
                assertEquals(Paint.BODY, result.getTintIndex());
                assertEquals(input.getDirection(), result.getDirection());
                assertEquals(input.isShade(), result.isShade());
                assertEquals(input.hasAmbientOcclusion(), result.hasAmbientOcclusion());
                var coordinates = result.getVertices();
                var unlit = coordinates.clone();
                for (int v = 0; v < coordinates.length; v += IQuadTransformer.STRIDE) {
                    int p = v + IQuadTransformer.POSITION, uv2 = v + IQuadTransformer.UV2;
                    unlit[uv2] = 0;
                    var point = new Point(
                            Math.round((world.getX() + (double) Float.intBitsToFloat(coordinates[p])) * 1e6),
                            Math.round((world.getY() + (double) Float.intBitsToFloat(coordinates[p + 1])) * 1e6),
                            Math.round((world.getZ() + (double) Float.intBitsToFloat(coordinates[p + 2])) * 1e6));
                    int packed = coordinates[uv2];
                    int old = light.applyAsInt(world.asLong());
                    assertTrue((packed >>> 16) >= (old >>> 16) && (packed & 0xffff) >= (old & 0xffff),
                            "vanilla and Sodium's per-channel maximum must retain the baked light");
                    if (packed != old) mixedLight++;
                    var previous = seen.putIfAbsent(point, new Vertex(world, packed));
                    if (previous != null && !previous.cell().equals(world)) {
                        assertEquals(previous.light() >>> 16, packed >>> 16, 1);
                        assertEquals(previous.light() & 0xffff, packed & 0xffff, 1);
                        shared++;
                    }
                }
                assertArrayEquals(input.getVertices(), unlit);
            }
        }
        assertTrue(shared > 100, "the test must exercise real shared cell boundaries");
        assertTrue(mixedLight > 100, "the section must contain genuinely interpolated light");
    }

    /**
     * The chunk build lights a drum skin through {@link DrumSurfaceLight#cached}; the skin reads cells two away from its own
     * (a 3-cell cache crashed the test world's first chunk build, 2026-12-03). Every cell has its own light here, so a
     * cache slot shared by two cells shows as a changed vertex.
     */
    @Test
    void cachedLightGivesEveryDrumSkinVertexTheLightOfDirectReads() {
        var shape = EquipmentShape.drum(4, 10, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 6,
                List.of(), true);
        LongToIntFunction light = pos -> LightTexture.pack(
                Math.floorMod(BlockPos.getX(pos) * 7 + BlockPos.getZ(pos) * 3, 16),
                Math.floorMod(BlockPos.getY(pos) * 5 + BlockPos.getZ(pos), 16));
        int quads = 0;
        for (var cell : ShapeRasterizer.layout(shape).shell()) {
            var key = ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z());
            var world = ORIGIN.offset(cell.x(), cell.y(), cell.z());
            var cached = DrumSurfaceLight.cached(world, light);
            for (var polygon : ShapeRasterizer.chunkSurface(key)) {
                if (!ReflectionMesh.isDrumSkinMaterial(polygon.material())) continue;
                var input = List.of(fixtureQuad(polygon.positions(), polygon.size()));
                assertArrayEquals(EquipmentShellModel.lightSkin(input, world, light).getFirst().getVertices(),
                        EquipmentShellModel.lightSkin(input, world, cached).getFirst().getVertices());
                quads++;
            }
            assertEquals(DrumSurfaceLight.facing(world.getX(), world.getY(), world.getZ(), .6, -.8, 0, light),
                    DrumSurfaceLight.facing(world.getX(), world.getY(), world.getZ(), .6, -.8, 0, cached));
        }
        assertTrue(quads > 100, "the test must light a real drum skin");
        // Beyond the cached reach the cache reads through.
        var cached = DrumSurfaceLight.cached(ORIGIN, light);
        for (var far : new BlockPos[]{ORIGIN.offset(3, 0, 0), ORIGIN.offset(0, -5, 2), ORIGIN.offset(-2, 2, -3)})
            assertEquals(light.applyAsInt(far.asLong()), cached.applyAsInt(far.asLong()));
    }

    private record Point(long x, long y, long z) {}
    private record Vertex(BlockPos cell, int light) {}

    private static BakedQuad fixtureQuad(double[] positions, int corners) {
        var vertices = new int[4 * IQuadTransformer.STRIDE];
        for (int corner = 0; corner < 4; corner++) {
            int offset = corner * IQuadTransformer.STRIDE;
            int position = 3 * Math.min(corner, corners - 1);
            for (int axis = 0; axis < 3; axis++) {
                vertices[offset + IQuadTransformer.POSITION + axis] = Float.floatToIntBits((float) positions[position + axis]);
            }
            vertices[offset + IQuadTransformer.COLOR] = 0xff887766;
            vertices[offset + IQuadTransformer.UV0] = Float.floatToIntBits(.2f);
            vertices[offset + IQuadTransformer.UV0 + 1] = Float.floatToIntBits(.25f);
            vertices[offset + IQuadTransformer.NORMAL] = 0x7f7f7f;
        }
        return new BakedQuad(vertices, Paint.BODY, Direction.NORTH, null, false, false);
    }
}
