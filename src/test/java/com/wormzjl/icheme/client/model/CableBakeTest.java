package com.wormzjl.icheme.client.model;

import com.mojang.blaze3d.platform.NativeImage;
import com.wormzjl.icheme.science.equipment.CableMedium;
import com.wormzjl.icheme.science.equipment.ConduitGeometry;
import com.wormzjl.icheme.science.equipment.PipeSizes;
import com.wormzjl.icheme.science.equipment.RackGeometry;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.world.level.block.entity.ConduitBlockEntity;
import com.wormzjl.icheme.world.level.block.entity.PipeRackBlockEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.StandaloneGeometryBakingContext;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongToIntFunction;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Socket leads and rack cables in their host cell's chunk model (bench F2): the quads at their offset, each vertex lit by
 * {@link DrumSurfaceLight#sample} at its world position, and nothing added for a cell that hosts none.
 */
class CableBakeTest {
    private static final BlockPos HOST = new BlockPos(-35, 68, -19);
    private static final int RUN = (1 << Direction.NORTH.ordinal()) | (1 << Direction.SOUTH.ordinal());

    @Test
    void leadsSitAtTheirOffsetLitAtTheirWorldPosition() {
        try (var atlas = new Atlas()) {
            for (var medium : CableMedium.values()) {
                var model = conduit(atlas, medium);
                // A lead leaving its socket east and entering its cable 3.58 m on, crossing from shade into open light.
                var lead = new ConduitBlockEntity.Lead(Direction.EAST, new Vec3(3.58, 0, 0), medium, new Vec3(.42, .5, .5));
                int shadow = LightTexture.pack(0, 2), sky = LightTexture.pack(0, 15);
                LongToIntFunction light = packed -> BlockPos.getX(packed) < HOST.getX() + 2 ? shadow : sky;

                var lit = CableBake.quads(List.of(lead), null, HOST, light);
                var unlit = ConduitModel.finish(medium).bake(CableBake.leadPolygons(Direction.EAST, lead.end(), medium));
                assertEquals(unlit.size(), lit.size(), medium::name);
                int near = 0, far = 0;
                for (int q = 0; q < lit.size(); q++) {
                    int[] before = unlit.get(q).getVertices(), after = lit.get(q).getVertices();
                    for (int v = 0; v < after.length; v += IQuadTransformer.STRIDE) {
                        int p = v + IQuadTransformer.POSITION;
                        double x = lead.offset().x + Float.intBitsToFloat(before[p]);
                        double y = lead.offset().y + Float.intBitsToFloat(before[p + 1]);
                        double z = lead.offset().z + Float.intBitsToFloat(before[p + 2]);
                        assertEquals((float) x, Float.intBitsToFloat(after[p]));
                        assertEquals((float) y, Float.intBitsToFloat(after[p + 1]));
                        assertEquals((float) z, Float.intBitsToFloat(after[p + 2]));
                        int expected = DrumSurfaceLight.sample(HOST, x, y, z, light);
                        assertEquals(expected, after[v + IQuadTransformer.UV2]);
                        if (x < 1) {
                            assertEquals(shadow, expected);
                            near++;
                        } else if (x > 2) {
                            assertEquals(sky, expected);
                            far++;
                        }
                        // Everything but the position and the lightmap is the baked quad's.
                        for (int k = 0; k < IQuadTransformer.STRIDE; k++)
                            if (k < IQuadTransformer.POSITION || k > IQuadTransformer.POSITION + 2)
                                if (k != IQuadTransformer.UV2) assertEquals(before[v + k], after[v + k]);
                    }
                    assertSame(unlit.get(q).getSprite(), lit.get(q).getSprite());
                    assertEquals(unlit.get(q).getTintIndex(), lit.get(q).getTintIndex());
                    assertEquals(unlit.get(q).isShade(), lit.get(q).isShade());
                }
                assertTrue(near > 0 && far > 0, "The lead crosses from shade into open light: " + medium);
            }
        }
    }

    @Test
    void theConduitModelAppendsItsLeadsAndAddsNothingWithoutThem() {
        try (var atlas = new Atlas()) {
            var model = conduit(atlas, CableMedium.DATA);
            var key = new ConduitGeometry.Key(RUN, 0, CableMedium.DATA);
            var bare = ModelData.builder().with(ConduitBlockEntity.GEOMETRY, key).with(ConduitBlockEntity.MARKED, false).build();
            assertSame(bare, model.getModelData(null, HOST, null, bare), "a cell with no leads keeps its model data");
            var body = model.getQuads(null, null, RandomSource.create(0), bare, null);
            assertFalse(body.isEmpty());

            var lead = new ConduitBlockEntity.Lead(Direction.UP, new Vec3(0, .8, 0), CableMedium.DATA, new Vec3(.5, .1, .5));
            var withLead = bare.derive().with(ConduitBlockEntity.LEADS, List.of(lead)).build();
            var placed = model.getQuads(null, null, RandomSource.create(0), model.getModelData(null, new BlockPos.MutableBlockPos(1, 2, 3), null, withLead), null);
            var expected = CableBake.quads(List.of(lead), null, new BlockPos(1, 2, 3), packed -> 0);
            assertEquals(body.size() + expected.size(), placed.size());
            for (int i = 0; i < body.size(); i++) assertArrayEquals(body.get(i).getVertices(), placed.get(i).getVertices());
            for (int i = 0; i < expected.size(); i++)
                assertArrayEquals(expected.get(i).getVertices(), placed.get(body.size() + i).getVertices());
        }
    }

    @Test
    void aRackDrawsItsCablesInTheirLanesAfterItsFrame() {
        try (var atlas = new Atlas()) {
            conduit(atlas, CableMedium.DATA);
            conduit(atlas, CableMedium.POWER);
            var rackModel = new PipeRackModel.Geometry().bake(atlas.context, m -> atlas.sprites.get(m.texture()), RenderDetail.NORMAL);
            var rack = new RackGeometry.Rack(Direction.NORTH.ordinal(), RackGeometry.STRAIGHT);
            var frame = RackGeometry.framed(rack, RackGeometry.BARE, RackGeometry.BEAM_TOP);
            var drawn = new PipeRackBlockEntity.Drawn(frame, List.of(), List.of(), List.of(), 0, List.of(), List.of(), 0, List.of());
            var bare = ModelData.of(PipeRackBlockEntity.DRAWN, drawn);
            var frameOnly = rackModel.getQuads(rack, rackModel.getModelData(null, HOST, null, bare), true);

            var looks = List.of(cable(rack, RackGeometry.option(0, RackGeometry.TIER), CableMedium.DATA), cable(rack, RackGeometry.option(3, RackGeometry.TIER), CableMedium.POWER));
            var cabled = ModelData.builder().with(PipeRackBlockEntity.DRAWN, drawn).with(PipeRackBlockEntity.CABLES, looks).build();
            var placed = rackModel.getQuads(rack, rackModel.getModelData(null, HOST, null, cabled), true);
            int shadow = LightTexture.pack(3, 5), sky = LightTexture.pack(0, 14);
            LongToIntFunction light = packed -> BlockPos.getY(packed) > HOST.getY() ? sky : shadow;
            var lit = CableBake.quads(null, looks, HOST, light);
            int expected = 0;
            for (var look : looks)
                expected += ConduitModel.finish(look.geometry().medium())
                        .bake(ConduitGeometry.lane(look.rack(), look.lane(), look.geometry(), look.marked())).size();
            assertEquals(expected, lit.size());
            assertEquals(frameOnly.size() + lit.size(), placed.size());
            for (int i = 0; i < frameOnly.size(); i++) assertArrayEquals(frameOnly.get(i).getVertices(), placed.get(i).getVertices());
            // The lanes sit in the cell (no offset), each vertex lit at its own world position.
            for (var quad : lit) {
                var vertices = quad.getVertices();
                for (int v = 0; v < vertices.length; v += IQuadTransformer.STRIDE) {
                    int p = v + IQuadTransformer.POSITION;
                    double x = Float.intBitsToFloat(vertices[p]), y = Float.intBitsToFloat(vertices[p + 1]), z = Float.intBitsToFloat(vertices[p + 2]);
                    assertEquals(DrumSurfaceLight.sample(HOST, x, y, z, light), vertices[v + IQuadTransformer.UV2]);
                }
            }
            // The item draws no cable.
            assertEquals(rackModel.getQuads(null, null, RandomSource.create(0), cabled, null).size(),
                    rackModel.getQuads(null, null, RandomSource.create(0), bare, null).size());
        }
    }

    private static PipeRackBlockEntity.CableLook cable(RackGeometry.Rack rack, int option, CableMedium medium) {
        double outside = medium.outside();
        var lane = new RackGeometry.Lane(option, RackGeometry.width(outside), RUN, RUN, PipeSizes.code(outside));
        return new PipeRackBlockEntity.CableLook(rack, lane, new ConduitGeometry.Key(RUN, 0, medium), true);
    }

    private static ConduitModel conduit(Atlas atlas, CableMedium medium) {
        return (ConduitModel) new ConduitModel.Geometry(medium).bake(atlas.context, null, m -> atlas.sprites.get(m.texture()), null, null);
    }

    private static final class Atlas implements AutoCloseable {
        private final SpriteContents pixel;
        private final Map<ResourceLocation, TextureAtlasSprite> sprites = new LinkedHashMap<>();
        private final StandaloneGeometryBakingContext context;

        Atlas() {
            var atlas = ResourceLocation.fromNamespaceAndPath("icheme", "test_atlas");
            pixel = new SpriteContents(atlas, new FrameSize(1, 1), new NativeImage(1, 1, false), ResourceMetadata.EMPTY);
            var textures = new LinkedHashMap<String, ResourceLocation>();
            for (var name : List.of("particle", "pipe", "painted_pipe", "flange", "painted_flange", "steelwork", "glass",
                    "pipe_mill_steel", "pipe_satin_paint", "cable", "fitting", "opening", "marker")) {
                var id = ResourceLocation.fromNamespaceAndPath("icheme", name);
                textures.put(name, id);
                sprites.put(id, new TextureAtlasSprite(atlas, pixel, 1, 1, 0, 0) {});
            }
            context = StandaloneGeometryBakingContext.create(textures);
        }

        @Override
        public void close() {
            pixel.close();
        }
    }
}
