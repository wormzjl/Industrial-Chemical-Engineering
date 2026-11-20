package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.PresentationMailbox;
import com.wormzjl.icheme.runtime.fluid.ColumnOperatorQueue.Action;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ColumnOperatorQueueTest {
    private static final long BUCKET = PresentationMailbox.PERIOD;
    private static final Position COLUMN = new Position("minecraft:overworld", 0, 64, 0);
    private static final Position OTHER = new Position("minecraft:the_nether", 0, 64, 0);

    @Test
    void stopCleanAndStartAreAcceptedTogetherAndRunInOrderAcrossPanels() {
        var queue = new ColumnOperatorQueue();
        var ran = new ArrayList<String>();
        assertTrue(queue.offer(COLUMN, Action.STOP, () -> ran.add("Assembly Stop")));
        assertTrue(queue.offer(COLUMN, Action.CLEAN, () -> ran.add("Assembly Clean")));
        assertTrue(queue.offer(COLUMN, Action.START, () -> ran.add("DCS Start")));
        assertTrue(queue.offer(OTHER, Action.APPLY, () -> ran.add("Other Apply")));
        queue.tick(BUCKET - 1, false);
        assertTrue(ran.isEmpty());
        queue.tick(BUCKET, false);
        assertEquals(List.of("Assembly Stop", "Other Apply"), ran);
        queue.tick(BUCKET + 1, false);
        assertEquals(2, ran.size());
        queue.tick(2 * BUCKET, false);
        assertEquals(List.of("Assembly Stop", "Other Apply", "Assembly Clean"), ran);
        queue.tick(3 * BUCKET, false);
        assertEquals(List.of("Assembly Stop", "Other Apply", "Assembly Clean", "DCS Start"), ran);
    }

    @Test
    void anUnfinishedCommandFencesOnlyItsTargetUntilItCompletes() {
        var queue = new ColumnOperatorQueue();
        var transitions = new ArrayList<Runnable>();
        var ran = new ArrayList<Action>();
        assertTrue(queue.offer(COLUMN, Action.STOP, transitions::add));
        assertTrue(queue.offer(COLUMN, Action.REPAIR, done -> {
            ran.add(Action.REPAIR);
            transitions.add(done);
        }));
        assertTrue(queue.offer(COLUMN, Action.START, () -> ran.add(Action.START)));
        assertTrue(queue.offer(OTHER, Action.APPLY, () -> ran.add(Action.APPLY)));
        queue.tick(BUCKET, false);
        queue.tick(2 * BUCKET, false);
        assertEquals(List.of(Action.APPLY), ran);

        transitions.getFirst().run();
        queue.tick(3 * BUCKET, false);
        transitions.getFirst().run(); // A late duplicate from Stop cannot release Repair.
        queue.tick(4 * BUCKET, false);
        assertEquals(List.of(Action.APPLY, Action.REPAIR), ran);

        transitions.getLast().run();
        queue.tick(5 * BUCKET, false);
        assertEquals(List.of(Action.APPLY, Action.REPAIR, Action.START), ran);
    }

    @Test
    void aPropertyHoldPreservesPendingOperatorCommandsAndDoesNotBlockAnIndependentCheck() {
        var queue = new ColumnOperatorQueue();
        var ran = new ArrayList<Action>();
        assertTrue(queue.offer(COLUMN, Action.STOP, () -> ran.add(Action.STOP)));
        assertTrue(queue.offer(COLUMN, Action.CLEAN, () -> ran.add(Action.CLEAN)));
        assertTrue(queue.offer(OTHER, Action.CHECK, () -> ran.add(Action.CHECK)));
        queue.tick(BUCKET, true);
        assertEquals(List.of(Action.CHECK), ran);
        queue.tick(2 * BUCKET, false);
        queue.tick(3 * BUCKET, false);
        assertEquals(List.of(Action.CHECK, Action.STOP, Action.CLEAN), ran);
    }
}
