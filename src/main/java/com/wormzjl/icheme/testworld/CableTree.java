package com.wormzjl.icheme.testworld;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The control yard's data cable through a set of sockets, as a player lays one with branches: a tree. The first socket starts
 * it; each step joins the socket nearest to the cable laid so far by the shortest run of free cells from any of its cells, so
 * no leg is walled in by an earlier one (a chain from socket to socket is). The search that decides a socket is reachable is
 * the one that lays it, preferring fewer bends and straighter socket approaches among equally short branches.
 * A socket no free run reaches is left out. A socket's cell is entered whether or not it
 * is free (it may hold a cable already); a socket's front cell (the device its face joins) never carries the cable. Pure:
 * cells and a predicate, no level.
 */
public final class CableTree {
    private CableTree() {}

    /** A socket: the cable's cell and the cell its face joins (the device's). */
    public record Socket(BlockPos cell, BlockPos front) {}

    /**
     * The cable: the indices of the sockets it joins, in the order joined; each cell's links to its neighbours on the cable.
     */
    public record Plan(List<Integer> joined, Map<BlockPos, Set<Direction>> links) {
        public Set<BlockPos> cells() {
            return links.keySet();
        }
    }

    /** The cable through {@code sockets}, the first first, over the cells {@code free} allows. */
    public static Plan plan(List<Socket> sockets, Predicate<BlockPos> free) {
        var links = new LinkedHashMap<BlockPos, Set<Direction>>();
        var joined = new ArrayList<Integer>();
        if (sockets.isEmpty()) return new Plan(joined, links);
        var fronts = new HashSet<BlockPos>();
        var socketFaces = new HashMap<BlockPos, Set<Direction>>();
        for (var socket : sockets) {
            fronts.add(socket.front());
            var step = socket.front().subtract(socket.cell());
            var face = Direction.fromDelta(step.getX(), step.getY(), step.getZ());
            if (face != null) socketFaces.computeIfAbsent(socket.cell(), c -> EnumSet.noneOf(Direction.class)).add(face);
        }
        var targets = new HashMap<BlockPos, List<Integer>>();
        for (int i = 1; i < sockets.size(); i++) targets.computeIfAbsent(sockets.get(i).cell(), k -> new ArrayList<>()).add(i);
        joined.add(0);
        links.put(sockets.getFirst().cell(), EnumSet.noneOf(Direction.class));
        // Sockets on the first socket's cell join at once.
        var first = targets.remove(sockets.getFirst().cell());
        if (first != null) joined.addAll(first);
        while (!targets.isEmpty()) {
            var run = shortestRun(links.keySet(), targets.keySet(), socketFaces,
                    cell -> !fronts.contains(cell) && (targets.containsKey(cell) || free.test(cell)));
            if (run == null) break;
            for (int k = run.size() - 1; k > 0; k--) {
                var c = run.get(k);
                var step = run.get(k - 1).subtract(c);
                var d = Direction.fromDelta(step.getX(), step.getY(), step.getZ());
                links.computeIfAbsent(c, x -> EnumSet.noneOf(Direction.class)).add(d);
                links.computeIfAbsent(run.get(k - 1), x -> EnumSet.noneOf(Direction.class)).add(d.getOpposite());
            }
            joined.addAll(targets.remove(run.getLast()));
        }
        return new Plan(List.copyOf(joined), links);
    }

    private static final int BEND_COST = 3, SOCKET_BEND_COST = 4;
    private record Step(BlockPos cell, @Nullable Direction heading, int cost, @Nullable Step previous) {}

    /**
     * Search by distance, keeping the best route per arrival direction at each cell.
     * Socket faces point from the cable cell toward the device at both ends.
     */
    static @Nullable List<BlockPos> shortestRun(
            Set<BlockPos> sources, Set<BlockPos> targets, Map<BlockPos, Set<Direction>> socketFaces,
            Predicate<BlockPos> admitted) {
        var visited = new HashSet<>(sources);
        var frontier = new ArrayList<Step>();
        for (var cell : sources) {
            if (targets.contains(cell)) return new ArrayList<>(List.of(cell));
            frontier.add(new Step(cell, null, 0, null));
        }
        var directions = Direction.values();
        while (!frontier.isEmpty()) {
            var layer = new LinkedHashMap<BlockPos, EnumMap<Direction, Step>>();
            for (var step : frontier) {
                for (var direction : directions) {
                    var next = step.cell.relative(direction);
                    if (visited.contains(next)) continue;
                    var arrivals = layer.get(next);
                    if (arrivals == null) {
                        if (!admitted.test(next)) {
                            visited.add(next);
                            continue;
                        }
                        arrivals = new EnumMap<>(Direction.class);
                        layer.put(next, arrivals);
                    }
                    int cost = step.cost;
                    if (step.heading == null) cost += socketBend(socketFaces.get(step.cell), direction.getOpposite());
                    else if (step.heading != direction) cost += BEND_COST;
                    var previous = arrivals.get(direction);
                    if (previous == null || cost < previous.cost) arrivals.put(direction, new Step(next, direction, cost, step));
                }
            }
            visited.addAll(layer.keySet());
            frontier.clear();
            Step best = null;
            int bestCost = Integer.MAX_VALUE;
            for (var entry : layer.entrySet()) {
                if (!targets.contains(entry.getKey())) {
                    frontier.addAll(entry.getValue().values());
                    continue;
                }
                // Finish the whole shortest layer. Each endpoint can add one tie-break point to a bend.
                for (var step : entry.getValue().values()) {
                    int cost = step.cost + socketBend(socketFaces.get(step.cell), step.heading);
                    if (cost < bestCost) {
                        best = step;
                        bestCost = cost;
                    }
                }
            }
            if (best != null) {
                var run = new ArrayList<BlockPos>();
                for (var step = best; step != null; step = step.previous) run.addFirst(step.cell);
                return run;
            }
        }
        return null;
    }

    private static int socketBend(@Nullable Set<Direction> faces, Direction direction) {
        return faces == null || faces.contains(direction) ? 0 : SOCKET_BEND_COST;
    }
}
