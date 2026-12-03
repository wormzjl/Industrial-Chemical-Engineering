package com.wormzjl.icheme.testworld;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.ArrayDeque;
import java.util.ArrayList;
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
 * the one that lays it: a socket no free run reaches is left out, never a fault. A socket's cell is entered whether or not it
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
        for (var s : sockets) fronts.add(s.front());
        var targets = new HashMap<BlockPos, List<Integer>>();
        for (int i = 1; i < sockets.size(); i++) targets.computeIfAbsent(sockets.get(i).cell(), k -> new ArrayList<>()).add(i);
        joined.add(0);
        links.put(sockets.getFirst().cell(), EnumSet.noneOf(Direction.class));
        // Sockets on the first socket's cell join at once.
        var first = targets.remove(sockets.getFirst().cell());
        if (first != null) joined.addAll(first);
        while (!targets.isEmpty()) {
            var previous = new HashMap<BlockPos, BlockPos>();
            var queue = new ArrayDeque<BlockPos>();
            for (var c : links.keySet()) {
                previous.put(c, c);
                queue.add(c);
            }
            BlockPos found = null;
            while (!queue.isEmpty() && found == null) {
                var cell = queue.removeFirst();
                for (var d : Direction.values()) {
                    var next = cell.relative(d);
                    if (previous.containsKey(next) || fronts.contains(next)) continue;
                    boolean target = targets.containsKey(next);
                    if (!target && !free.test(next)) continue;
                    previous.put(next, cell);
                    if (target) {
                        found = next;
                        break;
                    }
                    queue.addLast(next);
                }
            }
            if (found == null) break;
            // The run back to the cable (the search never passes a socket's cell: it stops at the first it reaches).
            var run = new ArrayList<BlockPos>();
            for (var c = found; !links.containsKey(c); c = previous.get(c)) run.add(c);
            run.add(previous.get(run.getLast()));
            for (int k = 0; k + 1 < run.size(); k++) {
                var c = run.get(k);
                var step = run.get(k + 1).subtract(c);
                var d = Direction.fromDelta(step.getX(), step.getY(), step.getZ());
                links.computeIfAbsent(c, x -> EnumSet.noneOf(Direction.class)).add(d);
                links.computeIfAbsent(run.get(k + 1), x -> EnumSet.noneOf(Direction.class)).add(d.getOpposite());
            }
            joined.addAll(targets.remove(found));
        }
        return new Plan(List.copyOf(joined), links);
    }
}
