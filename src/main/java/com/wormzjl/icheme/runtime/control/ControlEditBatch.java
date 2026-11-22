package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.world.inventory.ControlMenuCommands;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/** The last valid complete settings form for each target in one control cadence. */
final class ControlEditBatch<S> {
    private record Accepted<S>(ControlMenuCommands menu, long revision, S settings) {}

    private final Map<UUID, Accepted<S>> latest = new LinkedHashMap<>();

    void accept(UUID id, long revision, ControlMenuCommands menu, long sequence, S settings) {
        menu.answer(sequence, Math.incrementExact(revision), ColumnCommands.APPLIED);
        latest.put(id, new Accepted<>(menu, revision, settings));
    }

    S settings(UUID id) {
        var accepted = latest.get(id);
        return accepted == null ? null : accepted.settings();
    }

    void apply(BiConsumer<UUID, S> write) {
        latest.forEach((id, accepted) -> {
            write.accept(id, accepted.settings());
            // Only the session whose form became the saved settings owns the new revision.
            accepted.menu().advanced(id, accepted.revision(), Math.incrementExact(accepted.revision()));
        });
    }
}
