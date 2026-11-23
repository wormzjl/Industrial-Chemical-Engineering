package com.wormzjl.icheme.client.model;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PipeMillFinishTest {
    @Test
    void adjacentCellsShareTheirRimToneAcrossNegativeAndDistantChunkBorders() {
        for (int border : new int[]{-29_000_000, -32, 0, 32, 29_000_000}) {
            int fromLeft = PipeMillFinish.colour(0x80706050, (border - 1) + 1.0, 13.25, -2.5, false);
            int fromRight = PipeMillFinish.colour(0x80706050, border + 0.0, 13.25, -2.5, false);
            assertEquals(fromLeft, fromRight);
            assertEquals(0x80, fromLeft >>> 24);
            assertEquals(fromLeft, PipeMillFinish.colour(0x80706050, border + 1e-9, 13.25, -2.5, false));
        }
    }

    @Test
    void successivePipeBlocksAndParallelLanesHaveTheirOwnToneAndPaintGrainIsQuieter() {
        int base = 0xff808080;
        var tones = new HashSet<Integer>();
        int differingLanes = 0, bareRange = 0, paintRange = 0;
        for (int x = -16; x < 16; x++) {
            int bare = PipeMillFinish.colour(base, x + .5, 8.25, 1.5, false);
            int painted = PipeMillFinish.colour(base, x + .5, 8.25, 1.5, true);
            int nextLane = PipeMillFinish.colour(base, x + .5, 8.25, 1.875, false);
            tones.add(bare);
            if (bare != nextLane) differingLanes++;
            bareRange = Math.max(bareRange, Math.abs((bare & 255) - 128));
            paintRange = Math.max(paintRange, Math.abs((painted & 255) - 128));
        }
        assertTrue(tones.size() >= 8);
        assertTrue(differingLanes >= 16);
        assertTrue(bareRange <= 18 && paintRange < bareRange / 2);
    }

    @Test
    void shadeIntoAppendsWhatShadeReturns() {
        var atlas = ResourceLocation.fromNamespaceAndPath("icheme", "test_atlas");
        var pixel = new SpriteContents(atlas, new FrameSize(1, 1), new NativeImage(1, 1, false), ResourceMetadata.EMPTY);
        try {
            var bare = new TextureAtlasSprite(atlas, pixel, 1, 1, 0, 0) {};
            var painted = new TextureAtlasSprite(atlas, pixel, 1, 1, 0, 0) {};
            var other = new TextureAtlasSprite(atlas, pixel, 1, 1, 0, 0) {};
            var quads = List.of(quad(other, -1, Direction.UP, 0f), quad(bare, 0, Direction.NORTH, .25f),
                    quad(painted, 2, Direction.EAST, .5f), quad(other, 1, Direction.DOWN, .75f), quad(bare, -1, Direction.SOUTH, 1f));
            for (var origin : new BlockPos[]{new BlockPos(9, 79, -17), null}) {
                var shaded = PipeMillFinish.shade(quads, origin, bare, painted);
                var out = new ArrayList<BakedQuad>();
                out.add(quads.get(0));
                PipeMillFinish.shadeInto(quads, origin, bare, painted, out);
                assertEquals(shaded.size() + 1, out.size());
                for (int i = 0; i < shaded.size(); i++) {
                    var expected = shaded.get(i);
                    var actual = out.get(i + 1);
                    assertArrayEquals(expected.getVertices(), actual.getVertices());
                    assertSame(expected.getSprite(), actual.getSprite());
                    assertEquals(expected.getTintIndex(), actual.getTintIndex());
                    assertEquals(expected.getDirection(), actual.getDirection());
                    assertEquals(expected.isShade(), actual.isShade());
                }
                if (origin == null) {
                    assertSame(quads, shaded);
                } else {
                    assertNotSame(quads.get(1), out.get(2));
                    assertSame(quads.get(0), out.get(1));
                    assertSame(quads.get(3), out.get(4));
                }
            }
        } finally {
            pixel.close();
        }
    }

    /** A square quad at height {@code y} with a grey vertex colour. */
    private static BakedQuad quad(TextureAtlasSprite sprite, int tint, Direction direction, float y) {
        int[] vertices = new int[4 * IQuadTransformer.STRIDE];
        float[][] corners = {{0, y, 0}, {0, y, 1}, {1, y, 1}, {1, y, 0}};
        for (int v = 0; v < 4; v++) {
            int base = v * IQuadTransformer.STRIDE;
            for (int axis = 0; axis < 3; axis++) vertices[base + IQuadTransformer.POSITION + axis] = Float.floatToRawIntBits(corners[v][axis] + .3f * v);
            vertices[base + IQuadTransformer.COLOR] = 0xff808080;
        }
        return new BakedQuad(vertices, tint, direction, sprite, true, false);
    }
}
