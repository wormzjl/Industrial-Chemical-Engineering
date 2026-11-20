package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.PresentationMailbox;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;

/** Operator requests serialized by physical target until each command's engine effects complete. */
public final class ColumnOperatorQueue {
    public enum Action { START, STOP, APPLY, CLEAN, CHECK, REPAIR, REMOVE }

    private static final int MAX_PENDING = 256;
    private record Request(Action kind, Consumer<Runnable> dispatch) {}

    private final LinkedHashMap<Position, ArrayDeque<Request>> columns = new LinkedHashMap<>();
    private final LinkedHashMap<Position, Request> executing = new LinkedHashMap<>();
    private int pending;

    public boolean offer(Position master, Action kind, Runnable action) {
        return offer(master, kind, done -> {
            action.run();
            done.run();
        });
    }

    public boolean offer(Position master, Action kind, Consumer<Runnable> dispatch) {
        if (pending == MAX_PENDING) return false;
        columns.computeIfAbsent(master, ignored -> new ArrayDeque<>()).addLast(new Request(kind, dispatch));
        pending++;
        return true;
    }

    /**
     * Dispatches after the topology and cleaning drains. A command keeps its place until it signals completion.
     * In a property hold those events cannot commit, so process requests stay queued.
     */
    public void tick(long onlineTick, boolean propertyHold) {
        if (pending == 0 || onlineTick % PresentationMailbox.PERIOD != 0) return;
        for (var target : List.copyOf(columns.keySet())) {
            if (executing.containsKey(target)) continue;
            var commands = columns.get(target);
            if (propertyHold && commands.getFirst().kind() != Action.CHECK) continue;
            var request = commands.removeFirst();
            if (commands.isEmpty()) columns.remove(target);
            executing.put(target, request);
            request.dispatch().accept(() -> {
                if (executing.get(target) != request) return;
                executing.remove(target);
                pending--;
            });
        }
    }
}
