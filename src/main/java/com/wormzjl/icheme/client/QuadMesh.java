package com.wormzjl.icheme.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wormzjl.icheme.science.equipment.Mesh;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Polygons as the quads a renderer writes each frame, cut once (batch 2026-12-23-codebase-optimization): a fan of quads, as
 * the chunk model bakes it, a last single triangle repeating its final vertex. Written camera-relative, so the entity
 * shaders' fog holds. Render thread only: the transforms go into shared vectors ({@code addVertex(pose, …)} and
 * {@code setNormal(pose, …)} make the same transforms, with a new vector a vertex).
 */
final class QuadMesh {
    private static final Vector3f POSITION = new Vector3f(), NORMAL = new Vector3f();
    /** Twelve floats a quad each, by vertex; one RGB colour a quad. */
    private final float[] positions, normals;
    private final int[] colours;

    private QuadMesh(int quads) {
        positions = new float[12 * quads];
        normals = new float[12 * quads];
        colours = new int[quads];
    }

    static QuadMesh of(List<Mesh.Polygon> polygons, ToIntFunction<Mesh.Polygon> colour) {
        int quads = 0;
        for (var polygon : polygons) quads += Math.max(0, (polygon.size() - 1) / 2);
        var mesh = new QuadMesh(quads);
        int quad = 0;
        for (var polygon : polygons) {
            var p = polygon.positions();
            var n = polygon.normals();
            for (int first = 1; first + 1 < polygon.size(); first += 2, quad++) {
                mesh.colours[quad] = colour.applyAsInt(polygon);
                for (int k = 0; k < 4; k++) {
                    int corner = k == 0 ? 0 : Math.min(first + k - 1, polygon.size() - 1), at = 12 * quad + 3 * k;
                    for (int a = 0; a < 3; a++) {
                        mesh.positions[at + a] = (float) p[3 * corner + a];
                        mesh.normals[at + a] = (float) n[3 * corner + a];
                    }
                }
            }
        }
        return mesh;
    }

    /**
     * Writes the quads at {@code pose} in {@code tint} (0: each quad's own colour) at {@code alpha}, one texture point and one light for all;
     * each vertex in one call, which a buffer of the entity format writes straight to memory.
     */
    void write(PoseStack.Pose pose, VertexConsumer consumer, int tint, int alpha, float u, float v, int light) {
        for (int quad = 0; quad < colours.length; quad++) {
            int colour = alpha << 24 | (tint != 0 ? tint : colours[quad]) & 0xffffff;
            for (int at = 12 * quad, end = at + 12; at < end; at += 3) {
                var p = pose.pose().transformPosition(positions[at], positions[at + 1], positions[at + 2], POSITION);
                var n = pose.transformNormal(normals[at], normals[at + 1], normals[at + 2], NORMAL);
                consumer.addVertex(p.x, p.y, p.z, colour, u, v, OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
            }
        }
    }
}
