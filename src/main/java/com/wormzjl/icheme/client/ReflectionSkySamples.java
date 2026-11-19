package com.wormzjl.icheme.client;

import com.wormzjl.icheme.client.model.ReflectionMesh;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.core.BlockPos;

import java.util.function.LongToIntFunction;

/** The world light samples used to choose and shade one region's reflection triangles. */
final class ReflectionSkySamples {
    static final int PERIOD = 20;
    private static final int ALPHA_PER_LEVEL = 255 / 15;

    private final long[] positions;
    private final byte[] levels;
    private long lastTick;
    private int remainder;
    private int next;

    static int vertexAlpha(BlockPos origin, ReflectionMesh mesh, int vertex, LongToIntFunction skyAt, boolean pipelineCell) {
        var positions = mesh.positions();
        int offset = 3 * vertex;
        if (pipelineCell || mesh.pipework(vertex)) {
            return pipeAlpha(origin, positions[offset], positions[offset + 1], positions[offset + 2], skyAt);
        }
        return exteriorAlpha(origin, positions, mesh.normals(), offset, skyAt);
    }

    /** Sample outside an opaque equipment body, which may fill the block behind the face. */
    private static int exteriorAlpha(BlockPos origin, float[] positions, float[] normals, int offset, LongToIntFunction skyAt) {
        int x = origin.getX() + (int) Math.floor(positions[offset] + .5 * normals[offset]);
        int y = origin.getY() + (int) Math.floor(positions[offset + 1] + .5 * normals[offset + 1]);
        int z = origin.getZ() + (int) Math.floor(positions[offset + 2] + .5 * normals[offset + 2]);
        return ALPHA_PER_LEVEL * skyAt.applyAsInt(BlockPos.asLong(x, y, z));
    }

    /**
     * Interpolate the sky field between block centres at the pipe surface. A half-block probe along a curved normal
     * can jump into solid ground and assign a different light to the texture cuts of otherwise identical pipe facets.
     */
    static int pipeAlpha(BlockPos origin, float x, float y, float z, LongToIntFunction skyAt) {
        double px = x - .5, py = y - .5, pz = z - .5;
        int ix = (int) Math.floor(px), iy = (int) Math.floor(py), iz = (int) Math.floor(pz);
        double fx = px - ix, fy = py - iy, fz = pz - iz;
        int lowX = origin.getX() + ix, lowY = origin.getY() + iy, lowZ = origin.getZ() + iz;
        int countX = fx == 0 ? 1 : 2, countY = fy == 0 ? 1 : 2, countZ = fz == 0 ? 1 : 2;
        double sky = 0;
        for (int dx = 0; dx < countX; dx++) {
            double wx = dx == 0 ? 1 - fx : fx;
            for (int dy = 0; dy < countY; dy++) {
                double wxy = wx * (dy == 0 ? 1 - fy : fy);
                for (int dz = 0; dz < countZ; dz++) {
                    double weight = wxy * (dz == 0 ? 1 - fz : fz);
                    sky += weight * skyAt.applyAsInt(BlockPos.asLong(lowX + dx, lowY + dy, lowZ + dz));
                }
            }
        }
        return (int) Math.round(ALPHA_PER_LEVEL * sky);
    }

    ReflectionSkySamples(Long2IntMap samples, long tick, int phase) {
        positions = samples.keySet().toLongArray();
        levels = new byte[positions.length];
        for (int i = 0; i < positions.length; i++) levels[i] = (byte) samples.get(positions[i]);
        lastTick = tick;
        remainder = Math.floorMod(phase, PERIOD);
    }

    /** Check each sampled block once per period, spreading small regions across different ticks. */
    boolean changed(long tick, LongToIntFunction skyAt) {
        if (tick == lastTick) return false;
        long elapsed = tick < lastTick ? PERIOD : Math.min(PERIOD, tick - lastTick);
        lastTick = tick;
        long budget = remainder + elapsed * positions.length;
        int checks = (int) (budget / PERIOD);
        remainder = (int) (budget % PERIOD);
        for (int i = 0; i < checks; i++) {
            int index = next;
            if (++next == positions.length) next = 0;
            if (skyAt.applyAsInt(positions[index]) != levels[index]) return true;
        }
        return false;
    }
}
