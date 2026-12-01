package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.NORTH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wormzjl.icheme.science.fluid.network.PassiveIntervalSolver;
import com.wormzjl.icheme.science.fluid.network.PassiveNetwork;
import com.wormzjl.icheme.science.fluid.network.ShaftPlan;
import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * The controllers' hook at the engine's decision points (batch 2026-12-01-control-system, brief 4 step 3), on the event path
 * world's real coordinator: a line from a generator through a pipe into a void, with a controllers' hook and a shaft trains'
 * hook that only record when they run. The control box itself needs the world authority, which no unit test builds.
 */
class ControlDecisionPointTest {
    @Test
    void theControllersDecideAtEveryDecisionPointBeforeTheShaftTrainsAndRightAfterEachCommit() {
        var w = new EventPathWorld();
        w.runTo(100);
        var order = new ArrayList<Character>();
        var seen = new HashSet<Long>();
        long[] pipe = {0};
        w.coordinator.shafts(new IslandCoordinator.Shafts() {
            public Map<Long, ShaftPlan> plans(long island, PassiveNetwork graph) { return Map.of(); }
            public void booked(long island, PassiveNetwork graph, long start, long end, PassiveIntervalSolver.Result result) {}
            public void decide() { order.add('S'); }
        });
        w.coordinator.controlDecisions(() -> {
            order.add('C');
            Long island = pipe[0] == 0 ? null : w.registry.owner(pipe[0]);
            if (island != null && w.coordinator.islands.containsKey(island)) seen.add(w.coordinator.committedTick(island));
        });
        w.place(0, 0, 0, Kind.GENERATOR, NORTH);
        pipe[0] = w.place(0, 0, -1, Kind.PIPE, NORTH);
        w.place(0, 0, -2, Kind.VOID, NORTH);
        var committed = new TreeSet<Long>();
        while (w.ledger.onlineTick() < 1100) {
            w.tick();
            Long island = w.registry.owner(pipe[0]);
            if (island != null && w.coordinator.islands.containsKey(island)) committed.add(w.coordinator.committedTick(island));
        }
        w.assertKeptUp("a line under a controllers' hook");
        assertTrue(committed.size() > 3, "the island commits: " + committed);
        assertTrue(seen.containsAll(committed), "every commit is seen by a decision in its tick: committed " + committed + ", seen " + seen);
        for (int i = 0; i < order.size(); i++)
            if (order.get(i) == 'S') assertEquals('C', order.get(i - 1), "the controllers decide before the shaft trains at " + i);
        assertEquals(order.stream().filter(c -> c == 'C').count(), order.stream().filter(c -> c == 'S').count());
    }
}
