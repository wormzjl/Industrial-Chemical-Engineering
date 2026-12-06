package com.wormzjl.icheme.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.wormzjl.icheme.client.model.ReflectionClass;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReflectionVertexBufferTest {
    private record Corner(float x, float nx, ReflectionClass material, int skyAlpha, int contactLight) {}

    @Test
    void cullingBoundsIncludeFittingsPastTheRegionEdge() {
        try (var indexed = new ReflectionVertexBuffer()) {
            byte steel = (byte) ReflectionClass.STEEL.ordinal();
            indexed.add(-.25f, 10, 2, -1, 0, 0, steel, 255, 255);
            indexed.add(32.125f, 10, 2, 1, 0, 0, steel, 255, 255);
            indexed.add(8, 11, 4, 0, 1, 0, steel, 255, 255);
            var world = indexed.bounds().move(-32, 0, 64);
            assertEquals(-32.25, world.minX);
            assertEquals(.125, world.maxX);
            assertEquals(10, world.minY);
            assertEquals(11, world.maxY);
            assertEquals(66, world.minZ);
            assertEquals(68, world.maxZ);
        }
    }

    @Test
    void indicesExpandToTheOriginalTriangleOrderAndShaderInputs() {
        var a = new Corner(1, -.2f, ReflectionClass.PAINT, 255, 255);
        var b = new Corner(2, -.2f, ReflectionClass.PAINT, 255, 255);
        var c = new Corner(3, -.2f, ReflectionClass.PAINT, 255, 255);
        var samePackedNormal = new Corner(1, -.2001f, ReflectionClass.PAINT, 255, 255);
        var differentPackedNormal = new Corner(1, -.22f, ReflectionClass.PAINT, 255, 255);
        var differentSky = new Corner(1, -.2f, ReflectionClass.PAINT, 181, 255);
        var differentMaterial = new Corner(1, -.2f, ReflectionClass.STEEL, 255, 255);
        var differentContact = new Corner(1, -.2f, ReflectionClass.PAINT, 255, 179);
        var corners = List.of(a, b, c, samePackedNormal, c, b, differentPackedNormal, differentSky, differentMaterial,
                differentContact, b, c);
        var expectedIndices = new int[]{0, 1, 2, 0, 2, 1, 3, 4, 5, 6, 1, 2};

        try (var indexed = new ReflectionVertexBuffer(); var sequentialBytes = new ByteBufferBuilder(1024)) {
            var format = DefaultVertexFormat.BLOCK;
            var sequential = new BufferBuilder(sequentialBytes, VertexFormat.Mode.TRIANGLES, format);
            for (var v : corners) {
                var type = v.material();
                indexed.add(v.x(), -2, 16, v.nx(), .5f, 1, (byte) type.ordinal(), v.skyAlpha(), v.contactLight());
                sequential.addVertex(v.x(), -2, 16)
                        .setColor(v.contactLight(), type.environmentBlur(), 255, v.skyAlpha())
                        .setUv((float) type.sheen, (float) type.grazingGain)
                        .setUv2((int) type.exponent, (int) Math.round(type.strength * 100))
                        .setNormal(v.nx(), .5f, 1);
            }
            try (var actual = indexed.build(); var expected = sequential.buildOrThrow()) {
                assertEquals(VertexFormat.Mode.TRIANGLES, actual.drawState().mode());
                assertEquals(VertexFormat.IndexType.SHORT, actual.drawState().indexType());
                assertEquals(7, actual.drawState().vertexCount());
                assertEquals(corners.size(), actual.drawState().indexCount());
                var actualIndices = actual.indexBuffer();
                var actualVertices = actual.vertexBuffer();
                var expectedVertices = expected.vertexBuffer();
                int stride = format.getVertexSize();
                for (int i = 0; i < corners.size(); i++) {
                    int index = Short.toUnsignedInt(actualIndices.getShort());
                    assertEquals(expectedIndices[i], index);
                    for (var element : format.getElements()) {
                        int offset = format.getOffset(element);
                        for (int j = offset; j < offset + element.byteSize(); j++)
                            assertEquals(expectedVertices.get(i * stride + j), actualVertices.get(index * stride + j));
                    }
                }
            }
        }
    }

    @Test
    void largeRegionUsesIntIndicesWithoutTruncation() {
        try (var indexed = new ReflectionVertexBuffer()) {
            byte paint = (byte) ReflectionClass.PAINT.ordinal();
            for (int i = 0; i < 65_538; i++)
                indexed.add(i, 0, 0, 0, 1, 0, paint, 255, 255);
            try (var actual = indexed.build()) {
                assertEquals(VertexFormat.IndexType.INT, actual.drawState().indexType());
                assertEquals(65_537, actual.indexBuffer().getInt(65_537 * Integer.BYTES));
            }
        }
    }
}
