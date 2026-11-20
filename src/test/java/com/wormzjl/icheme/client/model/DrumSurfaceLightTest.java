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
