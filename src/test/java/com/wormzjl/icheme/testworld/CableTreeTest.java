package com.wormzjl.icheme.testworld;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The control yard's cable as a tree ({@link CableTree}): every socket a free run reaches is joined, from any cell of the cable
 * laid so far; the search that decides a socket is the one that lays it; a socket's front cell never carries the cable.
 */
final class CableTreeTest {
    /** A 9 by 4 by 12 box of air above y 0, less {@code blocked}. */
    private static Predicate<BlockPos> box(Set<BlockPos> blocked) {
        return c -> c.getX() >= 0 && c.getX() < 9 && c.getY() >= 0 && c.getY() < 4 && c.getZ() >= 0 && c.getZ() < 12 && !blocked.contains(c);
    }

    private static void connected(CableTree.Plan plan) {
        // Every link has its partner, and the cable is one piece.
        for (var e : plan.links().entrySet())
            for (var d : e.getValue()) assertTrue(plan.links().getOrDefault(e.getKey().relative(d), Set.of()).contains(d.getOpposite()), "a link with no partner at " + e.getKey());
        var seen = new HashSet<BlockPos>();
        var queue = new java.util.ArrayDeque<BlockPos>();
        queue.add(plan.links().keySet().iterator().next());
        while (!queue.isEmpty()) {
            var c = queue.removeFirst();
            if (!seen.add(c)) continue;
            for (var d : plan.links().get(c)) queue.add(c.relative(d));
        }
        assertEquals(plan.cells(), seen, "the cable is one piece");
    }

    @Test
    void twoSocketsTwoCellsApartAroundTheValveBetweenThem() {
        // Example 4's sockets: west of the valves at (5, 0, 8) and (7, 0, 8), at (4, 0, 8) and (6, 0, 8); the valves and their
        // line's pipes are blocked.
        var blocked = new HashSet<BlockPos>();
        for (int z = 1; z <= 9; z++) blocked.add(new BlockPos(7, 0, z));
        for (int z = 5; z <= 9; z++) blocked.add(new BlockPos(5, 0, z));
        blocked.add(new BlockPos(6, 0, 5));
        var a = new CableTree.Socket(new BlockPos(4, 0, 8), new BlockPos(5, 0, 8));
        var b = new CableTree.Socket(new BlockPos(6, 0, 8), new BlockPos(7, 0, 8));
        var plan = CableTree.plan(List.of(a, b), box(blocked));
        assertEquals(List.of(0, 1), plan.joined());
        assertTrue(plan.cells().containsAll(List.of(a.cell(), b.cell())));
        assertFalse(plan.cells().contains(a.front()) || plan.cells().contains(b.front()), "no cable through a valve");
        connected(plan);
    }

    @Test
    void aRunMayEndAtASocketWhoseFrontAnotherSocketAlsoFronts() {
        // Two sockets on either side of one device cell (2, 0, 2): both front it; each is still joined.
        var device = new BlockPos(2, 0, 2);
        var a = new CableTree.Socket(new BlockPos(1, 0, 2), device);
        var b = new CableTree.Socket(new BlockPos(3, 0, 2), device);
        var c = new CableTree.Socket(new BlockPos(6, 0, 6), new BlockPos(6, 0, 7));
        var plan = CableTree.plan(List.of(c, a, b), box(Set.of(device)));
        assertEquals(Set.of(0, 1, 2), Set.copyOf(plan.joined()));
        assertFalse(plan.cells().contains(device));
        connected(plan);
    }

    @Test
    void aLaterSocketBranchesFromTheCableInsteadOfBeingWalledInByIt() {
        // A chain from socket to socket walls in (4, 0, 8): the first leg passes round it. The tree joins it from any cell.
        var blocked = new HashSet<BlockPos>();
        for (int z = 0; z < 12; z++) blocked.add(new BlockPos(3, 0, z));
        for (int z = 0; z < 12; z++) for (int y = 1; y < 4; y++) blocked.add(new BlockPos(3, y, z));
        blocked.add(new BlockPos(5, 0, 8));
        var station = new CableTree.Socket(new BlockPos(4, 0, 11), new BlockPos(3, 0, 11));
        var walled = new CableTree.Socket(new BlockPos(4, 0, 8), new BlockPos(5, 0, 8));
        var far = new CableTree.Socket(new BlockPos(4, 0, 2), new BlockPos(4, 0, 1));
        var plan = CableTree.plan(List.of(station, far, walled), box(blocked));
        assertEquals(Set.of(0, 1, 2), Set.copyOf(plan.joined()));
        connected(plan);
    }

    @Test
    void aSocketNoFreeRunReachesIsLeftOutAndTheRestJoined() {
        // (1, 0, 5) shut in by blocks on every side but its own front.
        var shut = new BlockPos(1, 0, 5);
        var blocked = new HashSet<BlockPos>();
        for (var d : Direction.values()) blocked.add(shut.relative(d));
        var a = new CableTree.Socket(new BlockPos(6, 0, 6), new BlockPos(6, 0, 7));
        var b = new CableTree.Socket(shut, shut.west());
        var c = new CableTree.Socket(new BlockPos(6, 0, 2), new BlockPos(6, 0, 1));
        var plan = CableTree.plan(List.of(a, b, c), box(blocked));
        assertEquals(List.of(0, 2), plan.joined());
        assertFalse(plan.cells().contains(shut));
        connected(plan);
    }

    @Test
    void equalLengthBranchesFavorStraightSocketApproaches() {
        var from = new BlockPos(1, 0, 1);
        var to = new BlockPos(4, 0, 3);
        var first = new CableTree.Socket(from, from.west());
        var second = new CableTree.Socket(to, to.south());
        var plan = CableTree.plan(List.of(first, second), box(Set.of(to)));

        assertEquals(List.of(0, 1), plan.joined());
        assertEquals(Set.of(from, from.east(), from.east(2), from.east(3), to.north(), to), plan.cells());
        assertEquals(Set.of(Direction.EAST), plan.links().get(from));
        assertEquals(Set.of(Direction.NORTH), plan.links().get(to));
        connected(plan);
    }

    @Test
    void aShorterBranchStillJoinsBeforeACompletelyStraightBranch() {
        var from = new BlockPos(2, 0, 2);
        var near = new BlockPos(2, 0, 3);
        var far = new BlockPos(5, 0, 2);
        var plan = CableTree.plan(List.of(new CableTree.Socket(from, from.west()),
                new CableTree.Socket(far, far.east()), new CableTree.Socket(near, near.east())), box(Set.of()));

        assertEquals(List.of(0, 2, 1), plan.joined());
        connected(plan);
    }
}
