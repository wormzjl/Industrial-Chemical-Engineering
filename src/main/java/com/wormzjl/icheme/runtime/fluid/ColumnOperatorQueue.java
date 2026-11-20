package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.runtime.PresentationMailbox;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology.Position;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Operator requests serialized by physical target until each command's engine effects complete. */
public final class ColumnOperatorQueue {
    public enum Action { START, STOP, APPLY, CLEAN, CHECK, REPAIR, REMOVE }

    private static final int MAX_PENDING = 256;
    public static final String SUPERSEDED = "Superseded by a later command";

    /** Requests of this type within a settings batch share one dispatch and completion. */
    public record Batch<T>(Class<T> inputType, BiConsumer<List<T>, Runnable> dispatch) {
        private void dispatch(List<Request> requests, Runnable done) {
            var inputs = requests.stream().map(request -> inputType.cast(request.input())).toList();
            dispatch.accept(inputs, done);
        }
    }

    /** A desired run state with its own validation, terminal reply, and transition fence. */
    public record RunSwitch(Supplier<String> apply, Consumer<String> refuse, Consumer<Runnable> acknowledge) {}

    private static final Batch<RunSwitch> RUN_SWITCH = new Batch<>(RunSwitch.class, ColumnOperatorQueue::applyLatestSwitch);

    private record Request(Action kind, Consumer<Runnable> dispatch, Batch<?> batch, Object input) {}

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
        return offer(master, new Request(kind, dispatch, null, null));
    }

    public <T> boolean offer(Position master, Action kind, Batch<T> batch, T input) {
        return offer(master, new Request(kind, null, batch, input));
    }

    public boolean offerRunSwitch(Position master, Action kind, RunSwitch input) {
        return offer(master, kind, RUN_SWITCH, input);
    }

    private boolean offer(Position master, Request request) {
        if (pending == MAX_PENDING) return false;
        columns.computeIfAbsent(master, ignored -> new ArrayDeque<>()).addLast(request);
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
            var batch = request.batch();
            var grouped = new LinkedHashMap<Batch<?>, List<Request>>();
            int count = 1;
            if (batch != null) {
                grouped.put(batch, new ArrayList<>(List.of(request)));
                while (!commands.isEmpty() && commands.getFirst().batch() != null) {
                    var next = commands.removeFirst();
                    var tail = grouped.remove(next.batch());
                    if (tail == null) tail = new ArrayList<>();
                    tail.add(next);
                    // Order independent setting groups by their last request within the batch.
                    grouped.put(next.batch(), tail);
                    count++;
                }
            }
            if (commands.isEmpty()) columns.remove(target);
            executing.put(target, request);
            int consumed = count;
            Runnable done = () -> {
                if (executing.get(target) != request) return;
                executing.remove(target);
                pending -= consumed;
            };
            if (batch == null) request.dispatch().accept(done);
            else dispatchGroups(grouped, done);
        }
    }

    private static void dispatchGroups(LinkedHashMap<Batch<?>, List<Request>> grouped, Runnable done) {
        int[] remaining = {grouped.size()};
        for (var group : grouped.entrySet()) group.getKey().dispatch(group.getValue(), () -> {
            if (--remaining[0] == 0) done.run();
        });
    }

    private static void applyLatestSwitch(List<RunSwitch> requested, Runnable done) {
        for (int i = requested.size() - 1; i >= 0; i--) {
            var candidate = requested.get(i);
            String refusal = candidate.apply().get();
            if (refusal != null) {
                candidate.refuse().accept(refusal);
                continue;
            }
            for (int previous = 0; previous < i; previous++) requested.get(previous).refuse().accept(SUPERSEDED);
            candidate.acknowledge().accept(done);
            return;
        }
        done.run();
    }
}
