package com.wormzjl.icheme.testworld;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The control yard's data cable through a set of sockets, as a player lays one with branches: a tree. The first socket starts
 * it; each step joins the socket nearest to the cable laid so far by the shortest run of free cells from any of its cells, so
 * no leg is walled in by an earlier one (a chain from socket to socket is). The search that decides a socket is reachable is
 * the one that lays it, preferring fewer bends and straighter socket approaches among equally short branches.
 * A socket no free run reaches is left out. A socket's cell is entered whether or not it
 * is free (it may hold a cable already); a socket's front cell (the device its face joins) never carries the cable. Pure:
 * cells and a predicate, no level.
 *
 * <p>A cable that lies already is one piece with every socket on it (batch 2026-12-23-test-world-hydroprocessing, P7): a run
 * ends at any of its cells, and what it joins is joined. No cell takes more than {@link #JOINTS} joints, its sockets' among
 * them: a unit's station branched a fifth from the cell where the unit's own controls met.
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

    /** The joints a cable block takes at most ({@link com.wormzjl.icheme.runtime.control.DataBus.Cable}). */
    static final int JOINTS = 4;

    /** The cable through {@code sockets}, the first first, over the cells {@code free} allows; no cable lies there yet. */
    public static Plan plan(List<Socket> sockets, Predicate<BlockPos> free) {
        return plan(sockets, free, cell -> Set.of());
    }

    /** {@link #plan(List, Predicate)} where cables lie: {@code laid} gives the joints of the cable at a cell, none where there is none. */
    public static Plan plan(List<Socket> sockets, Predicate<BlockPos> free, Function<BlockPos, Set<Direction>> laid) {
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
        BiPredicate<BlockPos, Direction> takes = (cell, d) -> {
            var joints = EnumSet.of(d);
            joints.addAll(laid.apply(cell));
            joints.addAll(socketFaces.getOrDefault(cell, Set.of()));
            joints.addAll(links.getOrDefault(cell, Set.of()));
            return joints.size() <= JOINTS;
        };
        joined.add(0);
        links.put(sockets.getFirst().cell(), EnumSet.noneOf(Direction.class));
        // Sockets on the first socket's cell, or on the cable that lies there, join at once.
        var tree = new LinkedHashSet<BlockPos>();
        join(sockets.getFirst().cell(), laid, tree, targets, joined, links);
        while (!targets.isEmpty()) {
            // A socket's cell, and every cell of the cable that lies through it.
            var goals = new HashSet<BlockPos>();
            for (var cell : targets.keySet()) if (!goals.contains(cell)) goals.addAll(piece(cell, laid));
            var run = shortestRun(tree, goals, socketFaces, cell -> !fronts.contains(cell) && (goals.contains(cell) || free.test(cell)), takes);
            if (run == null) break;
            for (int k = run.size() - 1; k > 0; k--) {
                var c = run.get(k);
                var step = run.get(k - 1).subtract(c);
                var d = Direction.fromDelta(step.getX(), step.getY(), step.getZ());
                links.computeIfAbsent(c, x -> EnumSet.noneOf(Direction.class)).add(d);
                links.computeIfAbsent(run.get(k - 1), x -> EnumSet.noneOf(Direction.class)).add(d.getOpposite());
            }
            tree.addAll(run);
            join(run.getLast(), laid, tree, targets, joined, links);
        }
        return new Plan(List.copyOf(joined), links);
    }

    /** The cable that lies at {@code cell} joined to {@code tree}, with the sockets of {@code targets} on it; {@code cell} alone where none lies. */
    private static void join(BlockPos cell, Function<BlockPos, Set<Direction>> laid, Set<BlockPos> tree, Map<BlockPos, List<Integer>> targets, List<Integer> joined, Map<BlockPos, Set<Direction>> links) {
        for (var at : piece(cell, laid)) {
            tree.add(at);
            var sockets = targets.remove(at);
            if (sockets == null) continue;
            joined.addAll(sockets);
            links.computeIfAbsent(at, x -> EnumSet.noneOf(Direction.class));
        }
    }

    /** The cells of the cable that lies at {@code cell}, itself first: those whose joints meet. */
    private static Set<BlockPos> piece(BlockPos cell, Function<BlockPos, Set<Direction>> laid) {
        var seen = new LinkedHashSet<BlockPos>();
        var open = new ArrayDeque<BlockPos>();
        seen.add(cell);
        open.add(cell);
        while (!open.isEmpty()) {
            var at = open.removeFirst();
            for (var d : laid.apply(at)) {
                var next = at.relative(d);
                if (!seen.contains(next) && laid.apply(next).contains(d.getOpposite())) {
                    seen.add(next);
                    open.add(next);
                }
            }
        }
        return seen;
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
        return shortestRun(sources, targets, socketFaces, admitted, (cell, d) -> true);
    }

    /** {@link #shortestRun(Set, Set, Map, Predicate)} from a source, and into a target, only by a face where {@code takes} lets its cable take a joint. */
    static @Nullable List<BlockPos> shortestRun(
            Set<BlockPos> sources, Set<BlockPos> targets, Map<BlockPos, Set<Direction>> socketFaces,
            Predicate<BlockPos> admitted, BiPredicate<BlockPos, Direction> takes) {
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
                    if (step.heading == null && !takes.test(step.cell, direction) || targets.contains(next) && !takes.test(next, direction.getOpposite())) continue;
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
