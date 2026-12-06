package com.wormzjl.icheme.client.model;

import com.mojang.blaze3d.platform.NativeImage;
import com.wormzjl.icheme.science.equipment.LineGeometry;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.science.equipment.SightGlassGeometry;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.world.level.block.FluidDeviceBlock.Shutoff;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.StandaloneGeometryBakingContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PipeMillChunkModelTest {
    private static final int NORTH = Direction.NORTH.ordinal();
    private static final int RUN = (1 << NORTH) | (1 << Direction.SOUTH.ordinal());
    private static final BlockPos FIRST = new BlockPos(9, 79, -17);
    private static final int PAINT = 0xB04030;

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void laidPipeKeepsAContinuousFinishAndCachesUntintedGeometry(RenderDetail detail) {
        try (var atlas = new Atlas()) {
            var model = pipeModel(atlas, detail);
            var line = line(false, false, 0);
            var first = model.getQuads(line, PipeMillFinish.at(ModelData.EMPTY, FIRST), ShellVariant.BAKED, null);
            var second = model.getQuads(line, PipeMillFinish.at(ModelData.EMPTY, FIRST.south()), ShellVariant.BAKED, null);
            var base = model.getQuads(line, ModelData.EMPTY, ShellVariant.BAKED, null);
            assertFinish(base, first, atlas, FIRST, false);
            assertFinish(base, second, atlas, FIRST.south(), false);
            assertJoin(first, second, atlas.get("pipe_mill_steel"), detail.sides(PipeSizes.sides(.5)));
            var repeat = model.getQuads(line, PipeMillFinish.at(ModelData.EMPTY, FIRST), ShellVariant.BAKED, null);
            for (int i = 0; i < first.size(); i++) assertArrayEquals(first.get(i).getVertices(), repeat.get(i).getVertices());

            var item = model.getQuads(null, null, RandomSource.create(0), PipeMillFinish.at(ModelData.EMPTY, FIRST), null);
            assertTrue(item.stream().anyMatch(quad -> quad.getSprite() == atlas.get("pipe")));
            assertFalse(item.stream().anyMatch(quad -> atlas.isMill(quad.getSprite())));
        }
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void bakedPipePaintLeavesTheFlangeAndSightGlassFacesInTheirOwnFinishes(RenderDetail detail) {
        try (var atlas = new Atlas()) {
            var model = pipeModel(atlas, detail);
            int painted = (1 << Paint.BODY) | (1 << Paint.STRUCTURE);
            var spool = line(true, false, painted);
            var placed = PipeMillFinish.at(ModelData.EMPTY, FIRST);
            var bareSpool = model.getQuads(spool, ModelData.EMPTY, ShellVariant.BAKED, null);
            var tonedSpool = model.getQuads(spool, placed, ShellVariant.BAKED, null);
            assertFinish(bareSpool, tonedSpool, atlas, FIRST, true);
            assertTint(tonedSpool, atlas.get("pipe_satin_paint"), Paint.BODY);
            assertTint(tonedSpool, atlas.get("painted_flange"), Paint.STRUCTURE);

            var sightGlass = line(false, true, 0);
            var base = model.getQuads(sightGlass, ModelData.EMPTY, ShellVariant.REFLECTED, null);
            var finished = model.getQuads(sightGlass, placed, ShellVariant.REFLECTED, null);
            assertFinish(base, finished, atlas, FIRST, false);
            assertTrue(finished.stream().anyMatch(quad -> quad.getSprite() == atlas.get("pipe")), "window plate keeps its original sprite");
            assertTrue(finished.stream().anyMatch(quad -> quad.getSprite() == atlas.get("glass")));
        }
    }

    @ParameterizedTest
    @EnumSource(RenderDetail.class)
    void parallelRackLanesVaryIndependentlyWithoutColouringTheFrame(RenderDetail detail) {
        try (var atlas = new Atlas()) {
            var model = new PipeRackModel.Geometry().bake(atlas.context, material -> atlas.sprites.get(material.texture()), detail);
            var rack = new RackGeometry.Rack(NORTH, RackGeometry.STRAIGHT);
            var frame = RackGeometry.framed(rack, PipeRackBlockEntity.BARE, RackGeometry.BEAM_TOP);
            int rightOption = RackGeometry.option(3, RackGeometry.TIER);
            var left = new RackGeometry.Lane(RackGeometry.option(0, RackGeometry.TIER), 1, RUN, RUN, PipeSizes.code(.125));
            var right = new RackGeometry.Lane(rightOption, 1, RUN, RUN, PipeSizes.code(.125));
            var clear = List.of(Paint.BARE, Paint.BARE);
            var lanes = List.of(left, right);
            var drawn = new PipeRackBlockEntity.Drawn(frame, lanes, clear, clear, 0, lanes, List.of(), 0, List.of());
            var data = ModelData.of(PipeRackBlockEntity.DRAWN, drawn);
            var firstPosition = new BlockPos.MutableBlockPos(FIRST.getX(), FIRST.getY(), FIRST.getZ());
            var firstData = model.getModelData(null, firstPosition, null, data);
            firstPosition.set(0, 0, 0);
            assertEquals(FIRST, firstData.get(PipeMillFinish.POSITION));
            assertSame(drawn, firstData.get(PipeRackBlockEntity.DRAWN));
            var base = model.getQuads(rack, data, true);
            var first = model.getQuads(rack, firstData, true);
            var second = model.getQuads(rack, model.getModelData(null, FIRST.south(), null, data), true);
            assertTrue(first.stream().anyMatch(quad -> quad.getSprite() == atlas.get("steelwork")));
            assertFinish(base, first, atlas, FIRST, false);
            assertFinish(base, second, atlas, FIRST.south(), false);
            assertJoin(first, second, atlas.get("pipe_mill_steel"), 2 * detail.sides(PipeSizes.sides(left.diameter())));
            var leftColours = laneColours(first, atlas.get("pipe_mill_steel"), true);
            var rightColours = laneColours(first, atlas.get("pipe_mill_steel"), false);
            assertFalse(leftColours.isEmpty());
            assertEquals(leftColours.size(), rightColours.size());
            assertNotEquals(leftColours, rightColours);

            var painted = new PipeRackBlockEntity.Drawn(frame, drawn.lanes(), List.of(Paint.BARE, PAINT), clear, 0, drawn.lanes(), List.of(), 0, List.of());
            var paintedData = model.getModelData(null, FIRST, null, ModelData.of(PipeRackBlockEntity.DRAWN, painted));
            assertTint(model.getQuads(rack, paintedData, true), atlas.get("pipe_satin_paint"), 2 * rightOption + Paint.BODY);
        }
    }

    private static FluidDeviceModel pipeModel(Atlas atlas, RenderDetail detail) {
        var geometry = new FluidDeviceModel.Geometry(Kind.PIPE, false, false, false, false, false, false, false, "");
        return geometry.bake(atlas.context, material -> atlas.sprites.get(material.texture()), detail);
    }

    private static FluidDeviceModel.LineLook line(boolean spool, boolean sightGlass, int painted) {
        int code = PipeSizes.code(.5);
        long faces = (long) code << (7 * NORTH) | (long) code << (7 * Direction.SOUTH.ordinal());
        var key = new LineGeometry.Key(Kind.PIPE, NORTH, RUN, code, faces, 0, spool);
        return new FluidDeviceModel.LineLook(new SightGlassGeometry.Key(key), sightGlass, Shutoff.NONE, false, false, Kind.PIPE, painted, "");
    }

    private static void assertFinish(List<BakedQuad> base, List<BakedQuad> finished, Atlas atlas, BlockPos origin, boolean painted) {
        assertEquals(base.size(), finished.size());
        boolean varied = false;
        for (int i = 0; i < base.size(); i++) {
            var before = base.get(i);
            var after = finished.get(i);
            int[] expected = before.getVertices().clone();
            if (atlas.isMill(after.getSprite())) {
                assertSame(atlas.get(painted ? "pipe_satin_paint" : "pipe_mill_steel"), after.getSprite());
                assertSame(atlas.get(painted ? "painted_pipe" : "pipe"), before.getSprite());
                for (int v = 0; v < expected.length; v += IQuadTransformer.STRIDE) {
                    int color = v + IQuadTransformer.COLOR;
                    int shaded = PipeMillFinish.colour(expected[color], origin.getX() + coordinate(expected, v, 0),
                            origin.getY() + coordinate(expected, v, 1), origin.getZ() + coordinate(expected, v, 2), painted);
                    varied |= expected[color] != shaded;
                    expected[color] = shaded;
                }
            } else {
                assertSame(before.getSprite(), after.getSprite());
            }
            assertArrayEquals(expected, after.getVertices());
            assertEquals(before.getTintIndex(), after.getTintIndex());
        }
        assertTrue(varied, "the chunk emitted position-tinted pipe vertices");
    }

    private static void assertJoin(List<BakedQuad> first, List<BakedQuad> second, TextureAtlasSprite sprite, int corners) {
        var south = rim(first, sprite, 1);
        var north = rim(second, sprite, 0);
        // Opposite angular frames can split a rim edge at different UV tile boundaries. The two meshes share the rim corners.
        int shared = 0;
        for (var vertex : south.entrySet()) {
            var otherColour = north.get(vertex.getKey());
            if (otherColour == null) continue;
            assertEquals(vertex.getValue(), otherColour, "colour at shared rim point " + vertex.getKey());
            shared++;
        }
        assertTrue(shared >= corners, "all geometric rim corners are shared");
    }

    private record RimPoint(long x, long y) {}

    private static Map<RimPoint, Integer> rim(List<BakedQuad> quads, TextureAtlasSprite sprite, int z) {
        var rim = new LinkedHashMap<RimPoint, Integer>();
        for (var quad : quads) {
            if (quad.getSprite() != sprite) continue;
            var vertices = quad.getVertices();
            for (int v = 0; v < vertices.length; v += IQuadTransformer.STRIDE) {
                if (Math.abs(coordinate(vertices, v, 2) - z) > 1e-6) continue;
                var point = new RimPoint(Math.round(coordinate(vertices, v, 0) * 1e6), Math.round(coordinate(vertices, v, 1) * 1e6));
                int colour = vertices[v + IQuadTransformer.COLOR];
                var previous = rim.putIfAbsent(point, colour);
                if (previous != null) assertEquals(previous.intValue(), colour, "colour at repeated rim point " + point);
            }
        }
        return rim;
    }

    private static List<Integer> laneColours(List<BakedQuad> quads, TextureAtlasSprite sprite, boolean left) {
        var colours = new ArrayList<Integer>();
        for (var quad : quads) {
            if (quad.getSprite() != sprite) continue;
            var vertices = quad.getVertices();
            for (int v = 0; v < vertices.length; v += IQuadTransformer.STRIDE) {
                if ((coordinate(vertices, v, 0) < .5) == left) colours.add(vertices[v + IQuadTransformer.COLOR]);
            }
        }
        return colours;
    }

    private static double coordinate(int[] vertices, int start, int axis) {
        return Float.intBitsToFloat(vertices[start + IQuadTransformer.POSITION + axis]);
    }

    private static void assertTint(List<BakedQuad> quads, TextureAtlasSprite sprite, int tint) {
        var tinted = quads.stream().filter(quad -> quad.getSprite() == sprite).toList();
        assertFalse(tinted.isEmpty());
        assertTrue(tinted.stream().allMatch(quad -> quad.getTintIndex() == tint));
    }

    /** Distinguishable sprites sharing a UV window and one native pixel, no game registry or graphics context. */
    private static final class Atlas implements AutoCloseable {
        private final SpriteContents pixel;
        private final Map<ResourceLocation, TextureAtlasSprite> sprites = new LinkedHashMap<>();
        private final StandaloneGeometryBakingContext context;

        Atlas() {
            var atlas = ResourceLocation.fromNamespaceAndPath("icheme", "test_atlas");
            pixel = new SpriteContents(atlas, new FrameSize(1, 1), new NativeImage(1, 1, false), ResourceMetadata.EMPTY);
            var textures = new LinkedHashMap<String, ResourceLocation>();
            for (var name : List.of("particle", "pipe", "painted_pipe", "flange", "painted_flange", "steelwork",
                    "glass", "pipe_mill_steel", "pipe_satin_paint")) {
                var id = ResourceLocation.fromNamespaceAndPath("icheme", name);
                textures.put(name, id);
                sprites.put(id, new TextureAtlasSprite(atlas, pixel, 1, 1, 0, 0) {});
            }
            context = StandaloneGeometryBakingContext.create(textures);
        }

        TextureAtlasSprite get(String name) {
            return sprites.get(ResourceLocation.fromNamespaceAndPath("icheme", name));
        }

        boolean isMill(TextureAtlasSprite sprite) {
            return sprite == get("pipe_mill_steel") || sprite == get("pipe_satin_paint");
        }

        @Override
        public void close() {
            pixel.close();
        }
    }
}
