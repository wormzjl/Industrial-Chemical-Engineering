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
    void stopRepairAndStartAreAcceptedTogetherAndRunInOrderAcrossPanels() {
        var queue = new ColumnOperatorQueue();
        var ran = new ArrayList<String>();
        assertTrue(queue.offer(COLUMN, Action.STOP, () -> ran.add("Assembly Stop")));
        assertTrue(queue.offer(COLUMN, Action.REPAIR, () -> ran.add("Assembly Repair")));
        assertTrue(queue.offer(COLUMN, Action.START, () -> ran.add("DCS Start")));
        assertTrue(queue.offer(OTHER, Action.APPLY, () -> ran.add("Other Apply")));
        queue.tick(BUCKET - 1, false);
        assertTrue(ran.isEmpty());
        queue.tick(BUCKET, false);
        assertEquals(List.of("Assembly Stop", "Other Apply"), ran);
        queue.tick(BUCKET + 1, false);
        assertEquals(2, ran.size());
        queue.tick(2 * BUCKET, false);
        assertEquals(List.of("Assembly Stop", "Other Apply", "Assembly Repair"), ran);
        queue.tick(3 * BUCKET, false);
        assertEquals(List.of("Assembly Stop", "Other Apply", "Assembly Repair", "DCS Start"), ran);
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
        assertTrue(queue.offer(COLUMN, Action.REPAIR, () -> ran.add(Action.REPAIR)));
        assertTrue(queue.offer(OTHER, Action.CHECK, () -> ran.add(Action.CHECK)));
        queue.tick(BUCKET, true);
        assertEquals(List.of(Action.CHECK), ran);
        queue.tick(2 * BUCKET, false);
        queue.tick(3 * BUCKET, false);
        assertEquals(List.of(Action.CHECK, Action.STOP, Action.REPAIR), ran);
    }

    @Test
    void onlyTheLatestValidSwitchRunsBeforeTheNextOrderedAction() {
        var queue = new ColumnOperatorQueue();
        var ran = new ArrayList<String>();
        var complete = new ArrayList<Runnable>();
        queue.offerRunSwitch(COLUMN, Action.START, new ColumnOperatorQueue.RunSwitch(
                () -> { ran.add("earlier Start"); return null; },
                reason -> ran.add("earlier: " + reason), Runnable::run));
        queue.offerRunSwitch(COLUMN, Action.STOP, new ColumnOperatorQueue.RunSwitch(
                () -> { ran.add("Stop"); return null; },
                reason -> ran.add("Stop: " + reason), complete::add));
        queue.offerRunSwitch(COLUMN, Action.START, new ColumnOperatorQueue.RunSwitch(
                () -> "No data link", reason -> ran.add("latest: " + reason), Runnable::run));
        queue.offer(COLUMN, Action.REPAIR, () -> ran.add("Repair"));
        queue.offerRunSwitch(COLUMN, Action.START, new ColumnOperatorQueue.RunSwitch(
                () -> { ran.add("Start after Repair"); return null; },
                reason -> ran.add("after Repair: " + reason), Runnable::run));

        queue.tick(BUCKET - 1, false);
        assertTrue(ran.isEmpty());
        var applied = List.of("latest: No data link", "Stop", "earlier: " + ColumnOperatorQueue.SUPERSEDED);
        queue.tick(BUCKET, false);
        assertEquals(applied, ran);
        queue.tick(2 * BUCKET, false);
        assertEquals(applied, ran);
        complete.getFirst().run();
        queue.tick(3 * BUCKET, false);
        queue.tick(4 * BUCKET, false);
        assertEquals(List.of("latest: No data link", "Stop", "earlier: " + ColumnOperatorQueue.SUPERSEDED,
                "Repair", "Start after Repair"), ran);
    }

    @Test
    void consecutiveSettingsShareOneDrainAndStayInOrderAroundMaintenance() {
        var queue = new ColumnOperatorQueue();
        var applied = new ArrayList<List<Integer>>();
        var batch = new ColumnOperatorQueue.Batch<>(Integer.class, (requests, done) -> {
            applied.add(requests);
            done.run();
        });
        queue.offer(COLUMN, Action.APPLY, batch, 1);
        queue.offer(COLUMN, Action.APPLY, batch, 2);
        queue.offer(OTHER, Action.APPLY, batch, 3);
        queue.offer(COLUMN, Action.REPAIR, () -> applied.add(List.of()));
        queue.offer(COLUMN, Action.APPLY, batch, 4);
        queue.tick(BUCKET, true);
        assertTrue(applied.isEmpty());
        queue.tick(2 * BUCKET, false);
        assertEquals(List.of(List.of(1, 2), List.of(3)), applied);
        queue.tick(3 * BUCKET, false);
        queue.tick(4 * BUCKET, false);
        assertEquals(List.of(List.of(1, 2), List.of(3), List.of(), List.of(4)), applied);
    }

    @Test
    void independentSetpointsBetweenSwitchesDoNotRunTheSupersededSwitch() {
        var queue = new ColumnOperatorQueue();
        var ran = new ArrayList<String>();
        var setpoints = new ColumnOperatorQueue.Batch<>(String.class, (requests, done) -> {
            ran.addAll(requests);
            done.run();
        });
        queue.offerRunSwitch(COLUMN, Action.START, new ColumnOperatorQueue.RunSwitch(
                () -> { ran.add("Start"); return null; },
                reason -> ran.add(reason), Runnable::run));
        queue.offer(COLUMN, Action.APPLY, setpoints, "Apply setpoints");
        queue.offerRunSwitch(COLUMN, Action.STOP, new ColumnOperatorQueue.RunSwitch(
                () -> { ran.add("Stop"); return null; },
                reason -> ran.add(reason), Runnable::run));

        queue.tick(BUCKET, false);
        assertEquals(List.of("Apply setpoints", "Stop", ColumnOperatorQueue.SUPERSEDED), ran);
    }
}
