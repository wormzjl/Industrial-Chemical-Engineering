package com.wormzjl.icheme.science.equipment;

import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import com.wormzjl.icheme.science.math.DeterministicMath;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

import static com.wormzjl.icheme.science.equipment.Mesh.*;

/** A continuous offset in one plain conduit cell. End rings mate to the existing face collars. */
record ConduitBend(List<Mesh.Frame> rings, double radius) {
    private static final int SEGMENTS = 12;

    static @Nullable ConduitBend fit(int joints, long offsets, double outside) {
        if (Integer.bitCount(joints) != 2 || offsets == 0) return null;
        int a = Integer.numberOfTrailingZeros(joints), b = Integer.numberOfTrailingZeros(joints & ~(1 << a));
        int code = PipeSizes.code(outside);
        var key = new LineGeometry.Key(Kind.PIPE, a, joints, code, 0, 0, false, offsets);
        int sides = PipeSizes.sides(outside);
        double radius = outside / 2;
        var from = LineGeometry.point(key, a);
        var to = LineGeometry.point(key, b);
        var in = neg(LineGeometry.step(a));
        var out = LineGeometry.step(b);
        var delta = sub(to, from);
        boolean straight = (a ^ 1) == b;
        double along = dot(delta, in), across = straight ? 0 : dot(delta, out);
        if (along <= EPS || !straight && across <= EPS) return null;
        var advance = scale(in, along);
        var turn = scale(out, across);
        var shift = sub(sub(delta, advance), turn);
        if (dot(shift, shift) <= EPS) return null;
        var reference = straight ? LineGeometry.ref(a) : cross(in, out);
        var rings = new ArrayList<Mesh.Frame>(SEGMENTS + 1);
        double quarter = Math.PI / 2;
        double minimumRadius = 1.05 * radius;
        // An unequal elbow has more room to shift near its longer leg. This term and its
        // first two derivatives vanish at the ends, leaving the collars square to the faces.
        double bias = straight ? 0 : 6 * (along - across) / (along + across);
        for (int i = 0; i <= SEGMENTS; i++) {
            double t = (double) i / SEGMENTS, left = 1 - t;
            double base = t * left, skew = 1 - 2 * t;
            double ramp = t * t * t * (10 + t * (-15 + 6 * t)) + bias * base * base * base;
            double slopeFactor = 30 + 3 * bias * skew;
            double slope = base * base * slopeFactor;
            double change = 2 * base * skew * slopeFactor - 6 * bias * base * base;
            double sin = DeterministicMath.sin(quarter * t), cos = DeterministicMath.cos(quarter * t);
            var centre = straight ? plus(from, scale(advance, t))
                    : plus(from, plus(scale(advance, sin), scale(turn, 1 - cos)));
            centre = i == 0 ? from : i == SEGMENTS ? to : plus(centre, scale(shift, ramp));
            var velocity = straight ? plus(advance, scale(shift, slope))
                    : plus(plus(scale(advance, quarter * cos), scale(turn, quarter * sin)), scale(shift, slope));
            var acceleration = straight ? scale(shift, change)
                    : plus(plus(scale(advance, -quarter * quarter * sin), scale(turn, quarter * quarter * cos)), scale(shift, change));
            double speedSquared = dot(velocity, velocity);
            var bend = cross(velocity, acceleration);
            if (speedSquared <= EPS || minimumRadius * minimumRadius * dot(bend, bend) > speedSquared * speedSquared * speedSquared)
                return null;
            var axis = i == 0 ? in : i == SEGMENTS ? out : unit(velocity);
            var projected = sub(reference, scale(axis, dot(reference, axis)));
            if (dot(projected, projected) <= EPS) return null;
            var frame = new Mesh.Frame(centre, axis, unit(projected));
            for (int j = 0; j < sides; j++)
                for (double coordinate : frame.at(2 * Math.PI * j / sides, radius, 0))
                    if (coordinate < -EPS || coordinate > 1 + EPS) return null;
            rings.add(frame);
        }
        return new ConduitBend(List.copyOf(rings), radius);
    }

    void draw(Mesh mesh, int sides) {
        double period = Material.PIPE.period();
        double uStep = 2 * Math.PI * radius / (sides * period);
        double travelled = 0;
        var previousFrame = rings.getFirst();
        var previous = section(previousFrame, sides);
        for (int i = 1; i < rings.size(); i++) {
            var frame = rings.get(i);
            var next = section(frame, sides);
            var displacement = sub(frame.origin(), previousFrame.origin());
            double end = travelled + Math.sqrt(dot(displacement, displacement));
            double v0 = travelled / period, v1 = end / period;
            for (int j = 0; j < sides; j++) {
                int k = (j + 1) % sides;
                var a = previous[j];
                var b = previous[k];
                var c = next[k];
                var d = next[j];
                double[] uvA = {uStep * j, v0}, uvB = {uStep * (j + 1), v0};
                double[] uvC = {uvB[0], v1}, uvD = {uvA[0], v1};
                var nA = unit(sub(a, previousFrame.origin()));
                var nB = unit(sub(b, previousFrame.origin()));
                var nC = unit(sub(c, frame.origin()));
                var nD = unit(sub(d, frame.origin()));
                double[][] first = {a, b, c}, second = {a, c, d};
                mesh.imported(first, first, new double[][]{uvA, uvB, uvC}, new double[][]{nA, nB, nC}, Material.PIPE);
                mesh.imported(second, second, new double[][]{uvA, uvC, uvD}, new double[][]{nA, nC, nD}, Material.PIPE);
            }
            travelled = end;
            previousFrame = frame;
            previous = next;
        }
    }

    private double[][] section(Mesh.Frame frame, int sides) {
        var points = new double[sides][];
        for (int i = 0; i < sides; i++) points[i] = frame.at(2 * Math.PI * i / sides, radius, 0);
        return points;
    }

    List<double[]> boxes() {
        double halfWidth = Math.max(radius, 3 / 32.0);
        var boxes = new ArrayList<double[]>(rings.size() - 1);
        for (int i = 1; i < rings.size(); i++) {
            var a = rings.get(i - 1).origin();
            var b = rings.get(i).origin();
            var box = new double[6];
            for (int k = 0; k < 3; k++) {
                box[k] = Math.max(0, Math.min(a[k], b[k]) - halfWidth);
                box[k + 3] = Math.min(1, Math.max(a[k], b[k]) + halfWidth);
            }
            boxes.add(box);
        }
        return List.copyOf(boxes);
    }
}
