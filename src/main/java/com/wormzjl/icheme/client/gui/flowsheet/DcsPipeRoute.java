package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.client.gui.flowsheet.SheetLayout.Anchor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import org.jetbrains.annotations.Nullable;

/**
 * Lays the automatic lines of a DCS's sheet (batch 2026-12-31-reaction-world-dcs-layout), as a draughtsman lays a flow diagram's: every line across and down, off the equipment, apart from the lines beside it, with few
 * bends and few crossings. A line's plain path stays where it meets nothing, straight where an end leaves it a choice of sides. Any other is the cheapest way over a grid of {@link #STEP}: its length, {@link #BEND} for a bend, {@link #CROSS} for a pipe that crosses another ({@link #SIGNAL} for a signal),
 * much for each px it lies on a line, near one or on a label. The short lines are laid first; then each that still meets something is laid once more with all the others there. No line passes through equipment
 * where there is a way round it. A pure function of its arguments.
 */
final class DcsPipeRoute {
    /** The grid, design px; how far a line keeps off equipment; the room in which two lines side by side read as one. */
    static final int STEP = 7, CLEAR = 4, APART = 6;
    /** What a bend and a crossing cost, in px of line; what a px on another line, beside one and on a label costs over its length. */
    static final int BEND = 26, CROSS = 44, SIGNAL = 10, ON = 40, BESIDE = 4, LABEL = 14;
    /** The leads out of a line's ends and how far off equipment its way keeps, the usual first; the shorter ones only where the room is less, at {@link #SHORT} each. */
    private static final int[][] LEADS = {{SheetLayout.STUB, CLEAR}, {CLEAR + 1, CLEAR}, {1, 0}};
    private static final int SHORT = 16, NEAR = 3 * SheetLayout.STUB;
    /** The room round a line's two ends in which its way is sought first, then round the whole sheet. */
    private static final int ROOM = 90;

    private DcsPipeRoute() {}

    /** An end of a line: where it may leave from, one place at a nozzle, one a side at a pill and at a junction; and the box it leaves, which the line's own lead crosses where the nozzle stands inside it. */
    record End(List<Anchor> anchors, Rect box) {
        End {
            anchors = List.copyOf(anchors);
        }

        /** The end of the lead out of {@code anchor}: {@code length} px off the box. */
        private int[] lead(Anchor anchor, int length) {
            int inset = switch (anchor.side()) {
                case LEFT -> anchor.x() - box.x();
                case RIGHT -> box.right() - anchor.x();
                case TOP -> anchor.y() - box.y();
                case BOTTOM -> box.bottom() - anchor.y();
            };
            int distance = Math.max(0, inset) + length;
            return new int[]{anchor.x() + anchor.side().dx * distance, anchor.y() + anchor.side().dy * distance};
        }
    }

    /** A line to lay: its plain path and its two ends. */
    record Wire(int[] plain, End from, End to) {}

    /** The ways of {@code wires}, in their order, on a sheet with the equipment {@code boxes}, the {@code labels} to keep clear of and the lines {@code fixed}, which stay; {@code cross}: what a crossing costs. */
    static List<int[]> lay(List<Wire> wires, List<Rect> boxes, List<Rect> labels, List<int[]> fixed, int cross) {
        var laid = new int[wires.size()][];
        var order = new ArrayList<Integer>();
        for (int i = 0; i < wires.size(); i++) order.add(i);
        order.sort(Comparator.comparingInt(i -> span(wires.get(i).plain())));
        var sheet = new Sheet(boxes, labels, new ArrayList<>(fixed), cross);
        for (int i : order) sheet.lines.add(laid[i] = sheet.way(wires.get(i), null));
        for (int i : order) {
            sheet.lines.remove(laid[i]);
            if (sheet.meets(laid[i])) laid[i] = sheet.way(wires.get(i), laid[i]);
            sheet.lines.add(laid[i]);
        }
        return Arrays.asList(laid);
    }

    private static int span(int[] p) {
        return Math.abs(p[p.length - 2] - p[0]) + Math.abs(p[p.length - 1] - p[1]);
    }

    /** What is on the sheet while the lines are laid. */
    private record Sheet(List<Rect> boxes, List<Rect> labels, List<int[]> lines, int cross) {
        /** The way of {@code wire}: its plain path where that meets nothing, else the cheapest of that path, {@code before} and the ways found; a path through equipment only where nothing else is left. */
        int[] way(Wire wire, int @Nullable [] before) {
            boolean clear = !through(wire.plain(), wire);
            boolean choice = wire.from().anchors().size() > 1 || wire.to().anchors().size() > 1;
            if (clear && !meets(wire.plain()) && (!choice || bends(wire.plain()) == 0)) return wire.plain();
            int[] straight = straight(wire);
            if (straight != null && !through(straight, wire) && !meets(straight)) return straight;
            int[] best = clear ? wire.plain() : null;
            if (before != null && !through(before, wire) && (best == null || cost(before) < cost(best))) best = before;
            int least = best == null ? Integer.MAX_VALUE : cost(best);
            // A short lead still leaves the nozzle on its own side, where the ends stand too near each other for the full one or it has no way.
            boolean near = span(wire.plain()) < NEAR;
            boolean any = false;
            for (int i = 0; i < LEADS.length && (near || !any && best == null || i == 0); i++)
                for (boolean whole : new boolean[]{false, true}) {
                    int[] found = new Grid(this, wire, LEADS[i][0], LEADS[i][1], whole).search();
                    if (found == null || through(found, wire)) continue;
                    any = true;
                    int cost = cost(found) + i * SHORT;
                    if (cost < least) {
                        least = cost;
                        best = found;
                    }
                    break;
                }
            return best == null ? wire.plain() : best;
        }

        /** The straight line between two places of the ends that face each other, or null. */
        private static int @Nullable [] straight(Wire wire) {
            for (var a : wire.from().anchors()) for (var b : wire.to().anchors()) {
                int dx = b.x() - a.x(), dy = b.y() - a.y();
                if (a.side().dx == -b.side().dx && a.side().dy == -b.side().dy && (a.side().dx == 0 ? dx == 0 && dy * a.side().dy > 0 : dy == 0 && dx * a.side().dx > 0)) return new int[]{a.x(), a.y(), b.x(), b.y()};
            }
            return null;
        }

        /** Whether {@code p} lies on or beside a line, crosses one or lies on a label. */
        boolean meets(int[] p) {
            return cost(p) > length(p) + bends(p) * BEND;
        }

        /** Whether {@code p} passes through equipment, its own ends' leads left out. */
        private boolean through(int[] p, Wire wire) {
            for (var box : boxes)
                for (int i = 0; i + 3 < p.length; i += 2) {
                    if (i == 0 && box.equals(wire.from().box()) && leaves(p, 0, 2, box)) continue;
                    if (i + 4 == p.length && box.equals(wire.to().box()) && leaves(p, p.length - 2, p.length - 4, box)) continue;
                    if (inside(p, i, box, 0)) return true;
                }
            return false;
        }

        /** Whether the lead from point {@code from} to point {@code to} of {@code p} goes straight out of {@code box}. */
        private static boolean leaves(int[] p, int from, int to, Rect box) {
            int x = p[to], y = p[to + 1];
            return x <= box.x() || x >= box.right() || y <= box.y() || y >= box.bottom();
        }

        private int cost(int[] p) {
            int cost = length(p) + bends(p) * BEND;
            for (int i = 0; i + 3 < p.length; i += 2) {
                for (var label : labels) cost += LABEL * shared(p, i, label);
                for (var line : lines) for (int k = 0; k + 3 < line.length; k += 2) cost += met(p, i, line, k);
            }
            return cost;
        }

        /** What segment {@code i} of {@code p} costs for segment {@code k} of the line {@code q}. */
        private int met(int[] p, int i, int[] q, int k) {
            boolean across = p[i + 1] == p[i + 3], other = q[k + 1] == q[k + 3];
            int along = across ? 0 : 1, over = 1 - along;
            int a0 = Math.min(p[i + along], p[i + 2 + along]), a1 = Math.max(p[i + along], p[i + 2 + along]);
            if (across == other) {
                int off = Math.abs(p[i + over] - q[k + over]);
                int shared = Math.min(a1, Math.max(q[k + along], q[k + 2 + along])) - Math.max(a0, Math.min(q[k + along], q[k + 2 + along]));
                return shared <= 0 || off >= APART ? 0 : shared * (off <= 2 ? ON : BESIDE);
            }
            int b0 = Math.min(q[k + over], q[k + 2 + over]), b1 = Math.max(q[k + over], q[k + 2 + over]);
            return q[k + along] > a0 && q[k + along] < a1 && p[i + over] > b0 && p[i + over] < b1 ? cross : 0;
        }
    }

    private static int length(int[] p) {
        int length = 0;
        for (int i = 0; i + 3 < p.length; i += 2) length += Math.abs(p[i + 2] - p[i]) + Math.abs(p[i + 3] - p[i + 1]);
        return length;
    }

    private static int bends(int[] p) {
        return Math.max(0, p.length / 2 - 2);
    }

    /** Whether segment {@code i} of {@code p} runs through {@code box} grown by {@code by}. */
    private static boolean inside(int[] p, int i, Rect box, int by) {
        return Math.min(p[i], p[i + 2]) < box.right() + by && Math.max(p[i], p[i + 2]) > box.x() - by && Math.min(p[i + 1], p[i + 3]) < box.bottom() + by && Math.max(p[i + 1], p[i + 3]) > box.y() - by;
    }

    /** The px of segment {@code i} of {@code p} on {@code label}. */
    private static int shared(int[] p, int i, Rect label) {
        if (!inside(p, i, label, 0)) return 0;
        int dx = Math.min(Math.max(p[i], p[i + 2]), label.right()) - Math.max(Math.min(p[i], p[i + 2]), label.x()), dy = Math.min(Math.max(p[i + 1], p[i + 3]), label.bottom()) - Math.max(Math.min(p[i + 1], p[i + 3]), label.y());
        return Math.max(dx, dy);
    }

    /** One line's grid: lines {@link #STEP} apart and those through its leads' ends, in the room round its two ends or round the sheet. */
    private static final class Grid {
        private static final SheetLayout.Side[] SIDES = SheetLayout.Side.values();
        private final Wire wire;
        private final int lead, cross;
        private final int[] xs, ys;
        /** What the edge from each point to the next one right, and down, costs over its length; negative: none, equipment stands on it. */
        private final int[] across, down;

        Grid(Sheet sheet, Wire wire, int lead, int clear, boolean whole) {
            this.wire = wire;
            this.lead = lead;
            cross = sheet.cross();
            var ends = new ArrayList<int[]>();
            for (var end : List.of(wire.from(), wire.to())) for (var anchor : end.anchors()) ends.add(end.lead(anchor, lead));
            var room = new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (var at : ends) hold(room, at[0], at[1], at[0], at[1]);
            if (whole) for (var box : sheet.boxes()) hold(room, box.x(), box.y(), box.right(), box.bottom());
            xs = lines(ends, 0, room[0] - ROOM, room[2] + ROOM);
            ys = lines(ends, 1, room[1] - ROOM, room[3] + ROOM);
            across = new int[xs.length * ys.length];
            down = new int[xs.length * ys.length];
            for (var label : sheet.labels()) mark(label.x(), label.y(), label.right(), label.bottom(), LABEL, LABEL);
            for (var line : sheet.lines()) for (int k = 0; k + 3 < line.length; k += 2) beside(line, k);
            for (var box : sheet.boxes()) {
                // The junction a line begins or ends at is no obstacle to it.
                if (box.equals(wire.from().box()) && wire.from().anchors().size() > 1 || box.equals(wire.to().box()) && wire.to().anchors().size() > 1) continue;
                block(box.x() - clear, box.y() - clear, box.right() + clear, box.bottom() + clear);
            }
        }

        private static void hold(int[] room, int x0, int y0, int x1, int y1) {
            room[0] = Math.min(room[0], x0);
            room[1] = Math.min(room[1], y0);
            room[2] = Math.max(room[2], x1);
            room[3] = Math.max(room[3], y1);
        }

        private static int[] lines(List<int[]> ends, int axis, int low, int high) {
            var out = new TreeSet<Integer>();
            for (int at = Math.ceilDiv(low, STEP) * STEP; at <= high; at += STEP) out.add(at);
            for (var end : ends) out.add(end[axis]);
            return out.stream().mapToInt(Integer::intValue).toArray();
        }

        private int at(int ix, int iy) {
            return iy * xs.length + ix;
        }

        /** The first of {@code lines} over {@code value}. */
        private static int over(int[] lines, int value) {
            int at = Arrays.binarySearch(lines, value);
            return at >= 0 ? at + 1 : -at - 1;
        }

        private static int from(int[] lines, int value) {
            int at = Arrays.binarySearch(lines, value);
            return at >= 0 ? at : -at - 1;
        }

        /** Costs {@code x} a px for the edges across and {@code y} for those down that run through the open rectangle. */
        private void mark(int x0, int y0, int x1, int y1, int x, int y) {
            for (int iy = over(ys, y0), end = from(ys, y1); iy < end; iy++)
                for (int ix = Math.max(0, over(xs, x0) - 1); ix < xs.length - 1 && xs[ix] < x1; ix++) add(across, at(ix, iy), x * (Math.min(xs[ix + 1], x1) - Math.max(xs[ix], x0)));
            for (int ix = over(xs, x0), end = from(xs, x1); ix < end; ix++)
                for (int iy = Math.max(0, over(ys, y0) - 1); iy < ys.length - 1 && ys[iy] < y1; iy++) add(down, at(ix, iy), y * (Math.min(ys[iy + 1], y1) - Math.max(ys[iy], y0)));
        }

        private void block(int x0, int y0, int x1, int y1) {
            for (int iy = over(ys, y0), end = from(ys, y1); iy < end; iy++) for (int ix = Math.max(0, over(xs, x0) - 1); ix < xs.length - 1 && xs[ix] < x1; ix++) across[at(ix, iy)] = -1;
            for (int ix = over(xs, x0), end = from(xs, x1); ix < end; ix++) for (int iy = Math.max(0, over(ys, y0) - 1); iy < ys.length - 1 && ys[iy] < y1; iy++) down[at(ix, iy)] = -1;
        }

        private static void add(int[] cost, int at, int by) {
            if (cost[at] >= 0 && by > 0) cost[at] += by;
        }

        /** What segment {@code k} of a laid line costs the edges on it, beside it and over it. */
        private void beside(int[] line, int k) {
            boolean lies = line[k + 1] == line[k + 3];
            int x0 = Math.min(line[k], line[k + 2]), x1 = Math.max(line[k], line[k + 2]), y0 = Math.min(line[k + 1], line[k + 3]), y1 = Math.max(line[k + 1], line[k + 3]);
            if (lies) {
                mark(x0, y0 - APART, x1, y0 + APART, BESIDE, 0);
                mark(x0, y0 - 3, x1, y0 + 3, ON - BESIDE, 0);
                int iy = from(ys, y0);
                for (int ix = over(xs, x0), end = from(xs, x1); ix < end; ix++) {
                    if (iy > 0 && iy < ys.length && ys[iy] > y0) add(down, at(ix, iy - 1), cross);
                    else if (iy < ys.length && ys[iy] == y0) for (int j : new int[]{iy - 1, iy}) if (j >= 0 && j < ys.length - 1) add(down, at(ix, j), cross / 2);
                }
            } else {
                mark(x0 - APART, y0, x0 + APART, y1, 0, BESIDE);
                mark(x0 - 3, y0, x0 + 3, y1, 0, ON - BESIDE);
                int ix = from(xs, x0);
                for (int iy = over(ys, y0), end = from(ys, y1); iy < end; iy++) {
                    if (ix > 0 && ix < xs.length && xs[ix] > x0) add(across, at(ix - 1, iy), cross);
                    else if (ix < xs.length && xs[ix] == x0) for (int j : new int[]{ix - 1, ix}) if (j >= 0 && j < xs.length - 1) add(across, at(j, iy), cross / 2);
                }
            }
        }

        private int point(int[] at) {
            return at(Arrays.binarySearch(xs, at[0]), Arrays.binarySearch(ys, at[1]));
        }

        /** The cheapest way between the two ends as a path of its corners, or null where there is none. */
        int @Nullable [] search() {
            int states = xs.length * ys.length * 4;
            var cost = new int[states];
            Arrays.fill(cost, Integer.MAX_VALUE);
            var before = new int[states];
            Arrays.fill(before, -1);
            var goals = wire.to().anchors();
            var goal = new int[goals.size()][];
            var goalAt = new int[goals.size()];
            for (int g = 0; g < goals.size(); g++) goalAt[g] = point(goal[g] = wire.to().lead(goals.get(g), lead));
            var open = new Heap();
            for (var anchor : wire.from().anchors()) {
                int at = point(wire.from().lead(anchor, lead)) * 4 + anchor.side().ordinal();
                cost[at] = 0;
                open.add(rest(goal, at / 4), at);
            }
            int best = Integer.MAX_VALUE, last = -1, into = -1;
            while (open.size > 0) {
                long top = open.poll();
                int state = (int) top, node = state / 4, side = state % 4;
                int spent = cost[state];
                if ((int) (top >> 32) >= best) break;
                if ((int) (top >> 32) > spent + rest(goal, node)) continue;
                for (int g = 0; g < goalAt.length; g++) {
                    if (goalAt[g] != node || side == goals.get(g).side().ordinal()) continue;
                    // Into the end against the side it is on.
                    int total = spent + (opposite(side) == goals.get(g).side().ordinal() ? 0 : BEND);
                    if (total < best) {
                        best = total;
                        last = state;
                        into = g;
                    }
                }
                int ix = node % xs.length, iy = node / xs.length;
                for (int next = 0; next < 4; next++) {
                    if (next == opposite(side)) continue;
                    var way = SIDES[next];
                    int jx = ix + way.dx, jy = iy + way.dy;
                    if (jx < 0 || jy < 0 || jx >= xs.length || jy >= ys.length) continue;
                    int extra = way.dy == 0 ? across[at(Math.min(ix, jx), iy)] : down[at(ix, Math.min(iy, jy))];
                    if (extra < 0) continue;
                    int there = at(jx, jy) * 4 + next, total = spent + extra + Math.abs(xs[jx] - xs[ix]) + Math.abs(ys[jy] - ys[iy]) + (next == side ? 0 : BEND);
                    if (total >= cost[there]) continue;
                    cost[there] = total;
                    before[there] = state;
                    open.add(total + rest(goal, there / 4), there);
                }
            }
            if (last < 0) return null;
            var points = new ArrayList<int[]>();
            points.add(new int[]{goals.get(into).x(), goals.get(into).y()});
            points.add(goal[into]);
            int state = last;
            for (; state >= 0; state = before[state]) points.add(new int[]{xs[state / 4 % xs.length], ys[state / 4 / xs.length]});
            int[] first = points.getLast();
            for (var anchor : wire.from().anchors()) {
                int[] at = wire.from().lead(anchor, lead);
                if (at[0] != first[0] || at[1] != first[1]) continue;
                points.add(new int[]{anchor.x(), anchor.y()});
                break;
            }
            return SheetLayout.flat(points.reversed());
        }

        private static int opposite(int side) {
            return side ^ 1;
        }

        /** The least a way from {@code node} to a goal can still cost. */
        private int rest(int[][] goal, int node) {
            int x = xs[node % xs.length], y = ys[node / xs.length], least = Integer.MAX_VALUE;
            for (var at : goal) least = Math.min(least, Math.abs(at[0] - x) + Math.abs(at[1] - y));
            return least;
        }
    }

    /** The open states, the cheapest first; of two as cheap the lower number, so the same sheet gives the same lines. */
    private static final class Heap {
        private long[] heap = new long[1024];
        private int size;

        void add(int cost, int state) {
            if (size == heap.length) heap = Arrays.copyOf(heap, 2 * size);
            long value = (long) cost << 32 | state;
            int at = size++;
            while (at > 0) {
                int up = (at - 1) / 2;
                if (heap[up] <= value) break;
                heap[at] = heap[up];
                at = up;
            }
            heap[at] = value;
        }

        long poll() {
            long top = heap[0], value = heap[--size];
            int at = 0;
            while (true) {
                int down = 2 * at + 1;
                if (down >= size) break;
                if (down + 1 < size && heap[down + 1] < heap[down]) down++;
                if (value <= heap[down]) break;
                heap[at] = heap[down];
                at = down;
            }
            heap[at] = value;
            return top;
        }
    }
}
