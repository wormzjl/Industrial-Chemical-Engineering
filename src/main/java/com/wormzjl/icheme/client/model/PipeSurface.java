package com.wormzjl.icheme.client.model;

import com.wormzjl.icheme.science.equipment.Mesh;
import com.wormzjl.icheme.science.equipment.Paint;
import com.wormzjl.icheme.science.equipment.RenderDetail;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.ArrayList;

/** An immutable chunk-model geometry key for the static pipeline surface in one block. */
public interface PipeSurface {
    ReflectionMesh mesh(RenderDetail detail);

    record Nozzle(ShapeRasterizer.CellKey cell) implements PipeSurface {
        @Override
        public ReflectionMesh mesh(RenderDetail detail) {
            return ReflectionMesh.of(ShapeRasterizer.nozzleSurface(cell, detail));
        }
    }

    record FinishedNozzle(ShapeRasterizer.CellKey cell, int slot, int painted) implements PipeSurface {
        @Override
        public ReflectionMesh mesh(RenderDetail detail) {
            return ReflectionMesh.of(ShapeRasterizer.nozzleSurface(cell, detail, slot), material -> {
                int channel = nozzlePaintChannel(material);
                return channel >= 0 && (painted >> channel & 1) != 0 ? ReflectionClass.PAINT : ReflectionClass.of(material);
            });
        }
    }

    static List<PipeSurface> nozzles(ShapeRasterizer.CellKey key, int paints) {
        if (!ShapeRasterizer.hasNozzles(key)) return List.of();
        if (paints == 0) return List.of(new Nozzle(key));
        int count = ShapeRasterizer.nozzleIndices(key).length;
        var out = new ArrayList<PipeSurface>(count);
        for (int slot = 0; slot < count; slot++) out.add(new FinishedNozzle(key, slot, paints >> (2 * slot) & 3));
        return List.copyOf(out);
    }

    static ReflectionMesh lineMesh(List<Mesh.Polygon> polygons, int painted, boolean fittings) {
        return ReflectionMesh.of(polygons, material -> finish(material, painted, fittings));
    }

    /** These are the two materials for which a line's base model swaps in a paintable sprite. */
    static int paintChannel(Mesh.Material material) {
        return switch (material) {
            case PIPE -> Paint.BODY;
            case FLANGE -> Paint.STRUCTURE;
            default -> -1;
        };
    }

    static int nozzlePaintChannel(Mesh.Material material) {
        return material == Mesh.Material.BODY_FLANGE ? Paint.STRUCTURE : paintChannel(material);
    }

    private static @Nullable ReflectionClass finish(Mesh.Material material, int painted, boolean fittings) {
        int channel = paintChannel(material);
        if (channel >= 0 && (painted >> channel & 1) != 0) return ReflectionClass.PAINT;
        // The base models of stand-alone devices share these connection materials with the pipelines.
        if (fittings || channel >= 0 || material == Mesh.Material.CLADDING || material == Mesh.Material.BOLT
                || material == Mesh.Material.BOLT_FACE) return ReflectionClass.of(material);
        return null;
    }
}
