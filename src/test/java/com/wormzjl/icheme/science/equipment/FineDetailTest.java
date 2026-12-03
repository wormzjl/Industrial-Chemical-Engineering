package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Orientation;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The shells' finer chunk drawing under a shader pack ({@link RenderDetail#FINE}, batch 2026-12-03-performance-mod-compat,
 * D2): twice the facets round a shell, every piece drawn by one shell cell, though a finer facet stands outside the normal one.
 */
class FineDetailTest {
    private static final List<EquipmentShape> SHAPES = List.of(
            EquipmentShape.drum(4, 10, Orientation.HORIZONTAL, Heading.NORTH, 6, List.of(), false),
            EquipmentShape.drum(6, 10, Orientation.VERTICAL, Heading.EAST, 3, List.of(), false),
            EquipmentShape.drum(2.5, 7, Orientation.HORIZONTAL, Heading.SOUTH, 2, List.of(), false),
            EquipmentShape.unit(EquipmentShape.Kind.DESALTER, 3.5, 16, Heading.WEST, 0));

    @Test
    void everyFinePieceIsDrawnOnceByAShellCell() {
        for (var shape : SHAPES) {
            double drawn = 0;
            for (var cell : ShapeRasterizer.layout(shape).shell())
                for (var polygon : ShapeRasterizer.chunkSurface(ShapeRasterizer.key(shape, cell.x(), cell.y(), cell.z()), RenderDetail.FINE))
                    drawn += area(polygon);
            // Clipping, tiling and handing a piece to the cell beside it neither lose nor double area, but for slivers
            // under Mesh.MIN_AREA, which are not drawn (as ShapeRasterizerTest's normal drawing).
            double whole = ShapeRasterizer.chunkArea(shape, RenderDetail.FINE);
            assertEquals(whole, drawn, 1e-9 * whole + 20 * Mesh.MIN_AREA, shape.toString());
        }
    }

    /** A boot is a round of fewer than 24 sides: it keeps them (a 4 m drum's boot, 16 sides, beside its 40-sided shell). */
    @Test
    void aBootKeepsItsSides() {
        var booted = EquipmentShape.drum(4, 10, Orientation.HORIZONTAL, Heading.NORTH, 6, List.of(), true);
        int shell = planes(SHAPES.getFirst(), RenderDetail.NORMAL, Mesh.Material.SHELL), boot = planes(booted, RenderDetail.NORMAL, Mesh.Material.SHELL) - shell;
        assertEquals(2 * shell + boot, planes(booted, RenderDetail.FINE, Mesh.Material.SHELL));
    }

    @Test
    void aShellHasTwiceTheFacetsAHeadFourTimesAndAPipeKeepsItsSides() {
        // The drums: a desalter's mixer and housings are shell-painted rounds of 12 sides, which keep them.
        for (var shape : SHAPES.subList(0, 3)) {
            assertEquals(2 * planes(shape, RenderDetail.NORMAL, Mesh.Material.SHELL), planes(shape, RenderDetail.FINE, Mesh.Material.SHELL), shape.toString());
            // A head doubles its bands too.
            assertEquals(4 * planes(shape, RenderDetail.NORMAL, Mesh.Material.HEAD), planes(shape, RenderDetail.FINE, Mesh.Material.HEAD), shape.toString());
        }
        assertEquals(16, RenderDetail.FINE.sides(16));
        assertEquals(48, RenderDetail.FINE.sides(24));
    }

    /** The distinct planes of a material's facets: a round's sides times its bands. */
    private static int planes(EquipmentShape shape, RenderDetail detail, Mesh.Material material) {
        var seen = new HashSet<List<Long>>();
        for (var polygon : ShapeRasterizer.renderBody(shape, detail)) {
            if (polygon.material() != material) continue;
            var n = newell(polygon);
            double length = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
            if (length < 1e-12) continue;
            double[] p = polygon.positions();
            double offset = (n[0] * p[0] + n[1] * p[1] + n[2] * p[2]) / length;
            seen.add(List.of(Math.round(n[0] / length * 1e5), Math.round(n[1] / length * 1e5), Math.round(n[2] / length * 1e5), Math.round(offset * 1e4)));
        }
        return seen.size();
    }

    private static double area(Mesh.Polygon polygon) {
        var n = newell(polygon);
        return .5 * Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
    }

    private static double[] newell(Mesh.Polygon polygon) {
        double[] p = polygon.positions(), n = new double[3];
        int m = polygon.size();
        for (int i = 0; i < m; i++) {
            int j = (i + 1) % m;
            n[0] += (p[3 * i + 1] - p[3 * j + 1]) * (p[3 * i + 2] + p[3 * j + 2]);
            n[1] += (p[3 * i + 2] - p[3 * j + 2]) * (p[3 * i] + p[3 * j]);
            n[2] += (p[3 * i] - p[3 * j]) * (p[3 * i + 1] + p[3 * j + 1]);
        }
        return n;
    }
}
