package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.science.flowsheet.Flowsheet;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/** One console session's undo and redo, scoped to routes in stable stream order. */
public final class DcsRouteHistory {
    private static final int LIMIT = 64;

    public record Edit(String stream, List<Flowsheet.Point> before, List<Flowsheet.Point> after) {
        public Edit {
            before = List.copyOf(before);
            after = List.copyOf(after);
        }
    }

    private final ArrayDeque<Edit> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final Map<Long, String> pending = new HashMap<>();

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public void move(long sequence, Edit edit) {
        if (edit.before().equals(edit.after())) return;
        undo.push(edit);
        if (undo.size() > LIMIT) undo.removeLast();
        redo.clear();
        pending.put(sequence, edit.stream());
    }

    public @Nullable Edit undo(long sequence) {
        var next = undo.pollFirst();
        if (next == null) return null;
        redo.push(next);
        pending.put(sequence, next.stream());
        return new Edit(next.stream(), next.after(), next.before());
    }

    public @Nullable Edit redo(long sequence) {
        var next = redo.pollFirst();
        if (next == null) return null;
        undo.push(next);
        pending.put(sequence, next.stream());
        return next;
    }

    /** A refusal can invalidate later edits of that route, even when they have already been sent. */
    public void answer(long sequence, boolean applied) {
        var stream = pending.remove(sequence);
        if (stream != null && !applied) discard(stream);
    }

    /** A published move or disappearance from another editor invalidates only that stream's local history. */
    public void reconcile(Function<String, @Nullable List<Flowsheet.Point>> current) {
        var expected = new LinkedHashMap<String, List<Flowsheet.Point>>();
        for (var edit : undo) expected.putIfAbsent(edit.stream(), edit.after());
        for (var edit : redo) expected.putIfAbsent(edit.stream(), edit.before());
        for (var entry : expected.entrySet()) {
            if (!entry.getValue().equals(current.apply(entry.getKey()))) discard(entry.getKey());
        }
    }

    private void discard(String stream) {
        undo.removeIf(edit -> edit.stream().equals(stream));
        redo.removeIf(edit -> edit.stream().equals(stream));
    }
}
