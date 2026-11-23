package com.wormzjl.icheme.client.model;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** World-anchored steel tone. The sprite supplies fine grain, while shared surface points sample the same broad tone. */
public final class PipeMillFinish {
    public static final ModelProperty<BlockPos> POSITION = new ModelProperty<>();

    private PipeMillFinish() {}

    public static ModelData at(ModelData data, BlockPos position) {
        return data.derive().with(POSITION, position.immutable()).build();
    }

    public static List<BakedQuad> shade(List<BakedQuad> quads, @Nullable BlockPos origin,
            @Nullable TextureAtlasSprite barePipe, @Nullable TextureAtlasSprite paintedPipe) {
        if (origin == null || (barePipe == null && paintedPipe == null)) return quads;
        ArrayList<BakedQuad> shaded = null;
        for (int i = 0; i < quads.size(); i++) {
            var quad = quads.get(i);
            var toned = toned(quad, origin, barePipe, paintedPipe);
            if (toned == quad) continue;
            if (shaded == null) shaded = new ArrayList<>(quads);
            shaded.set(i, toned);
        }
        return shaded == null ? quads : Collections.unmodifiableList(shaded);
    }

    /** Appends each quad of {@code quads} to {@code out} in order, shaded as {@link #shade} shades it or as it is. */
    public static void shadeInto(List<BakedQuad> quads, @Nullable BlockPos origin,
            @Nullable TextureAtlasSprite barePipe, @Nullable TextureAtlasSprite paintedPipe, List<BakedQuad> out) {
        if (origin == null || (barePipe == null && paintedPipe == null)) {
            out.addAll(quads);
            return;
        }
        for (int i = 0; i < quads.size(); i++) out.add(toned(quads.get(i), origin, barePipe, paintedPipe));
    }

    /** The quad with its vertex colours toned by world position if its sprite is one of the pipe sprites, else the quad itself. */
    private static BakedQuad toned(BakedQuad quad, BlockPos origin,
            @Nullable TextureAtlasSprite barePipe, @Nullable TextureAtlasSprite paintedPipe) {
        var sprite = quad.getSprite();
        if (sprite == null || (sprite != barePipe && sprite != paintedPipe)) return quad;
        int[] vertices = quad.getVertices().clone();
        for (int v = 0; v < vertices.length; v += IQuadTransformer.STRIDE) {
            int p = v + IQuadTransformer.POSITION;
            double x = Float.intBitsToFloat(vertices[p]);
            double y = Float.intBitsToFloat(vertices[p + 1]);
            double z = Float.intBitsToFloat(vertices[p + 2]);
            int c = v + IQuadTransformer.COLOR;
            vertices[c] = colour(vertices[c], origin.getX() + x, origin.getY() + y, origin.getZ() + z, sprite == paintedPipe);
        }
        return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), sprite, quad.isShade(), quad.hasAmbientOcclusion());
    }

    /** Scale packed RGB equally; vertex alpha and the separate block tint are preserved. */
    public static int colour(int packed, double x, double y, double z, boolean painted) {
        double tone = 10 * field(x * .9, y * .9, z * .9, 13) + 8 * field(x * 4, y * 4, z * 4, 83);
        double scale = 1 + tone * (painted ? .002 : 1.0 / 128);
        int r = channel((packed >>> 16) & 255, scale);
        int g = channel((packed >>> 8) & 255, scale);
        int b = channel(packed & 255, scale);
        return (packed & 0xff000000) | (r << 16) | (g << 8) | b;
    }

    private static int channel(int value, double scale) {
        return Math.min(255, (int) Math.round(value * scale));
    }

    /** Smooth interpolation between deterministic lattice values, including across negative block coordinates. */
    private static double field(double x, double y, double z, int seed) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        double u = smooth(x - ix), v = smooth(y - iy), w = smooth(z - iz);
        int layer = seed + 12347 * iz;
        return lerp(plane(ix, iy, layer, u, v), plane(ix, iy, layer + 12347, u, v), w);
    }

    private static double plane(int x, int y, int layer, double u, double v) {
        double low = lerp(lattice(x, y, layer), lattice(x + 1, y, layer), u);
        double high = lerp(lattice(x, y + 1, layer), lattice(x + 1, y + 1, layer), u);
        return lerp(low, high, v);
    }

    private static double lattice(int x, int y, int seed) {
        long n = 0x7feb352dL * x + 0x846ca68bL * y + 7919L * seed;
        n ^= n >>> 16;
        n *= 0x45d9f3bL;
        n ^= n >>> 16;
        return (n & 65535) / 32767.5 - 1;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }
}
