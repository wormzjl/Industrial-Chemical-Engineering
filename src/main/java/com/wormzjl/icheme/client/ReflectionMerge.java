package com.wormzjl.icheme.client;

import com.mojang.blaze3d.vertex.MeshData;
import com.wormzjl.icheme.client.model.PipeSurface;
import com.wormzjl.icheme.client.model.ReflectionMesh;
import com.wormzjl.icheme.science.equipment.BoundedCache;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.LongToIntFunction;

/**
 * One square's reflection mesh, packed and ready to upload (batch 2026-12-30-reactor-world-crash). A worker makes it, as
 * a chunk's mesh is made: packing a square of a refinery takes 7 to 90 ms, and on the render thread each square a walking
 * player met was a long frame. It reads only what it is given and the light the chunk meshers read too. It holds native
 * memory: {@link #close} it, uploaded or not.
 */
final class ReflectionMerge implements AutoCloseable {
    /** A structure in a square, as the square's mesh holds it. */
    record Member(BlockPos origin, EquipmentShape shape) {}

    private record Key(EquipmentShape shape, RenderDetail detail) {}

    private record PipeKey(PipeSurface surface, RenderDetail detail) {}

    /**
     * Meshes by shape and detail; equal structures share one. Bounded by vertices (25 bytes each): a merge rebuilds what it
     * misses, up to 70 ms a large shape, and a refinery has over a hundred shapes.
     */
    private static final BoundedCache<Key, ReflectionMesh> MESHES = new BoundedCache<>(512, 2_000_000, ReflectionMesh::vertices);
    /** Common straight runs share a single local mesh. */
    private static final BoundedCache<PipeKey, ReflectionMesh> PIPE_MESHES = new BoundedCache<>(512, 512_000, ReflectionMesh::vertices);

    /** The vertices and indices; null for a square with nothing to draw. */
    final @Nullable MeshData mesh;
    final @Nullable RegionLightSamples sky;
    /** The world box of what is drawn, null with no mesh, and the largest side of a structure or of the box, m. */
    final @Nullable AABB box;
    final double size;
    private final ReflectionVertexBuffer packed;

    private ReflectionMerge(ReflectionVertexBuffer packed, @Nullable MeshData mesh, @Nullable RegionLightSamples sky, @Nullable AABB box, double size) {
        this.packed = packed;
        this.mesh = mesh;
        this.sky = sky;
        this.box = box;
        this.size = size;
    }

    /**
     * The mesh of the square at {@code corner}, offset from it: each vertex's sky light ({@code read}, by packed position) in
     * Color's alpha, head-on sheen and grazing gain in UV0, the highlight's power and strength x 100 in UV2, and the smooth
     * normal in Normal. Equipment bodies sample outside the face. Pipe surfaces, including tagged equipment pipework,
     * interpolate the surrounding sky light. Any thread; {@code read} is called on this one only.
     */
    static ReflectionMerge of(BlockPos corner, List<Member> members, List<PipeReflectionIndex.Cell> pipes, RenderDetail detail, LongToIntFunction read, long tick) {
        var skyLights = new Long2IntOpenHashMap();
        LongToIntFunction sky = pos -> skyLights.computeIfAbsent(pos, read);
        var packed = new ReflectionVertexBuffer();
        try {
            double size = 0;
            for (var member : members) {
                var shape = member.shape();
                append(packed, member.origin(), corner, MESHES.computeIfAbsent(new Key(shape, detail), k -> ReflectionMesh.of(k.shape(), k.detail())), sky, false);
                size = Math.max(size, Math.max(shape.sizeX(), Math.max(shape.sizeY(), shape.sizeZ())));
            }
            for (var cell : pipes)
                for (var surface : cell.sources())
                    append(packed, cell.pos(), corner, PIPE_MESHES.computeIfAbsent(new PipeKey(surface, detail), k -> k.surface().mesh(k.detail())), sky, true);
            if (packed.indexCount() == 0) return new ReflectionMerge(packed, null, null, null, 0);
            var box = packed.bounds().move(corner);
            if (!pipes.isEmpty()) size = Math.max(size, Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())));
            // Pre-merge interior samples are needed too: a new shadow can restore the tiled triangles.
            return new ReflectionMerge(packed, packed.build(), new RegionLightSamples(skyLights, tick, corner.hashCode()), box, size);
        } catch (RuntimeException | Error e) {
            packed.close();
            throw e;
        }
    }

    private static void append(ReflectionVertexBuffer packed, BlockPos origin, BlockPos corner, ReflectionMesh mesh,
                               LongToIntFunction sky, boolean pipeSurface) {
        float dx = origin.getX() - corner.getX(), dy = origin.getY() - corner.getY(), dz = origin.getZ() - corner.getZ();
        float[] positions = mesh.positions(), normals = mesh.normals();
        byte[] finishes = mesh.classes();
        mesh.emit(vertex -> ReflectionSkySamples.vertexAlpha(origin, mesh, vertex, sky, pipeSurface), (vertex, light) -> {
            int j = 3 * vertex;
            packed.add(positions[j] + dx, positions[j + 1] + dy, positions[j + 2] + dz,
                    normals[j], normals[j + 1], normals[j + 2], finishes[vertex], light, mesh.contactLight(vertex));
        });
    }

    /** Forgets the shapes' meshes (logout, a new detail). */
    static void clear() {
        MESHES.clear();
        PIPE_MESHES.clear();
    }

    @Override
    public void close() {
        if (mesh != null) mesh.close();
        packed.close();
    }
}
