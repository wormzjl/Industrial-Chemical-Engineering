package com.wormzjl.icheme.client;

import com.wormzjl.icheme.client.model.DrumSurfaceLight;
import com.wormzjl.icheme.client.model.FluidDeviceModel;
import com.wormzjl.icheme.client.model.ReflectionMesh;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.LineGeometry;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.science.equipment.SightGlassGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock.Shutoff;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.function.LongToIntFunction;

import static org.junit.jupiter.api.Assertions.*;

class ReflectionSkySamplesTest {
    private static final BlockPos FIRST = new BlockPos(-17, 70, -33);
    private static final int SHADOW_EDGE = FIRST.getX() + 2;

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void continuousGrassKeepsTheUndersideEvenAcrossPipeCellsAndTextureCuts(RenderDetail detail) {
        var pipe = straightPipe(detail);
        LongToIntFunction ground = pos -> BlockPos.getY(pos) < FIRST.getY() ? 0 : 15;
        LongToIntFunction openSky = pos -> 15;
        for (double y : new double[]{.27, .31, .35, .40, .48, .54, .70}) {
            double expected = 255 * Math.min(y + .5, 1);
            for (double x : new double[]{.06, .24, .43, .55, .71, .87, 1, 1.37, 1.85, 2, 2.49}) {
                assertEquals(expected, surfaceAlpha(pipe, x, y, ground), .51, "continuous grass at " + x + ", " + y);
                assertEquals(255, surfaceAlpha(pipe, x, y, openSky), .001, "suspended pipe at " + x + ", " + y);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void theEndsOfASupportAndRoofRetainContinuousShadowTransitions(RenderDetail detail) {
        var pipe = straightPipe(detail);
        LongToIntFunction support = pos -> BlockPos.getX(pos) < SHADOW_EDGE && BlockPos.getY(pos) < FIRST.getY() ? 0 : 15;
        LongToIntFunction roof = pos -> BlockPos.getX(pos) >= SHADOW_EDGE ? 15 : BlockPos.getY(pos) > FIRST.getY() ? 0 : 8;
        assertShadowTransition(pipe, support, .30);
        assertShadowTransition(pipe, roof, .70);
        assertEquals(255, surfaceAlpha(pipe, 1.5, .70, support), .001, "support leaves the pipe top lit");
        assertTrue(surfaceAlpha(pipe, 1.5, .70, roof) < surfaceAlpha(pipe, 1.5, .30, roof), "roof darkens its closest side");
    }

    @Test
    void equipmentPipeworkInterpolatesButOpaqueBodiesSampleOutsideTheirFace() {
        // The exposed vertex is at the block boundary, halfway between the open and opaque light samples.
        var positions = new double[]{0, .5, .5, 0, .5, .75, 0, .75, .5};
        var normals = new double[]{-1, 0, 0, -1, 0, 0, -1, 0, 0};
        var body = new Mesh.Polygon(positions, new double[6], normals, Mesh.Material.SHELL);
        var pipe = new Mesh.Polygon(positions, new double[6], normals, Mesh.Material.PIPE, true);
        var mesh = ReflectionMesh.of(List.of(body, pipe));
        LongToIntFunction besideWall = pos -> BlockPos.getX(pos) < FIRST.getX() ? 15 : 0;
        assertEquals(255, ReflectionSkySamples.vertexAlpha(FIRST, mesh, 0, besideWall, false));
        assertEquals(128, ReflectionSkySamples.vertexAlpha(FIRST, mesh, 3, besideWall, false));
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void aHorizontalDrumSharesShellLightBetweenTheSolidAndSatinPasses(RenderDetail detail) {
        var shape = EquipmentShape.drum(4, 10, EquipmentShape.Orientation.HORIZONTAL, EquipmentShape.Heading.NORTH, 6,
                List.of(), true);
        var mesh = ReflectionMesh.of(shape, detail);
        LongToIntFunction sky = pos -> BlockPos.getX(pos) < FIRST.getX() + 2 ? 8 : 15;
        var positions = mesh.positions();
        int v = 0, shadow = 0, daylight = 0, transition = 0, contact = 0;
        for (var polygon : ReflectionMesh.polygons(shape, detail)) {
            boolean skin = polygon.material() == Mesh.Material.SHELL || polygon.material() == Mesh.Material.HEAD;
            for (int corner = 0; corner < 3 * (polygon.size() - 2); corner++, v++) {
                assertEquals(skin, mesh.drumSkin(v), polygon.material().name());
                int sourceCorner = corner % 3 == 0 ? 0 : corner / 3 + corner % 3;
                int contactLight = mesh.contactLight(v);
                assertEquals(Math.round(255 * polygon.contactLight(sourceCorner)), contactLight);
                if (contactLight < 255) contact++;
                if (!skin) continue;
                int offset = 3 * v;
                int packed = DrumSurfaceLight.sample(FIRST, positions[offset], positions[offset + 1], positions[offset + 2],
                        pos -> sky.applyAsInt(pos) << 20);
                int alpha = ReflectionSkySamples.vertexAlpha(FIRST, mesh, v, sky, false);
                assertEquals(Math.round((packed >>> 16) * (255f / 240)), alpha);
                if (alpha == 136) shadow++;
                else if (alpha == 255) daylight++;
                else transition++;
            }
        }
        assertEquals(mesh.vertices(), v);
        assertTrue(shadow > 0 && daylight > 0 && transition > 0);
        assertTrue(contact > 0);
    }

    @Test
    void tracksOnlyBlockCentresWithNonzeroInterpolationWeight() {
        var samples = new Long2IntOpenHashMap();
        LongToIntFunction sky = packed -> {
            int light = packed == FIRST.asLong() ? 15 : 0;
            samples.put(packed, light);
            return light;
        };
        assertEquals(255, ReflectionSkySamples.pipeAlpha(FIRST, .5f, .5f, .5f, sky));
        assertEquals(1, samples.size());
        assertEquals(191, ReflectionSkySamples.pipeAlpha(FIRST, .5f, .25f, .5f, sky));
        long support = FIRST.below().asLong();
        assertTrue(samples.containsKey(support));
        assertEquals(2, samples.size());
        var monitor = new RegionLightSamples(samples, 0, 0);
        assertTrue(monitor.changed(RegionLightSamples.PERIOD, packed -> packed == support ? 9 : samples.get(packed)));
    }

    private static ReflectionMesh straightPipe(RenderDetail detail) {
        int west = Direction.WEST.ordinal(), east = Direction.EAST.ordinal();
        int outside = PipeSizes.code(.5);
        int connections = (1 << west) | (1 << east);
        long faces = ((long) outside << (7 * west)) | ((long) outside << (7 * east));
        var key = new LineGeometry.Key(Kind.PIPE, west, connections, outside, faces, 0, false);
        return new FluidDeviceModel.LineLook(new SightGlassGeometry.Key(key), false, Shutoff.NONE,
                false, false, Kind.PIPE, 0, "").mesh(detail);
    }

    private static void assertShadowTransition(ReflectionMesh pipe, LongToIntFunction sky, double y) {
        double shadow = surfaceAlpha(pipe, 1.5, y, sky), lit = surfaceAlpha(pipe, 2.5, y, sky);
        double edge = surfaceAlpha(pipe, 2, y, sky);
        assertTrue(shadow + 25 < lit);
        // The rim vertex takes both cells' light: between the shaded and the lit cell, and the same from either side. A
        // straight run is one strip per cell, so the mid-cell samples interpolate through the rim vertex itself and their
        // mean is no reference for it.
        assertTrue(shadow + 5 < edge && edge + 5 < lit, "the shared rim gets both neighbours' light: " + shadow + ", " + edge + ", " + lit);
        assertEquals(edge, surfaceAlpha(pipe, 1.999, y, sky), 1);
        assertEquals(edge, surfaceAlpha(pipe, 2.001, y, sky), 1);
    }

    /** Rasterize the reflection triangles in a side-on orthographic view, including the GPU's interpolated alpha. */
    private static double surfaceAlpha(ReflectionMesh pipe, double runX, double y, LongToIntFunction sky) {
        int cell = (int) Math.floor(runX);
        var origin = FIRST.offset(cell, 0, 0);
        double x = runX - cell;
        var p = pipe.positions();
        for (int v = 0; v < pipe.vertices(); v += 3) {
            int a = 3 * v, b = a + 3, c = a + 6;
            double area = cross(p[b] - p[a], p[b + 1] - p[a + 1], p[c] - p[a], p[c + 1] - p[a + 1]);
            if (area <= 1e-10) continue;
            double wa = cross(p[b] - x, p[b + 1] - y, p[c] - x, p[c + 1] - y) / area;
            double wb = cross(p[c] - x, p[c + 1] - y, p[a] - x, p[a + 1] - y) / area;
            double wc = 1 - wa - wb;
            if (Math.min(wa, Math.min(wb, wc)) < -1e-7) continue;
            return wa * ReflectionSkySamples.vertexAlpha(origin, pipe, v, sky, true)
                    + wb * ReflectionSkySamples.vertexAlpha(origin, pipe, v + 1, sky, true)
                    + wc * ReflectionSkySamples.vertexAlpha(origin, pipe, v + 2, sky, true);
        }
        throw new AssertionError("No pipe surface at " + runX + ", " + y);
    }

    private static double cross(double ax, double ay, double bx, double by) {
        return ax * by - ay * bx;
    }

    @Test
    void detectsLocalBlockLightChangesWhileSkylightStaysHigh() {
        long interior = 17;
        var samples = new Long2IntOpenHashMap();
        for (long pos : new long[]{4, 5, 6, 7, 16, interior}) samples.put(pos, 0xfe);
        var monitor = new RegionLightSamples(samples, 0, 0);
        LongToIntFunction newLight = pos -> pos == interior ? 0xf8 : 0xfe;

        assertFalse(monitor.changed(RegionLightSamples.PERIOD, samples::get));
        boolean changed = false;
        for (long tick = 1; tick <= RegionLightSamples.PERIOD && !changed; tick++)
            changed = monitor.changed(RegionLightSamples.PERIOD + tick, newLight);
        assertTrue(changed);
    }

    @Test
    void spreadsReadsOverGameTicksAndSkipsAdditionalFramesInTheSameTick() {
        int count = 2 * RegionLightSamples.PERIOD;
        var samples = new Long2IntOpenHashMap();
        for (int i = 0; i < count; i++) samples.put(i, 15);
        var monitor = new RegionLightSamples(samples, 100, 5);
        int[] reads = new int[count];
        LongToIntFunction steadyLight = pos -> {
            reads[(int) pos]++;
            return 15;
        };

        for (int i = 1; i <= RegionLightSamples.PERIOD; i++) {
            assertFalse(monitor.changed(100 + i, steadyLight));
            assertFalse(monitor.changed(100 + i, steadyLight));
            assertEquals(2 * i, java.util.Arrays.stream(reads).sum());
        }
        for (int calls : reads) assertEquals(1, calls);
    }
}
