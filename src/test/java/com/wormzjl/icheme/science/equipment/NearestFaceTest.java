package com.wormzjl.icheme.science.equipment;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.equipment.EquipmentShape.Heading;
import com.wormzjl.icheme.science.equipment.EquipmentShape.Kind;
import com.wormzjl.icheme.science.equipment.Mesh.Material;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * {@link EquipmentServices#nearest} passes over the faces whose box the ray misses: it finds the same point, to the bit, as
 * the scan of every face does, on the drawn machines whose cases it places.
 */
class NearestFaceTest {
    private static final double[][] WAYS = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    /** The first face of {@code materials} the ray meets, every face asked. */
    private static double[] scan(ServiceSurface surface, double[] from, double[] way, Set<Material> materials, double reach) {
        int axis = way[0] != 0 ? 0 : way[1] != 0 ? 1 : 2, sign = way[axis] > 0 ? 1 : -1, u = (axis + 1) % 3, v = (axis + 2) % 3;
        double best = Double.POSITIVE_INFINITY;
        for (var polygon : surface.polygons) {
            if (!materials.contains(polygon.material())) continue;
            var p = polygon.positions();
            for (int i = 1; i + 1 < polygon.size(); i++) {
                int a = 3 * i, b = 3 * (i + 1);
                double x = p[a + u] - p[u], y = p[a + v] - p[v], X = p[b + u] - p[u], Y = p[b + v] - p[v], det = x * Y - y * X;
                if (Math.abs(det) < 1e-11) continue;
                double dx = from[u] - p[u], dy = from[v] - p[v], s = (dx * Y - dy * X) / det, t = (x * dy - y * dx) / det;
                if (s < -1e-8 || t < -1e-8 || s + t > 1 + 1e-8) continue;
                double at = p[axis] + s * (p[a + axis] - p[axis]) + t * (p[b + axis] - p[axis]), distance = (at - from[axis]) * sign;
                if (distance > -1e-9 && distance < best) best = distance;
            }
        }
        if (best > reach) return null;
        var point = from.clone();
        point[axis] += sign * best;
        return point;
    }

    @Test
    void theBoxesPassOverNoFaceTheRayMeets() {
        var random = new Random(20261222);
        int met = 0, rays = 0;
        for (var kind : List.of(Kind.MOTOR, Kind.PUMP, Kind.COMPRESSOR, Kind.CENTRIFUGAL_COMPRESSOR, Kind.STEAM_TURBINE)) {
            var design = UnitDesign.of(kind);
            double size = design.sizes().get(design.sizes().size() / 2);
            int length = design.minLength(size);
            var shape = EquipmentShape.unit(kind, size, length, Heading.NORTH, ProcessUnit.minSupport(kind, size, length));
            var surface = new ServiceSurface(ShapeRasterizer.renderBody(shape, RenderDetail.NORMAL));
            var box = surface.bounds(EnumSet.allOf(Material.class));
            var corners = surface.polygons.stream().map(Mesh.Polygon::positions).toList();
            for (var materials : List.of(EnumSet.allOf(Material.class), EnumSet.of(Material.PUMP_BASE, Material.CONCRETE, Material.STEELWORK, Material.SUPPORT)))
                for (int k = 0; k < 4000; k++) {
                    var from = new double[3];
                    // Half the rays pass through a corner of a face, where the box and the face test end together.
                    var corner = corners.get(random.nextInt(corners.size()));
                    int at = 3 * random.nextInt(corner.length / 3);
                    for (int a = 0; a < 3; a++) from[a] = k % 2 == 0 ? box[a] - .5 + random.nextDouble() * (box[a + 3] - box[a] + 1) : corner[at + a];
                    var way = WAYS[random.nextInt(6)];
                    double reach = k % 3 == 0 ? .35 : 100;
                    if (k % 2 == 1) for (int a = 0; a < 3; a++) from[a] -= way[a] * random.nextInt(3);
                    var expected = scan(surface, from, way, materials, reach);
                    assertArrayEquals(expected, EquipmentServices.nearest(surface, from, way, materials, reach),
                            () -> kind + " from " + Arrays.toString(from) + " along " + Arrays.toString(way));
                    rays++;
                    if (expected != null) met++;
                }
        }
        assertTrue(met > rays / 5, met + " of " + rays + " rays met a face");
    }

    /** Where the line through {@code wanted} meets the faces of {@code materials}, every face asked: the outermost, or the nearest to {@code datum}. */
    private static double[] line(ServiceSurface surface, int axis, double[] wanted, int sign, Set<Material> materials, Double datum) {
        int u = (axis + 1) % 3, v = (axis + 2) % 3;
        double best = sign > 0 ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY, away = Double.POSITIVE_INFINITY;
        for (var polygon : surface.polygons) {
            if (!materials.contains(polygon.material())) continue;
            var p = polygon.positions();
            for (int i = 1; i + 1 < polygon.size(); i++) {
                int a = 3 * i, b = 3 * (i + 1);
                double x = p[a + u] - p[u], y = p[a + v] - p[v], X = p[b + u] - p[u], Y = p[b + v] - p[v], det = x * Y - y * X;
                if (Math.abs(det) < 1e-11) continue;
                double dx = wanted[u] - p[u], dy = wanted[v] - p[v], s = (dx * Y - dy * X) / det, t = (x * dy - y * dx) / det;
                if (s < -1e-8 || t < -1e-8 || s + t > 1 + 1e-8) continue;
                double at = p[axis] + s * (p[a + axis] - p[axis]) + t * (p[b + axis] - p[axis]);
                if (datum == null) best = sign > 0 ? Math.max(best, at) : Math.min(best, at);
                else if (Math.abs(at - datum) < away) {
                    away = Math.abs(at - datum);
                    best = at;
                }
            }
        }
        if (!Double.isFinite(best)) return null;
        var point = wanted.clone();
        point[axis] = best;
        return point;
    }

    /** {@link ServiceSurface#ray} and {@link ServiceSurface#rayNear} ask the index too: the same point, to the bit, as the scan. */
    @Test
    void aLineMeetsTheFacesAScanMeets() {
        var random = new Random(20261223);
        int met = 0, lines = 0;
        for (var shape : List.of(EquipmentShape.unit(Kind.MOTOR, 355, UnitDesign.of(Kind.MOTOR).minLength(355), Heading.NORTH, ProcessUnit.minSupport(Kind.MOTOR, 355, UnitDesign.of(Kind.MOTOR).minLength(355))),
                EquipmentShape.unit(Kind.EXCHANGER, 1.25, 7, Heading.EAST, 5), EquipmentShape.storage(Kind.TANK, 12, 8, Heading.NORTH, 0))) {
            var surface = new ServiceSurface(ShapeRasterizer.renderBody(shape, RenderDetail.NORMAL));
            var box = surface.bounds(EnumSet.allOf(Material.class));
            var corners = surface.polygons.stream().map(Mesh.Polygon::positions).toList();
            for (int k = 0; k < 2000; k++) {
                var corner = corners.get(random.nextInt(corners.size()));
                int at = 3 * random.nextInt(corner.length / 3), axis = random.nextInt(3), sign = random.nextBoolean() ? 1 : -1;
                var wanted = new double[3];
                for (int a = 0; a < 3; a++) wanted[a] = k % 2 == 0 ? box[a] - .5 + random.nextDouble() * (box[a + 3] - box[a] + 1) : corner[at + a];
                double datum = wanted[axis];
                for (Double near : new Double[] {null, datum}) {
                    var expected = line(surface, axis, wanted, sign, EnumSet.allOf(Material.class), near);
                    double[] found;
                    try {
                        found = near == null ? surface.ray(axis, wanted, sign, EnumSet.allOf(Material.class)) : surface.rayNear(axis, wanted, sign, EnumSet.allOf(Material.class), near);
                    } catch (IllegalArgumentException none) {
                        found = null;
                    }
                    assertArrayEquals(expected, found, () -> shape + " axis " + axis + " through " + Arrays.toString(wanted) + " near " + near);
                    lines++;
                    if (expected != null) met++;
                }
            }
        }
        assertTrue(met > lines / 3, met + " of " + lines + " lines met a face");
    }
}
