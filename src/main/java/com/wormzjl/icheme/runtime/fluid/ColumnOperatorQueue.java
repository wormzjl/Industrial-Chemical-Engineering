package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.PresentationMailbox;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;

/** The owner thread's column commands, in arrival order at each physical column across Assembly and DCS. */
public final class ColumnOperatorQueue {
    public enum Action { START, STOP, APPLY, CLEAN, CHECK }

    private static final int MAX_PENDING = 256;
    private record Request(Action kind, Runnable action) {}

    private final LinkedHashMap<Position, ArrayDeque<Request>> columns = new LinkedHashMap<>();
    private int pending;

    public boolean offer(Position master, Action kind, Runnable action) {
        if (pending == MAX_PENDING) return false;
        columns.computeIfAbsent(master, ignored -> new ArrayDeque<>()).addLast(new Request(kind, action));
        pending++;
        return true;
    }

    /**
     * Dispatches after the topology and cleaning drains. Give a column's ledger and wear events a turn before the
     * next operator action runs. In a property hold those events cannot commit, so process requests stay queued.
     */
    public void tick(long onlineTick, boolean propertyHold) {
        if (pending == 0 || onlineTick % PresentationMailbox.PERIOD != 0) return;
        var entries = columns.entrySet().iterator();
        while (entries.hasNext()) {
            var commands = entries.next().getValue();
            if (propertyHold && commands.getFirst().kind() != Action.CHECK) continue;
            var request = commands.removeFirst();
            pending--;
            if (commands.isEmpty()) entries.remove();
            request.action().run();
        }
    }
}
