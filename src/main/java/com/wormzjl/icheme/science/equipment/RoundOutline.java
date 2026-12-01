package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.math.DeterministicMath;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * The highlight outline of a round body lying along a frame axis from {@code lo} to {@code hi} (a shell between its tangent
 * lines, a skirt): its two rims as fixed edges and, against an eye, the two lines along it where it turns away. Nothing is
 * drawn over a head. One framework for the units ({@link ProcessUnit#round}) and the vessels ({@link ShapeRasterizer})
 * (owner, 2026-12-01: drums and columns had "weird outline", a meridian across the head; "try use the same outline
 * framework").
 *
 * <p>A rim circumscribes the circle, {@link #STEPS} steps at r / cos(pi / STEPS): every point of it stands on or outside
 * any drawn polygon of radius r, whatever its facets and phase, so it never dips under the surface (the desalter's head
 * seam glitched with a 24-step rim inscribed in r). A silhouette line stands on the circle itself, at the exact tangent
 * point, on or outside the facets.
 */
final class RoundOutline {
    private RoundOutline() {}

    /** Steps of a rim: its corners 0.21 % of r past the circle. */
    static final int STEPS = 48;

    /** The rims at {@code lo} and {@code hi} of the body of radius {@code r} along frame axis {@code axis} through {@code centre}. */
    static void rims(double[] centre, int axis, double lo, double hi, double r, BiConsumer<double[], double[]> segment) {
        int u = (axis + 1) % 3, v = (axis + 2) % 3;
        double rim = r / DeterministicMath.cos(Math.PI / STEPS);
        for (double at : new double[]{lo, hi})
            for (int k = 0; k < STEPS; k++) {
                double a0 = 2 * Math.PI * k / STEPS, a1 = 2 * Math.PI * (k + 1) / STEPS;
                double[] p = centre.clone(), q = centre.clone();
                p[axis] = at;
                q[axis] = at;
                p[u] += rim * DeterministicMath.cos(a0);
                p[v] += rim * DeterministicMath.sin(a0);
                q[u] += rim * DeterministicMath.cos(a1);
                q[v] += rim * DeterministicMath.sin(a1);
                segment.accept(p, q);
            }
    }

    /**
     * The two lines along the body from {@code lo} to {@code hi} where the sight lines from {@code eye} touch its circle;
     * none from inside the circle's cross-section (looking along the axis: the rims show the body).
     */
    static void silhouette(double[] centre, int axis, double lo, double hi, double r, double[] eye, List<double[]> out) {
        int u = (axis + 1) % 3, v = (axis + 2) % 3;
        double du = eye[u] - centre[u], dv = eye[v] - centre[v], d = Math.sqrt(du * du + dv * dv);
        if (d <= r) return;
        double towards = DeterministicMath.atan2(dv, du), spread = DeterministicMath.acos(r / d);
        for (double angle : new double[]{towards - spread, towards + spread}) {
            double[] p = centre.clone(), q = centre.clone();
            p[u] += r * DeterministicMath.cos(angle);
            p[v] += r * DeterministicMath.sin(angle);
            q[u] = p[u];
            q[v] = p[v];
            p[axis] = lo;
            q[axis] = hi;
            out.add(new double[]{p[0], p[1], p[2], q[0], q[1], q[2]});
        }
    }
}
