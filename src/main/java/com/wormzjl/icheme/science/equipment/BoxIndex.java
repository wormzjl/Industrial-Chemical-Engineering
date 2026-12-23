package com.wormzjl.icheme.science.equipment;

import java.util.Arrays;
import java.util.List;

/**
 * The boxes {x0, y0, z0, x1, y1, z1} that lie within a small distance of a box asked for
 * (batch 2026-12-22-slow-tests): a large machine is drawn in tens of thousands of faces, and only a few stand near any one
 * edge, ray or case. The boxes are binned along the two longest axes of the whole. One thread's.
 */
final class BoxIndex {
    /** A bin's least side, m; the most bins along an axis; and how far past its ends a box is binned, m: no search reaches further. */
    private static final double BIN = .1, OVER = .03;
    private static final int BINS = 128;
    private final double[] boxes;
    /** The boxes of each bin, bin after bin, and where each bin starts among them. */
    private final int[] binned, starts;
    /** The longest axis and the next: the whole's low end, a bin's side and the bins along each. */
    private final int axis, across;
    private final double low, width, acrossLow, acrossWidth;
    private final int rows, columns;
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
        int second = (axis + 1) % 3, third = (axis + 2) % 3;
        across = span[second] >= span[third] ? second : third;
        low = least[axis];
        acrossLow = least[across];
        width = Math.max(BIN, span[axis] / BINS);
        acrossWidth = Math.max(BIN, span[across] / BINS);
        rows = 1 + (int) (span[axis] / width);
        columns = 1 + (int) (span[across] / acrossWidth);
        starts = new int[rows * columns + 1];
        for (int i = 0; i < n; i++) {
            int k = 6 * i, c0 = column(boxes[k + across] - OVER), c1 = column(boxes[k + across + 3] + OVER);
            for (int r = row(boxes[k + axis] - OVER), r1 = row(boxes[k + axis + 3] + OVER); r <= r1; r++)
                for (int c = c0; c <= c1; c++) starts[r * columns + c + 1]++;
        }
        for (int b = 1; b < starts.length; b++) starts[b] += starts[b - 1];
        binned = new int[starts[rows * columns]];
        var next = Arrays.copyOf(starts, rows * columns);
        for (int i = 0; i < n; i++) {
            int k = 6 * i, c0 = column(boxes[k + across] - OVER), c1 = column(boxes[k + across + 3] + OVER);
            for (int r = row(boxes[k + axis] - OVER), r1 = row(boxes[k + axis + 3] + OVER); r <= r1; r++)
                for (int c = c0; c <= c1; c++) binned[next[r * columns + c]++] = i;
        }
    }

    private int row(double at) {
        return (int) Math.clamp(Math.floor((at - low) / width), 0, rows - 1);
    }

    private int column(double at) {
        return (int) Math.clamp(Math.floor((at - acrossLow) / acrossWidth), 0, columns - 1);
    }

    /** Finds the boxes that, widened by {@code reach} (at most {@link #OVER}), meet the box from {@code lo} to {@code hi}, ends included. */
    void find(double[] lo, double[] hi, double reach) {
        search++;
        count = 0;
        int c0 = column(lo[across]), c1 = column(hi[across]);
        for (int r = row(lo[axis]), r1 = row(hi[axis]); r <= r1; r++)
            for (int c = c0; c <= c1; c++)
                for (int b = starts[r * columns + c], end = starts[r * columns + c + 1]; b < end; b++) {
                    int i = binned[b];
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
