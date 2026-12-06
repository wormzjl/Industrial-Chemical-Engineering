package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;

/**
 * Per-shape reflection geometry. Positions, normals and finish classes retain the textured body's triangle order.
 * Planar, flat-shaded faces also retain their original boundary so a region can omit tile edges in uniform skylight.
 * Curved or mixed-light faces use the original triangles.
 */
public final class ReflectionMesh {
    private final float[] positions, normals;
    private final byte[] classes;
    private final @Nullable byte[] contactLoss;
    private final @Nullable BitSet pipework, drumSkin;
    private final List<FlatFace> flatFaces;

    private record FlatFace(int first, int end, int[] corners) {}
    private record Boundary(int first, int end, List<double[]> corners) {}

    public ReflectionMesh(float[] positions, float[] normals, byte[] classes) {
        this(positions, normals, classes, null, null, null, List.of());
    }

    private ReflectionMesh(float[] positions, float[] normals, byte[] classes, @Nullable BitSet pipework,
            @Nullable BitSet drumSkin, @Nullable byte[] contactLoss, List<FlatFace> flatFaces) {
        this.positions = positions;
        this.normals = normals;
        this.classes = classes;
        this.pipework = pipework;
        this.drumSkin = drumSkin;
        this.contactLoss = contactLoss;
        this.flatFaces = flatFaces;
    }

    public float[] positions() { return positions; }
    public float[] normals() { return normals; }
    public byte[] classes() { return classes; }

    /** Whether the source polygon was tagged as pipework, including within a whole-equipment mesh. */
    public boolean pipework(int vertex) { return pipework != null && pipework.get(vertex); }

    /** The shell and heads of a horizontal drum share the solid body's sampled light. */
    public boolean drumSkin(int vertex) { return drumSkin != null && drumSkin.get(vertex); }

    /** Light that remains after local contact shading, as a normalized colour byte. */
    public int contactLight(int vertex) { return contactLoss == null ? 255 : 255 - Byte.toUnsignedInt(contactLoss[vertex]); }

    /** The painted shell, its formed head and a boot drawn from the same materials. */
    public static boolean isDrumSkinMaterial(Mesh.Material material) {
        return material == Mesh.Material.SHELL || material == Mesh.Material.HEAD;
    }

    public static final ReflectionMesh EMPTY = new ReflectionMesh(new float[0], new float[0], new byte[0]);
    /** The side of the square whose structures' meshes merge into one draw, blocks (as {@code EquipmentBodyRenderer}'s). */
    public static final int REGION = 32;

    /** The square a structure with its origin at block (x, z) merges into. */
    public static long region(int x, int z) {
        return (long) Math.floorDiv(x, REGION) << 32 ^ Math.floorDiv(z, REGION) & 0xffffffffL;
    }

    public int vertices() {
        return classes.length;
    }

    public int triangles() {
        return classes.length / 3;
    }

    /** The mesh of {@code shape} at {@code detail}. */
    public static ReflectionMesh of(EquipmentShape shape, RenderDetail detail) {
        var builder = new Builder(ReflectionClass::of, shape.saddles());
        ShapeRasterizer.visitPlacedBodyTiles(shape, detail, material -> ReflectionClass.of(material) != null, builder::addFace);
        return builder.build();
    }

    /** The polygons the pass draws on {@code shape}. */
    public static List<Mesh.Polygon> polygons(EquipmentShape shape, RenderDetail detail) {
        return ShapeRasterizer.renderPlacedBody(shape, detail).stream().filter(p -> ReflectionClass.of(p.material()) != null).toList();
    }

    /** Tiled triangle fans for callers without the source facet boundaries. */
    public static ReflectionMesh of(List<Mesh.Polygon> polygons) {
        return of(polygons, ReflectionClass::of);
    }

    static ReflectionMesh of(List<Mesh.Polygon> polygons, Function<Mesh.Material, ReflectionClass> finish) {
        var builder = new Builder(finish);
        builder.addFace(polygons, List.of());
        return builder.build();
    }

    static final class Builder {
        private final Function<Mesh.Material, ReflectionClass> finish;
        private final boolean horizontalDrum;
        private final List<Mesh.Polygon> polygons = new ArrayList<>();
        private final List<Boundary> boundaries = new ArrayList<>();
        private int vertices;

        Builder() {
            this(ReflectionClass::of);
        }

        Builder(Function<Mesh.Material, ReflectionClass> finish) {
            this(finish, false);
        }

        private Builder(Function<Mesh.Material, ReflectionClass> finish, boolean horizontalDrum) {
            this.finish = finish;
            this.horizontalDrum = horizontalDrum;
        }

        void addFace(List<Mesh.Polygon> tiles, List<double[]> corners) {
            int first = vertices;
            for (var tile : tiles) {
                if (finish.apply(tile.material()) == null) continue;
                polygons.add(tile);
                vertices += 3 * (tile.size() - 2);
            }
            if (corners.size() >= 3 && vertices - first > 3 * (corners.size() - 2))
                boundaries.add(new Boundary(first, vertices, corners));
        }

        ReflectionMesh build() {
            return pack(polygons, vertices, boundaries, finish, horizontalDrum);
        }
    }

    private static ReflectionMesh pack(List<Mesh.Polygon> polygons, int vertices, List<Boundary> boundaries,
            Function<Mesh.Material, ReflectionClass> finish, boolean horizontalDrum) {
        if (vertices == 0) return EMPTY;
        var positions = new float[3 * vertices];
        var normals = new float[3 * vertices];
        var classes = new byte[vertices];
        BitSet pipework = null;
        BitSet drumSkin = horizontalDrum ? new BitSet() : null;
        byte[] contactLoss = null;
        int v = 0;
        for (var polygon : polygons) {
            var type = finish.apply(polygon.material());
            double[] p = polygon.positions(), n = polygon.normals();
            boolean hasContact = polygon.contactLights() != null;
            if (hasContact && contactLoss == null) contactLoss = new byte[vertices];
            int first = v;
            for (int k = 1; k + 1 < polygon.size(); k++)
                for (int c : new int[]{0, k, k + 1}) {
                    for (int i = 0; i < 3; i++) {
                        positions[3 * v + i] = (float) p[3 * c + i];
                        normals[3 * v + i] = (float) n[3 * c + i];
                    }
                    classes[v] = (byte) type.ordinal();
                    if (hasContact) contactLoss[v] = (byte) (255 - Math.round(255 * polygon.contactLight(c)));
                    v++;
                }
            if (polygon.pipework()) {
                if (pipework == null) pipework = new BitSet();
                pipework.set(first, v);
            }
            if (drumSkin != null && isDrumSkinMaterial(polygon.material())) drumSkin.set(first, v);
        }
        var flatFaces = new ArrayList<FlatFace>(boundaries.size());
        for (var boundary : boundaries) {
            int[] corners = cornerIndices(boundary, positions, normals);
            if (corners != null) flatFaces.add(new FlatFace(boundary.first, boundary.end, corners));
        }
        return new ReflectionMesh(positions, normals, classes, pipework, drumSkin, contactLoss, flatFaces);
    }

    /** Reuse the exact uploaded positions. Retain the tiles if clipping dropped a corner or the face is warped. */
    private static int[] cornerIndices(Boundary boundary, float[] positions, float[] normals) {
        int[] indices = new int[boundary.corners.size()];
        double[] origin = boundary.corners.getFirst();
        int normal = 3 * boundary.first;
        for (int i = 0; i < indices.length; i++) {
            double[] p = boundary.corners.get(i);
            double offset = (p[0] - origin[0]) * normals[normal] + (p[1] - origin[1]) * normals[normal + 1]
                    + (p[2] - origin[2]) * normals[normal + 2];
            if (Math.abs(offset) > 1e-6) return null;
            int v = boundary.first;
            while (v < boundary.end && !(positions[v * 3] == (float) p[0] && positions[v * 3 + 1] == (float) p[1]
                    && positions[v * 3 + 2] == (float) p[2])) v++;
            if (v == boundary.end) return null;
            indices[i] = v;
        }
        return indices;
    }

    @FunctionalInterface
    public interface LitVertex {
        void accept(int vertex, int sky);
    }

    /** Select topology at region upload, when every vertex's actual world skylight is available. */
    public void emit(IntUnaryOperator skyAt, LitVertex output) {
        int v = 0;
        for (var face : flatFaces) {
            while (v < face.first) {
                output.accept(v, skyAt.applyAsInt(v));
                v++;
            }
            int sky = skyAt.applyAsInt(v);
            int check = v + 1;
            while (check < face.end && skyAt.applyAsInt(check) == sky) check++;
            if (check == face.end) {
                for (int i = 1; i + 1 < face.corners.length; i++) {
                    output.accept(face.corners[0], sky);
                    output.accept(face.corners[i], sky);
                    output.accept(face.corners[i + 1], sky);
                }
                v = face.end;
            } else {
                // Emit the already sampled prefix. The remaining original triangles follow in order.
                while (v < check) output.accept(v++, sky);
            }
        }
        while (v < vertices()) {
            output.accept(v, skyAt.applyAsInt(v));
            v++;
        }
    }

    /** Triangles by material: what the pass draws of {@code polygons} (the review's counts). */
    public static Map<Mesh.Material, Integer> triangles(List<Mesh.Polygon> polygons) {
        var out = new EnumMap<Mesh.Material, Integer>(Mesh.Material.class);
        for (var polygon : polygons) out.merge(polygon.material(), Math.max(0, polygon.size() - 2), Integer::sum);
        return out;
    }
}
