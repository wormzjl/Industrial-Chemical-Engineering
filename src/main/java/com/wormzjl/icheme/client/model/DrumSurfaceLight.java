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

    /**
     * The light a surface with normal (nx, ny, nz) in cell (cx, cy, cz) takes from the cells it faces (batch
     * 2026-12-01-equipment-visual-refinements; owner, 2026-12-01: "Weird shadow on desalter where there's a block above"):
     * the face neighbours on the normal's side, each weighted by the normal's component squared, and never below the cell's
     * own light. A block over a shell leaves the whole column under it at sky light 14 (15 less one from the side); flat
     * light drew every facet in that column at 14, a band down the shell's side. A side facet faces the open column beside
     * it and takes its 15; a facet facing the block keeps the column's. An opaque neighbour (light 0) adds nothing, so a
     * surface on the ground keeps its cell's light. Where no face neighbour is brighter than the cell, this is the cell's
     * light, which the flat pass already gives.
     */
    public static int facing(int cx, int cy, int cz, double nx, double ny, double nz, LongToIntFunction lightAt) {
        int own = lightAt.applyAsInt(BlockPos.asLong(cx, cy, cz));
        double total = nx * nx + ny * ny + nz * nz;
        if (total < 1e-9) return own;
        int x = lightAt.applyAsInt(BlockPos.asLong(cx + (nx < 0 ? -1 : 1), cy, cz));
        int y = lightAt.applyAsInt(BlockPos.asLong(cx, cy + (ny < 0 ? -1 : 1), cz));
        int z = lightAt.applyAsInt(BlockPos.asLong(cx, cy, cz + (nz < 0 ? -1 : 1)));
        double sky = (nx * nx * (x >>> 16) + ny * ny * (y >>> 16) + nz * nz * (z >>> 16)) / total;
        double block = (nx * nx * (x & 0xffff) + ny * ny * (y & 0xffff) + nz * nz * (z & 0xffff)) / total;
        return Math.max(own >>> 16, (int) Math.round(sky)) << 16 | Math.max(own & 0xffff, (int) Math.round(block));
    }

    /** Whether a face neighbour of (cx, cy, cz) is brighter than the cell in either channel: only then can {@link #facing} exceed the cell's light. */
    public static boolean brighterNeighbour(int cx, int cy, int cz, LongToIntFunction lightAt) {
        int own = lightAt.applyAsInt(BlockPos.asLong(cx, cy, cz));
        for (var d : net.minecraft.core.Direction.values()) {
            int n = lightAt.applyAsInt(BlockPos.asLong(cx + d.getStepX(), cy + d.getStepY(), cz + d.getStepZ()));
            if ((n >>> 16) > (own >>> 16) || (n & 0xffff) > (own & 0xffff)) return true;
        }
        return false;
    }

    /**
     * A drum skin's light at a vertex with normal (nx, ny, nz): the trilinear {@link #sample} at its position of each
     * cell's light brightened by what that cell faces ({@link #facing}). Every cell sharing the vertex reads the same
     * cells, so a shared vertex keeps one light (taking the boost from the baking cell alone split it, 208 against 219,
     * DrumSurfaceLightTest); facing never darkens a cell, so this is never below {@link #sample}.
     */
    public static int skin(BlockPos origin, double x, double y, double z, double nx, double ny, double nz, LongToIntFunction lightAt) {
        return sample(origin, x, y, z, pos -> facing(BlockPos.getX(pos), BlockPos.getY(pos), BlockPos.getZ(pos), nx, ny, nz, lightAt));
    }

    /** Cells read per axis around a shell cell: {@link #skin} samples a vertex's cell and its neighbour (±1), and {@link #facing} adds one more. */
    static final int REACH = 2;

    /**
     * {@code lightAt} memoised for the cells within {@link #REACH} of {@code centre} on every axis; a cell farther out is
     * read directly. Each axis is checked on its own, so no offset can alias another cell's slot.
     */
    public static LongToIntFunction cached(BlockPos centre, LongToIntFunction lightAt) {
        int side = 2 * REACH + 1;
        var samples = new int[side * side * side];
        java.util.Arrays.fill(samples, -1);
        int ox = centre.getX(), oy = centre.getY(), oz = centre.getZ();
        return packed -> {
            int dx = BlockPos.getX(packed) - ox, dy = BlockPos.getY(packed) - oy, dz = BlockPos.getZ(packed) - oz;
            if (Math.abs(dx) > REACH || Math.abs(dy) > REACH || Math.abs(dz) > REACH) return lightAt.applyAsInt(packed);
            int index = ((dx + REACH) * side + dy + REACH) * side + dz + REACH;
            if (samples[index] == -1) samples[index] = lightAt.applyAsInt(packed);
            return samples[index];
        };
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
