package com.wormzjl.icheme.science.equipment;

import java.util.Arrays;
import java.util.List;

/**
 * The boxes {x0, y0, z0, x1, y1, z1} that lie within a small distance of a box asked for
 * (batch 2026-12-22-slow-tests): a large machine is drawn in tens of thousands of faces, and only a few stand near any one
 * edge, ray or case. The boxes are binned along the longest axis of the whole. One thread's.
 */
final class BoxIndex {
    /** A bin's least width, m; the most bins; and how far past its ends a box is binned, m: no search reaches further. */
    private static final double BIN = .1, OVER = .03;
    private static final int BINS = 1000;
    private final double[] boxes;
    private final int[][] bins;
    private final int axis;
    private final double low, width;
    private final int[] seen;
    private int search;
    /** What the last search found: the first {@code count} are the boxes' places in the list, ascending after {@link #sort}. */
    int[] found = new int[64];
    int count;

    BoxIndex(List<double[]> list) {
        int n = list.size();
        boxes = new double[6 * n];
        seen = new int[n];
        double[] least = new double[3], most = new double[3];
        for (int i = 0; i < n; i++) {
            var box = list.get(i);
            System.arraycopy(box, 0, boxes, 6 * i, 6);
            for (int k = 0; k < 3; k++) {
                least[k] = i == 0 ? box[k] : Math.min(least[k], box[k]);
                most[k] = i == 0 ? box[k + 3] : Math.max(most[k], box[k + 3]);
            }
        }
        double[] span = {most[0] - least[0], most[1] - least[1], most[2] - least[2]};
        axis = span[0] >= span[1] && span[0] >= span[2] ? 0 : span[1] >= span[2] ? 1 : 2;
        low = least[axis];
        width = Math.max(BIN, span[axis] / BINS);
        bins = new int[1 + (int) (span[axis] / width)][];
        var size = new int[bins.length];
        for (int i = 0; i < n; i++)
            for (int b = bin(boxes[6 * i + axis] - OVER), last = bin(boxes[6 * i + axis + 3] + OVER); b <= last; b++) size[b]++;
        for (int b = 0; b < bins.length; b++) bins[b] = new int[size[b]];
        for (int i = 0; i < n; i++)
            for (int b = bin(boxes[6 * i + axis] - OVER), last = bin(boxes[6 * i + axis + 3] + OVER); b <= last; b++)
                bins[b][bins[b].length - size[b]--] = i;
    }

    private int bin(double at) {
        return (int) Math.clamp(Math.floor((at - low) / width), 0, bins.length - 1);
    }

    /** Finds the boxes that, widened by {@code reach} (at most {@link #OVER}), meet the box from {@code lo} to {@code hi}, ends included. */
    void find(double[] lo, double[] hi, double reach) {
        search++;
        count = 0;
        for (int b = bin(lo[axis]), last = bin(hi[axis]); b <= last; b++)
            for (int i : bins[b]) {
                if (seen[i] == search) continue;
                seen[i] = search;
                int k = 6 * i;
                if (hi[0] < boxes[k] - reach || lo[0] > boxes[k + 3] + reach || hi[1] < boxes[k + 1] - reach || lo[1] > boxes[k + 4] + reach
                        || hi[2] < boxes[k + 2] - reach || lo[2] > boxes[k + 5] + reach) continue;
                if (count == found.length) found = Arrays.copyOf(found, 2 * count);
                found[count++] = i;
            }
    }

    /** Puts what the last search found in the order the boxes were given. */
    void sort() {
        Arrays.sort(found, 0, count);
    }
}
