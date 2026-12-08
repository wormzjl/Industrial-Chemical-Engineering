package com.wormzjl.icheme.client.gui.flowsheet;

import com.wormzjl.icheme.client.gui.common.kit.Rect;
import java.util.ArrayList;
import java.util.List;

/** Reroutes a DCS pipe when its automatic path passes through an equipment symbol. */
final class DcsPipeRoute {
    private DcsPipeRoute() {}

    private record Point(int x, int y) {}

    /** An inset nozzle leaves its own symbol in a straight line before turning. */
    private record End(SheetLayout.Anchor anchor, Rect box) {
        Point at() {
            return new Point(anchor.x(), anchor.y());
        }

        Point lead(int length) {
            int inset = switch (anchor.side()) {
                case LEFT -> anchor.x() - box.x();
                case RIGHT -> box.right() - anchor.x();
                case TOP -> anchor.y() - box.y();
                case BOTTOM -> box.bottom() - anchor.y();
            };
            int distance = Math.max(0, inset) + length;
            return new Point(anchor.x() + anchor.side().dx * distance, anchor.y() + anchor.side().dy * distance);
        }

        boolean exitsAt(int x, int y) {
            return switch (anchor.side()) {
                case LEFT -> y == anchor.y() && x <= box.x();
                case RIGHT -> y == anchor.y() && x >= box.right();
                case TOP -> x == anchor.x() && y <= box.y();
                case BOTTOM -> x == anchor.x() && y >= box.bottom();
            };
        }
    }

    static int[] around(int[] direct, SheetLayout.Anchor from, Rect sourceBox, SheetLayout.Anchor to, Rect destinationBox, List<Rect> obstacles) {
        var source = new End(from, sourceBox);
        var destination = new End(to, destinationBox);
        var blockedBy = obstacles.stream().filter(box -> crosses(direct, box, source, destination)).toList();
        if (blockedBy.isEmpty()) return direct;
        var start = source.at();
        var end = destination.at();
        int stub = SheetLayout.STUB;
        int left = Math.min(sourceBox.x(), destinationBox.x()), right = Math.max(sourceBox.right(), destinationBox.right());
        int top = Math.min(sourceBox.y(), destinationBox.y()), bottom = Math.max(sourceBox.bottom(), destinationBox.bottom());
        for (var box : blockedBy) {
            left = Math.min(left, box.x());
            right = Math.max(right, box.right());
            top = Math.min(top, box.y());
            bottom = Math.max(bottom, box.bottom());
        }
        int[] horizontal = {top - stub, bottom + stub};
        int[] vertical = {left - stub, right + stub};

        // A short lead still leaves the port on its own side where the regular lead will not fit.
        for (int length : new int[]{stub, 1}) {
            var a = source.lead(length);
            var b = destination.lead(length);
            var bends = new ArrayList<List<Point>>();
            bends.add(List.of(new Point(a.x(), b.y())));
            bends.add(List.of(new Point(b.x(), a.y())));
            for (int y : horizontal) bends.add(List.of(new Point(a.x(), y), new Point(b.x(), y)));
            for (int x : vertical) bends.add(List.of(new Point(x, a.y()), new Point(x, b.y())));
            for (int x : vertical) for (int y : horizontal) {
                bends.add(List.of(new Point(x, a.y()), new Point(x, y), new Point(b.x(), y)));
                bends.add(List.of(new Point(a.x(), y), new Point(x, y), new Point(x, b.y())));
            }

            int[] shortest = null;
            long best = Long.MAX_VALUE;
            for (var middle : bends) {
                var points = new ArrayList<int[]>();
                for (var point : List.of(start, a)) points.add(new int[]{point.x(), point.y()});
                for (var point : middle) points.add(new int[]{point.x(), point.y()});
                for (var point : List.of(b, end)) points.add(new int[]{point.x(), point.y()});
                var route = SheetLayout.flat(points);
                if (!keepsItsTurns(route) || obstacles.stream().anyMatch(box -> crosses(route, box, source, destination))) continue;
                long distance = 0;
                for (int i = 2; i < route.length; i += 2)
                    distance += Math.abs((long) route[i] - route[i - 2]) + Math.abs((long) route[i + 1] - route[i - 1]);
                if (distance < best) {
                    best = distance;
                    shortest = route;
                }
            }
            if (shortest != null) return shortest;
        }
        return direct;
    }

    private static boolean keepsItsTurns(int[] points) {
        for (int i = 4; i < points.length; i += 2) {
            int ax = points[i - 2], ay = points[i - 1], bx = points[i], by = points[i + 1];
            if (ax == bx && ax == points[i - 4] || ay == by && ay == points[i - 3]) return false;
        }
        return true;
    }

    private static boolean crosses(int[] points, Rect box, End source, End destination) {
        for (int i = 2; i < points.length; i += 2) {
            int ax = points[i - 2], ay = points[i - 1], bx = points[i], by = points[i + 1];
            if (i == 2 && box == source.box() && source.exitsAt(bx, by)) continue;
            if (i == points.length - 2 && box == destination.box() && destination.exitsAt(ax, ay)) continue;
            if (ax == bx) {
                if (ax > box.x() && ax < box.right() && Math.min(ay, by) < box.bottom() && Math.max(ay, by) > box.y()) return true;
            } else if (ay > box.y() && ay < box.bottom() && Math.min(ax, bx) < box.right() && Math.max(ax, bx) > box.x()) return true;
        }
        return false;
    }
}
