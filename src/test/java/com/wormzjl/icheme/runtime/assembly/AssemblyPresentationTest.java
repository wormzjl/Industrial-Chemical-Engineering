package com.wormzjl.icheme.runtime.assembly;

import com.wormzjl.icheme.runtime.PresentationMailbox;
import com.wormzjl.icheme.runtime.fluid.ColumnOperatorQueue;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import com.wormzjl.icheme.science.assembly.AssemblyReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.SlotReport;
import com.wormzjl.icheme.science.assembly.AssemblyReport.State;
import com.wormzjl.icheme.science.assembly.AssemblyView;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The column GUIs' sessions on the engine's buckets (batch 2026-10-26-multi-machine-framework, plan section 6; AGENTS.md
 * "Engine schedule and player-facing updates"): opening replays the stored view and walks nothing. Queued commands run
 * before the scheduled view is published, and nothing is sent without a session.
 */
class AssemblyPresentationTest {
    private record Viewer(String name, long master) {
    }

    /** Masters' stored views, the validations run and the views sent. */
    private static final class Host implements AssemblyPresentation.Host<Viewer> {
        final Map<Long, AssemblyView> views = new HashMap<>();
        final List<Long> validations = new ArrayList<>();
        final List<Map.Entry<Viewer, AssemblyView>> sent = new ArrayList<>();
        final Set<Viewer> closed = new HashSet<>();

        @Override
        public boolean valid(Viewer viewer) {
            return !closed.contains(viewer);
        }

        @Override
        public Object master(Viewer viewer) {
            return viewer.master();
        }

        @Override
        public @Nullable AssemblyView view(Viewer viewer) {
            return views.get(viewer.master());
        }

        void validate(Viewer viewer) {
            // Every validation finds the same plant.
            validations.add(viewer.master());
            views.put(viewer.master(), checked(1));
        }

        @Override
        public void send(Viewer viewer, AssemblyView view) {
            sent.add(Map.entry(viewer, view));
        }

        List<Viewer> receivers() {
            return sent.stream().map(Map.Entry::getKey).toList();
        }
    }

    private static final long COLUMN = 10, OTHER = 20, BUCKET = PresentationMailbox.PERIOD;

    private static Position target(Viewer viewer) {
        return new Position("minecraft:overworld", (int) viewer.master(), 64, 0);
    }

    private static boolean check(ColumnOperatorQueue queue, AssemblyPresentation<Viewer> presentation, Host host, Viewer viewer) {
        return queue.offer(target(viewer), ColumnOperatorQueue.Action.CHECK, () -> {
            host.validate(viewer);
            presentation.changed(viewer);
        });
    }

    /** A checked view whose detail tells validations apart. */
    private static AssemblyView checked(int n) {
        var report = new AssemblyReport(List.of(new SlotReport(ColumnBlueprint.COLUMN, State.OK, COLUMN, AssemblyReport.NONE, ""),
                new SlotReport(ColumnBlueprint.CONDENSER, State.MISSING, AssemblyReport.NONE, AssemblyReport.NONE, "run " + n)), List.of(), Set.of(), List.of(COLUMN));
        return new AssemblyView(AssemblyView.Status.CHECKED, report, AssemblyReport.NONE);
    }

    @Test
    void openingReplaysTheStoredViewAtOnceAndWalksNothing() {
        var host = new Host();
        var presentation = new AssemblyPresentation<>(host);
        var a = new Viewer("a", COLUMN);
        host.views.put(COLUMN, AssemblyView.NOT_VALIDATED);
        presentation.open(a, 5);
        assertTrue(host.sent.isEmpty());
        presentation.tick(BUCKET);
        assertEquals(List.of(Map.entry(a, AssemblyView.NOT_VALIDATED)), host.sent);
        presentation.close(a);
        host.views.put(COLUMN, checked(1));
        host.sent.clear();
        presentation.open(a, BUCKET + 5);
        assertEquals(List.of(Map.entry(a, AssemblyView.NOT_VALIDATED)), host.sent,
                "opening cannot expose a change newer than the last publication");
        assertTrue(host.validations.isEmpty());
        presentation.tick(2 * BUCKET);
        assertEquals(Map.entry(a, checked(1)), host.sent.getLast());
        // A column gone: nothing to replay.
        var gone = new Viewer("gone", OTHER);
        presentation.open(gone, 2 * BUCKET + 6);
        assertEquals(2, host.sent.size());
    }

    @Test
    void aPressWaitsForTheBucketAndEachMasterIsValidatedOncePerBucket() {
        var host = new Host();
        var presentation = new AssemblyPresentation<>(host);
        var queue = new ColumnOperatorQueue();
        var a = new Viewer("a", COLUMN);
        var b = new Viewer("b", COLUMN);
        var c = new Viewer("c", OTHER);
        host.views.put(COLUMN, AssemblyView.NOT_VALIDATED);
        host.views.put(OTHER, AssemblyView.NOT_VALIDATED);
        presentation.open(a, 1);
        presentation.open(b, 1);
        presentation.open(c, 1);
        presentation.tick(BUCKET);
        host.sent.clear();
        assertTrue(check(queue, presentation, host, a));
        assertTrue(check(queue, presentation, host, a), "another press is accepted before the engine replies");
        assertTrue(check(queue, presentation, host, b));
        queue.tick(2 * BUCKET - 1, false);
        presentation.tick(2 * BUCKET - 1);
        assertTrue(host.validations.isEmpty(), "nothing runs before the bucket");
        queue.tick(2 * BUCKET, false);
        presentation.tick(2 * BUCKET);
        assertEquals(List.of(COLUMN), host.validations, "one walk before the other command runs");
        // Both GUIs of the master get the answer; the other master's GUI, unchanged, gets nothing.
        assertEquals(List.of(a, b), host.receivers());
        assertEquals(checked(1), host.sent.get(0).getValue());
        // The next queued press runs with an equal view, and its answer still comes.
        host.sent.clear();
        host.views.put(COLUMN, checked(1));
        queue.tick(3 * BUCKET, false);
        presentation.tick(3 * BUCKET);
        assertEquals(List.of(COLUMN, COLUMN), host.validations);
        assertTrue(host.receivers().containsAll(List.of(a, b)));
        queue.tick(4 * BUCKET, false);
        presentation.tick(4 * BUCKET);
        assertEquals(List.of(COLUMN, COLUMN, COLUMN), host.validations);
    }

    @Test
    void aChangedViewReachesOpenSessionsOnlyAndClosingEndsTheSession() {
        var host = new Host();
        var presentation = new AssemblyPresentation<>(host);
        var queue = new ColumnOperatorQueue();
        var a = new Viewer("a", COLUMN);
        var b = new Viewer("b", COLUMN);
        host.views.put(COLUMN, checked(7));
        presentation.open(a, 1);
        presentation.open(b, 1);
        host.sent.clear();
        presentation.close(b);
        assertEquals(1, presentation.sessions());
        // A revert changes the stored view: the open session gets it on the bucket, not before.
        host.views.put(COLUMN, AssemblyView.NOT_VALIDATED);
        assertTrue(host.sent.isEmpty());
        presentation.tick(BUCKET);
        assertEquals(List.of(Map.entry(a, AssemblyView.NOT_VALIDATED)), host.sent);
        // A session no longer valid (the player walked away) is dropped at its bucket; the press it queued still runs
        // (owner decision 2026-10-28: closing ends the subscription, not the input), and nothing is sent to it.
        host.sent.clear();
        assertTrue(check(queue, presentation, host, a));
        host.closed.add(a);
        queue.tick(2 * BUCKET, false);
        presentation.tick(2 * BUCKET);
        assertTrue(host.sent.isEmpty());
        assertEquals(List.of(COLUMN), host.validations);
        assertEquals(0, presentation.sessions());
        // With no session, nothing is sent, whatever changes.
        host.views.put(COLUMN, checked(9));
        presentation.tick(3 * BUCKET);
        assertTrue(host.sent.isEmpty());
    }

    /**
     * An Operation action runs on the bucket. Every open GUI of its master receives the snapshot, even if equal.
     */
    @Test
    void anOperationCommandRunsOnTheBucketAndAnswersEveryGuiOfItsColumn() {
        var host = new Host();
        var presentation = new AssemblyPresentation<>(host);
        var queue = new ColumnOperatorQueue();
        var a = new Viewer("a", COLUMN);
        var b = new Viewer("b", COLUMN);
        var c = new Viewer("c", OTHER);
        host.views.put(COLUMN, checked(1));
        host.views.put(OTHER, checked(1));
        for (var v : List.of(a, b, c)) presentation.open(v, 1);
        presentation.tick(BUCKET);
        host.sent.clear();
        var ran = new ArrayList<Viewer>();
        assertTrue(queue.offer(target(a), ColumnOperatorQueue.Action.APPLY, () -> {
            ran.add(a);
            presentation.changed(a);
        }));
        queue.tick(2 * BUCKET - 1, false);
        presentation.tick(2 * BUCKET - 1);
        assertTrue(ran.isEmpty(), "nothing runs before the bucket");
        queue.tick(2 * BUCKET, false);
        presentation.tick(2 * BUCKET);
        assertEquals(List.of(a), ran);
        assertEquals(List.of(a, b), host.receivers(), "the column's GUIs get the answer, the other column's none");
        assertTrue(host.validations.isEmpty(), "a command walks nothing");
    }
}
