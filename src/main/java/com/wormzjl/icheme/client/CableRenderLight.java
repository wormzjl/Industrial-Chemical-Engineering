package com.wormzjl.icheme.client;

import com.wormzjl.icheme.client.model.DrumSurfaceLight;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.IQuadTransformer;

import java.util.function.LongToIntFunction;

final class CableRenderLight {
    private CableRenderLight() {}

    /** Long leads cross several light cells. Sample the same world position at adjoining quad edges. */
    static void sampleQuad(BlockPos cell, Vec3 offset, int[] vertices, LongToIntFunction light, int[] lightmap) {
        for (int i = 0; i < lightmap.length; i++) {
            int p = i * IQuadTransformer.STRIDE + IQuadTransformer.POSITION;
            lightmap[i] = DrumSurfaceLight.sample(cell,
                    offset.x + Float.intBitsToFloat(vertices[p]),
                    offset.y + Float.intBitsToFloat(vertices[p + 1]),
                    offset.z + Float.intBitsToFloat(vertices[p + 2]), light);
        }
    }
}
