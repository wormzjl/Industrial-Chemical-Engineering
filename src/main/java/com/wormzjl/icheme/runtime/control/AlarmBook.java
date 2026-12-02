package com.wormzjl.icheme.runtime.control;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * One acknowledged state an alarm (batch 2026-12-01-control-system, brief 15): the level each alarm was acknowledged at, by
 * the alarm's id (an equipment alarm channel's input instance, a program alarm's {@link #programAlarm id}). Engine state, never
 * saved: after a load every raised alarm is unacknowledged (decision A6, the beacon's rule). No Minecraft class.
 *
 * <ul>
 *   <li>An alarm is acknowledged while the book holds it at its level or above: a gas alarm acknowledged at 1 that rises to 2
 *       announces itself again.</li>
 *   <li>{@link #settle} once a cadence: an alarm read clear leaves the book, a level read lower lowers the one held, an alarm
 *       that is gone leaves it. An alarm not read this cadence stays: an alarm nobody read has not cleared.</li>
 * </ul>
 */
final class AlarmBook {
    private final Map<UUID, Integer> held = new HashMap<>();

    /** A program alarm's id: its box's and its {@code Alarm} block's. */
    static UUID programAlarm(UUID panel, String block) {
        return UUID.nameUUIDFromBytes(("icheme:program-alarm:" + panel + ":" + block).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** An alarm channel's level from its reading: 0 clear (below .5), 2 a pollution monitor's gas alarm at GAS HIGH, else 1. */
    static int level(double value, boolean gas) {
        if (!(value >= .5)) return 0;
        return gas && value >= 1.5 ? 2 : 1;
    }

    /** Whether alarm {@code id} is acknowledged at {@code level}: held at it or above. */
    boolean acknowledged(UUID id, int level) {
        var at = held.get(id);
        return at != null && at >= level;
    }

    /** Acknowledges alarm {@code id} at {@code level}. */
    void acknowledge(UUID id, int level) {
        if (level < 1) throw new IllegalArgumentException("Only a raised alarm is acknowledged");
        held.put(id, level);
    }

    /**
     * The cadence's settle: each alarm of {@code read} (the levels read this cadence, 0 clear) read clear leaves the book, one
     * read below its held level is held at the level read; an alarm {@code known} no longer holds (its input or its block is
     * gone) leaves it. An alarm not in {@code read} stays.
     */
    void settle(Map<UUID, Integer> read, Predicate<UUID> known) {
        held.entrySet().removeIf(e -> !known.test(e.getKey()));
        for (var e : read.entrySet()) {
            var at = held.get(e.getKey());
            if (at == null) continue;
            if (e.getValue() < 1) held.remove(e.getKey());
            else if (e.getValue() < at) held.put(e.getKey(), e.getValue());
        }
    }

    /** How many alarms the book holds. */
    int size() {
        return held.size();
    }
}
