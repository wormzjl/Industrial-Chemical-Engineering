package com.wormzjl.icheme.client.gui.flowsheet;

import com.google.gson.JsonObject;
import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Edits a drawn stream's route while keeping its physical or simulator ports fixed. */
public final class StreamRoutes {
    private StreamRoutes() {}

    static List<Flowsheet.Point> withPills(Flowsheet.Stream stream, SheetLayout.@Nullable Line line) {
        if (line == null) return stream.route();
        var route = new ArrayList<>(stream.route());
        boolean bothOnOne = stream.from() == null && stream.to() == null && route.size() == 1;
        if (stream.from() == null && route.isEmpty() && line.start() != null) {
            route.add(new Flowsheet.Point(line.start().x(), line.start().y()));
        }
        if (stream.to() == null && (route.isEmpty() || stream.from() == null && route.size() == 1 && !bothOnOne)
                && line.end() != null) {
            route.add(new Flowsheet.Point(line.end().x(), line.end().y()));
        }
        return route;
    }

    public static @Nullable List<Flowsheet.Point> movePill(SheetLayout.Line line, boolean start, int x, int y) {
        var pill = start ? line.start() : line.end();
        if (pill == null || pill.lost()) return null;
        var route = new ArrayList<>(withPills(line.stream(), line));
        int at = start || route.size() == 1 ? 0 : route.size() - 1;
        route.set(at, new Flowsheet.Point(x, y, route.get(at).unknown()));
        return List.copyOf(route);
    }

    public static @Nullable List<Flowsheet.Point> moveSegment(SheetLayout.Line line, int segment, int dx, int dy,
                                                             int @Nullable [] from) {
        int[] points = from != null ? from : line.points();
        int count = points.length / 2;
        if (segment < 0 || segment >= count - 1) return null;
        var corners = new ArrayList<int[]>();
        for (int i = 0; i < count; i++) {
            boolean moved = i == segment || i == segment + 1;
            var point = new int[]{points[2 * i], points[2 * i + 1]};
            if (moved && i == 0) corners.add(point);
            corners.add(moved ? new int[]{point[0] + dx, point[1] + dy} : point);
            if (moved && i == count - 1) corners.add(point);
        }
        var stream = line.stream();
        var old = withPills(stream, line);
        var route = new ArrayList<Flowsheet.Point>();
        if (stream.from() == null && !old.isEmpty()) route.add(old.getFirst());
        for (int i = 1; i < corners.size() - 1; i++) {
            int at = route.size();
            var kept = at < old.size() ? old.get(at).unknown() : new JsonObject();
            route.add(new Flowsheet.Point(corners.get(i)[0], corners.get(i)[1], kept));
        }
        if (stream.to() == null && !old.isEmpty()) route.add(old.getLast());
        return List.copyOf(route);
    }
}
