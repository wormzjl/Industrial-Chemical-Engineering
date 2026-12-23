package com.wormzjl.icheme.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wormzjl.icheme.science.equipment.Mesh;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The cut quads against the fan of each polygon written vertex by vertex (batch 2026-12-23-codebase-optimization). */
class QuadMeshTest {
    /** Every call in order, floats as their bits. */
    private static final class Recorder implements VertexConsumer {
        final List<List<Object>> calls = new ArrayList<>();

        private VertexConsumer add(Object... call) {
            calls.add(List.of(call));
            return this;
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) { return add("vertex", x, y, z); }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return add("colour", r, g, b, a); }
        @Override public VertexConsumer setUv(float u, float v) { return add("uv", u, v); }
        @Override public VertexConsumer setUv1(int u, int v) { return add("overlay", u, v); }
        @Override public VertexConsumer setUv2(int u, int v) { return add("light", u, v); }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return add("normal", x, y, z); }
    }

    private static Mesh.Polygon polygon(int corners, Mesh.Material material) {
        double[] positions = new double[3 * corners], normals = new double[3 * corners];
        for (int i = 0; i < corners; i++) {
            double angle = 2 * Math.PI * i / corners;
            positions[3 * i] = .3 * Math.cos(angle);
            positions[3 * i + 1] = .3 * Math.sin(angle);
            positions[3 * i + 2] = .1 * corners;
            normals[3 * i] = .6 * Math.cos(angle);
            normals[3 * i + 1] = .6 * Math.sin(angle);
            normals[3 * i + 2] = .8;
        }
        return new Mesh.Polygon(positions, new double[2 * corners], normals, material);
    }

    @Test
    void theQuadsAreTheFansOfTheirPolygons() {
        var polygons = new ArrayList<Mesh.Polygon>();
        for (int corners = 3; corners <= 8; corners++) polygons.add(polygon(corners, corners % 2 == 0 ? Mesh.Material.FLANGE : Mesh.Material.BOLT));
        var stack = new PoseStack();
        stack.translate(12.3, -4.5, 6.7);
        stack.mulPose(Axis.YP.rotationDegrees(33));
        var pose = stack.last();
        int light = 0xF000A0;
        for (int tint : new int[]{0, 0x3F7F5B}) {
            var fan = new Recorder();
            for (var q : polygons) {
                int c = tint != 0 ? tint : colour(q);
                var p = q.positions();
                var n = q.normals();
                for (int first = 1; first + 1 < q.size(); first += 2)
                    for (int k : new int[]{0, first, first + 1, Math.min(first + 2, q.size() - 1)})
                        fan.addVertex(pose, (float) p[3 * k], (float) p[3 * k + 1], (float) p[3 * k + 2])
                                .setColor(c >> 16 & 255, c >> 8 & 255, c & 255, 200).setUv(.25f, .5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                                .setNormal(pose, (float) n[3 * k], (float) n[3 * k + 1], (float) n[3 * k + 2]);
            }
            var quads = new Recorder();
            QuadMesh.of(polygons, QuadMeshTest::colour).write(pose, quads, tint, 200, .25f, .5f, light);
            assertEquals(fan.calls, quads.calls);
        }
    }

    private static int colour(Mesh.Polygon polygon) {
        return polygon.material() == Mesh.Material.FLANGE ? 0x747a7d : 0x555b60;
    }
}
