package com.wormzjl.icheme.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.wormzjl.icheme.client.model.ReflectionClass;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Objects;

/** Packs one region on a rebuild. Vertices share an index only when their shader inputs match. */
final class ReflectionVertexBuffer implements AutoCloseable {
    private static final VertexFormat FORMAT = DefaultVertexFormat.BLOCK;
    private static final ReflectionClass[] CLASSES = ReflectionClass.values();

    private record Vertex(int x, int y, int z, int normal, byte finish, int color) {}

    private final ByteBufferBuilder bytes = new ByteBufferBuilder(64 * 1024);
    private final BufferBuilder vertices = new BufferBuilder(bytes, VertexFormat.Mode.TRIANGLES, FORMAT);
    private final Object2IntOpenHashMap<Vertex> seen = new Object2IntOpenHashMap<>();
    private final IntArrayList indices = new IntArrayList();
    private float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
    private float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;

    ReflectionVertexBuffer() {
        seen.defaultReturnValue(-1);
    }

    /** Sky light uses alpha, contact light red and environment blur green. */
    void add(float x, float y, float z, float nx, float ny, float nz, byte surface, int skyAlpha, int contactLight) {
        var material = CLASSES[surface];
        int color = (skyAlpha << 24) | (contactLight << 16) | (material.environmentBlur() << 8) | 0xFF;
        var key = new Vertex(Float.floatToRawIntBits(x), Float.floatToRawIntBits(y), Float.floatToRawIntBits(z),
                normalByte(nx) | (normalByte(ny) << 8) | (normalByte(nz) << 16), surface, color);
        int index = seen.size();
        int existing = seen.putIfAbsent(key, index);
        if (existing < 0) {
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
            int uv2 = (int) material.exponent | ((int) Math.round(material.strength * 100) << 16);
            vertices.addVertex(x, y, z, color, (float) material.sheen, (float) material.grazingGain, 0, uv2, nx, ny, nz);
        } else {
            index = existing;
        }
        indices.add(index);
    }

    /** BufferBuilder's normal conversion, before OpenGL interprets the bytes as signed normalized values. */
    private static int normalByte(float value) {
        return (int) (Mth.clamp(value, -1.0f, 1.0f) * 127.0f) & 0xFF;
    }

    int vertexCount() {
        return seen.size();
    }

    /** Culling bounds in region-local coordinates, including fittings that overhang their cells. */
    AABB bounds() {
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    int indexCount() {
        return indices.size();
    }

    /** Called once after add. The returned mesh owns both views until upload closes them. */
    MeshData build() {
        // The bulk BLOCK writer fills every attribute in addVertex. Finalize its storage directly so the draw state can
        // use the triangle index count instead of BufferBuilder's sequential count.
        var vertexData = Objects.requireNonNull(bytes.build());
        var type = VertexFormat.IndexType.least(vertexCount());
        long address = bytes.reserve(indexCount() * type.bytes);
        if (type == VertexFormat.IndexType.SHORT) {
            for (int i = 0; i < indexCount(); i++, address += Short.BYTES)
                MemoryUtil.memPutShort(address, (short) indices.getInt(i));
        } else {
            for (int i = 0; i < indexCount(); i++, address += Integer.BYTES)
                MemoryUtil.memPutInt(address, indices.getInt(i));
        }
        var indexData = Objects.requireNonNull(bytes.build());
        return new IndexedMeshData(vertexData, indexData,
                new MeshData.DrawState(FORMAT, vertexCount(), indexCount(), VertexFormat.Mode.TRIANGLES, type));
    }

    private static final class IndexedMeshData extends MeshData {
        private final ByteBufferBuilder.Result indices;

        IndexedMeshData(ByteBufferBuilder.Result vertices, ByteBufferBuilder.Result indices, DrawState draw) {
            super(vertices, draw);
            this.indices = indices;
        }

        @Override
        public ByteBuffer indexBuffer() {
            return indices.byteBuffer();
        }

        @Override
        public void close() {
            super.close();
            indices.close();
        }
    }

    @Override
    public void close() {
        bytes.close();
    }
}
