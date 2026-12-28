package com.wormzjl.icheme.runtime.fluid;

import static com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Direction.EAST;
import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.science.fluid.topology.TopologyCompiler.Kind;
import org.junit.jupiter.api.Test;

/**
 * What a held network's meters read and what waits for it (batch 2026-12-25-amine-absorption, HOLD_CONTAINMENT_PLAN.md section 3): a hold is the
 * simulator's, so its last committed interval stands until it solves again, and what reads its bookings waits while it is retried.
 */
class HeldReadingsTest {
    /** Nitrogen at 2 bar through a pipe to 1 atm, and the pipe. */
    private static long line(EventPathWorld w) {
        var n2 = EventPathWorld.nitrogen().composition();
        w.place(0, 64, 0, Kind.GENERATOR, EAST, new FluidDeviceSpec(1, 298.15, 200000, n2), .05);
        long pipe = w.place(1, 64, 0, Kind.PIPE, EAST, .05);
        w.place(2, 64, 0, Kind.VOID, EAST, new FluidDeviceSpec(1, 298.15, 101325, n2), .05);
        return pipe;
    }

    @Test
    void aHeldNetworksMeterKeepsItsLastReadingAndMovesAgainWithItsNextSolve() {
        var w = new EventPathWorld();
        long pipe = line(w);
        while (w.registry.pipeReading(pipe) == null && w.ledger.onlineTick() < 1000) w.tick();
        var read = w.registry.pipeReading(pipe);
        assertNotNull(read);
        assertTrue(read.flowing() && read.massFlow() > 0, "the line runs: " + read);
        long island = w.registry.owner(pipe);
        assertFalse(w.coordinator.held(island));
        w.failing.add(island);
        w.runTo(w.ledger.onlineTick() + 600);
        assertTrue(w.coordinator.held(island), w.coordinator.observe(island).status());
        long stands = w.coordinator.observe(island).clock().committedTick();
        assertEquals(read, w.registry.pipeReading(pipe), "a hold is no event in the plant");
        assertEquals(stands, w.coordinator.presentation(island).clock().committedTick(), "and the reading's tick stands");
        // It is late, not stopped: what reads its bookings waits at its tick.
        assertFalse(w.coordinator.unsolvable(island));
        assertTrue(w.coordinator.through(island, stands) && w.coordinator.reached(island, stands));
        assertFalse(w.coordinator.through(island, stands + 1) || w.coordinator.reached(island, stands + 1));
        w.failing.clear();
        for (long end = w.ledger.onlineTick() + 5000; w.coordinator.held(island) && w.ledger.onlineTick() < end; ) w.tick();
        assertFalse(w.coordinator.held(island), "the retry passes");
        assertTrue(w.coordinator.observe(island).clock().committedTick() > stands);
        assertNotNull(w.registry.pipeReading(pipe));
    }

    @Test
    void whatReadsAHoldNoRetryPassesRunsOnPastIt() {
        var w = new EventPathWorld();
        long pipe = line(w);
        while (w.registry.pipeReading(pipe) == null && w.ledger.onlineTick() < 1000) w.tick();
        long island = w.registry.owner(pipe);
        w.failing.add(island);
        for (long end = w.ledger.onlineTick() + 10_000; !w.coordinator.unsolvable(island) && w.ledger.onlineTick() < end; ) w.tick();
        assertTrue(w.coordinator.unsolvable(island), w.coordinator.observe(island).status());
        long stands = w.coordinator.observe(island).clock().committedTick();
        assertTrue(w.coordinator.through(island, stands + 1000) && w.coordinator.reached(island, stands + 1000));
        // Its retries go on; the first that passes makes it late again.
        w.failing.clear();
        for (long end = w.ledger.onlineTick() + 10_000; w.coordinator.held(island) && w.ledger.onlineTick() < end; ) w.tick();
        assertFalse(w.coordinator.held(island), "a later retry passes");
        assertFalse(w.coordinator.through(island, w.ledger.onlineTick() + 1000));
    }

    @Test
    void aNetworkThatNeverSolvedReadsNothing() {
        var w = new EventPathWorld();
        long pipe = line(w);
        w.beforeSolves = () -> {
            Long island = w.registry.owner(pipe);
            if (island != null) w.failing.add(island);
        };
        w.runTo(600);
        Long island = w.registry.owner(pipe);
        assertNotNull(island);
        assertTrue(w.coordinator.held(island), w.coordinator.observe(island).status());
        assertNull(w.registry.pipeReading(pipe), "no reading: a program's tag is bad and its permissive stays off");
    }
}
