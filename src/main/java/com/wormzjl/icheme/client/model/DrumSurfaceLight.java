package com.wormzjl.icheme.client.model;

import net.minecraft.core.BlockPos;

import java.util.function.LongToIntFunction;

/** Continuous light for the skin of a horizontal drum, in the game's packed lightmap format. */
public final class DrumSurfaceLight {
    private DrumSurfaceLight() {}

    /**
     * Keep the containing cell's sky and block light at its centre. At a face, edge or corner, use the brighter light
     * in each channel from all the cells sharing it. Trilinear interpolation between these samples joins adjacent cells
     * while retaining the core of a real shadow. Every sample also bounds the containing cell's light from below, as
     * terrain renderers merge the baked and flat-light samples by taking the brighter of the two.
     */
    public static int sample(BlockPos origin, double x, double y, double z, LongToIntFunction lightAt) {
        int cellX = (int) Math.floor(x), cellY = (int) Math.floor(y), cellZ = (int) Math.floor(z);
        double dx = x - cellX - .5, dy = y - cellY - .5, dz = z - cellZ - .5;
        int cx = origin.getX() + cellX, cy = origin.getY() + cellY, cz = origin.getZ() + cellZ;
        int nx = cx + (dx < 0 ? -1 : 1), ny = cy + (dy < 0 ? -1 : 1), nz = cz + (dz < 0 ? -1 : 1);
        double wx = 2 * Math.abs(dx), wy = 2 * Math.abs(dy), wz = 2 * Math.abs(dz);

        int centre = lightAt.applyAsInt(BlockPos.asLong(cx, cy, cz));
        int faceX = wx == 0 ? centre : brighter(centre, lightAt.applyAsInt(BlockPos.asLong(nx, cy, cz)));
        int faceY = wy == 0 ? centre : brighter(centre, lightAt.applyAsInt(BlockPos.asLong(cx, ny, cz)));
        int faceZ = wz == 0 ? centre : brighter(centre, lightAt.applyAsInt(BlockPos.asLong(cx, cy, nz)));
        int edgeXY = wx == 0 || wy == 0 ? brighter(faceX, faceY)
                : brighter(brighter(faceX, faceY), lightAt.applyAsInt(BlockPos.asLong(nx, ny, cz)));
        int edgeXZ = wx == 0 || wz == 0 ? brighter(faceX, faceZ)
                : brighter(brighter(faceX, faceZ), lightAt.applyAsInt(BlockPos.asLong(nx, cy, nz)));
        int edgeYZ = wy == 0 || wz == 0 ? brighter(faceY, faceZ)
                : brighter(brighter(faceY, faceZ), lightAt.applyAsInt(BlockPos.asLong(cx, ny, nz)));
        int edgeMax = brighter(edgeXY, brighter(edgeXZ, edgeYZ));
        int corner = wx == 0 || wy == 0 || wz == 0 ? edgeMax
                : brighter(edgeMax, lightAt.applyAsInt(BlockPos.asLong(nx, ny, nz)));

        double sky = blend(centre >>> 16, faceX >>> 16, faceY >>> 16, edgeXY >>> 16,
                faceZ >>> 16, edgeXZ >>> 16, edgeYZ >>> 16, corner >>> 16, wx, wy, wz);
        double block = blend(centre & 0xffff, faceX & 0xffff, faceY & 0xffff, edgeXY & 0xffff,
                faceZ & 0xffff, edgeXZ & 0xffff, edgeYZ & 0xffff, corner & 0xffff, wx, wy, wz);
        return (int) Math.round(sky) << 16 | (int) Math.round(block);
    }

    private static int brighter(int a, int b) {
        return Math.max(a >>> 16, b >>> 16) << 16 | Math.max(a & 0xffff, b & 0xffff);
    }

    private static double blend(int low, int x, int y, int xy, int z, int xz, int yz, int xyz,
            double wx, double wy, double wz) {
        double lower = lerp(lerp(low, x, wx), lerp(y, xy, wx), wy);
        double upper = lerp(lerp(z, xz, wx), lerp(yz, xyz, wx), wy);
        return lerp(lower, upper, wz);
    }

    private static double lerp(double a, double b, double weight) {
        return a + (b - a) * weight;
    }
}
