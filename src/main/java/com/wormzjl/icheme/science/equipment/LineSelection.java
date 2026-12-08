package com.wormzjl.icheme.science.equipment;

import java.util.*;

/**
 * Pipe and conduit picking follows their face points, with a bounded number of selection boxes.
 */
public final class LineSelection {
    private LineSelection() {}

    public static int joints(int joints, int facing) {
        if (joints == 0) joints = 3 << (facing & ~1);
        else if (Integer.bitCount(joints) == 1)
            joints |= 1 << (Integer.numberOfTrailingZeros(joints) ^ 1);
        return joints;
    }

    public static List<double[]> boxes(int joints, int facing, int outside, long offsets) {
        joints = joints(joints, facing);
        double h = Math.min(15 / 32.0, Math.max(PipeSizes.outsideOf(outside) / 2, 3 / 32.0));
        var key =
                new LineGeometry.Key(
                        com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind.PIPE,
                        facing,
                        joints,
                        outside,
                        0,
                        0,
                        false,
                        offsets);
        int first = Integer.numberOfTrailingZeros(joints);
        int opposite = first ^ 1;
        if (joints == ((1 << first) | (1 << opposite))
                && !key.centred(first)
                && key.offset(first, 0) == key.offset(opposite, 0)
                && key.offset(first, 1) == key.offset(opposite, 1)) {
            // Matching face offsets make a straight run that never passes through the central hub.
            var point = LineGeometry.point(key, first);
            int axis = LineGeometry.axis(first);
            var box = new double[6];
            for (int k = 0; k < 3; k++) {
                box[k] = k == axis ? 0 : Math.max(0, point[k] - h);
                box[k + 3] = k == axis ? 1 : Math.min(1, point[k] + h);
            }
            return List.of(box);
        }
        var result = new ArrayList<double[]>(7);
        result.add(new double[] {.5 - h, .5 - h, .5 - h, .5 + h, .5 + h, .5 + h});
        for (int face = 0; face < 6; face++)
            if ((joints & (1 << face)) != 0) {
                var p = LineGeometry.point(key, face);
                var box = new double[6];
                int axis = LineGeometry.axis(face);
                for (int k = 0; k < 3; k++) {
                    box[k] = Math.max(0, Math.min(.5, p[k]) - (k == axis ? 0 : h));
                    box[k + 3] = Math.min(1, Math.max(.5, p[k]) + (k == axis ? 0 : h));
                }
                result.add(box);
            }
        return List.copyOf(result);
    }
}
