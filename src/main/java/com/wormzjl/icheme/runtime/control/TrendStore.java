package com.wormzjl.icheme.runtime.control;

import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;

import java.util.*;
import java.util.function.Function;

/**
 * The history a console's Trends page plots (batch 2026-12-01-control-system, brief 11): per console, per chosen reading
 * ({@link ControlFacts.Panel#trends}), a ring of the last {@link #SAMPLES} values, one a cadence, in SI, {@code NaN} where the
 * reading gave no signal; and the online tick of the newest sample, the same for every ring of a console.
 *
 * <p>State, never saved: a loaded world starts every ring empty. A reading added starts an empty ring, a reading removed drops
 * its ring, a console removed drops all of its rings ({@link #prepare}, {@link #forget}).
 */
final class TrendStore {
    /** Samples a ring holds: 2 hours at one sample a cadence of {@link ControlService#CADENCE} ticks (5 s). */
    static final int SAMPLES = 1440;

    /** A ring of one reading's samples, oldest overwritten first. */
    static final class Ring {
        private final float[] values = new float[SAMPLES];
        private int size;
        private int next;

        void add(float value) {
            values[next] = value;
            next = (next + 1) % SAMPLES;
            if (size < SAMPLES) size++;
        }

        int size() {
            return size;
        }

        /** The samples, oldest first. */
        float[] history() {
            var out = new float[size];
            int start = (next - size + SAMPLES) % SAMPLES;
            for (int i = 0; i < size; i++) out[i] = values[(start + i) % SAMPLES];
            return out;
        }
    }

    private static final class Console {
        final LinkedHashMap<UUID, Ring> rings = new LinkedHashMap<>();
        Set<Long> reached = Set.of();
        long newest = -1;
    }

    private final Map<UUID, Console> consoles = new HashMap<>();

    /** Whether any console plots a reading. */
    boolean plots() {
        return !consoles.isEmpty();
    }

    /**
     * Brings the rings in line with the facts before a cadence's readings: a console that plots nothing, or is gone, drops its
     * rings; a reading no longer chosen drops its ring; a reading newly chosen starts an empty one. Records each plotting
     * console's reached hosts ({@code reach}, the bus's) for this cadence.
     */
    void prepare(Collection<ControlFacts.Panel> panels, Function<UUID, Set<Long>> reach) {
        var plotting = new HashMap<UUID, List<UUID>>();
        for (var p : panels) if (p.dcs() && !p.trends().isEmpty()) plotting.put(p.id(), p.trends());
        consoles.keySet().retainAll(plotting.keySet());
        for (var e : plotting.entrySet()) {
            var console = consoles.computeIfAbsent(e.getKey(), k -> new Console());
            // The chosen list as it stands keeps its rings untouched; a changed one keeps the rings of the readings it kept.
            if (!List.copyOf(console.rings.keySet()).equals(e.getValue())) {
                var ordered = new LinkedHashMap<UUID, Ring>();
                for (var id : e.getValue()) {
                    var kept = console.rings.get(id);
                    ordered.put(id, kept != null ? kept : new Ring());
                }
                console.rings.clear();
                console.rings.putAll(ordered);
            }
            console.reached = reach.apply(e.getKey());
        }
    }

    /** Adds the hosts of the plotted readings each console's bus reaches: the cadence reads them, menu open or not. */
    void neededHosts(Map<UUID, ControlInput> sensors, Set<Long> needed) {
        for (var console : consoles.values())
            for (var id : console.rings.keySet()) {
                var s = sensors.get(id);
                if (s != null && console.reached.contains(s.key().host())) needed.add(s.key().host());
            }
    }

    /**
     * One sample a ring at online tick {@code tick}: the reading's value in SI, {@code NaN} where the reading is gone, its
     * host is no longer reached, it gave no reading or it reads {@link Instrument.Availability#UNAVAILABLE}.
     */
    void sample(Map<UUID, ControlInput> sensors, Map<UUID, Sensor.Reading> readings, long tick) {
        for (var console : consoles.values()) {
            for (var e : console.rings.entrySet()) {
                var s = sensors.get(e.getKey());
                var r = s != null && console.reached.contains(s.key().host()) ? readings.get(e.getKey()) : null;
                e.getValue().add(r == null || r.availability() == Instrument.Availability.UNAVAILABLE ? Float.NaN : (float) r.value());
            }
            console.newest = tick;
        }
    }

    /** Console {@code console}'s ring of reading {@code reading}, null where it plots no such reading. */
    Ring ring(UUID console, UUID reading) {
        var c = consoles.get(console);
        return c == null ? null : c.rings.get(reading);
    }

    /** Console {@code console}'s histories, oldest first, by reading in its order; empty where it plots nothing. */
    Map<UUID, float[]> histories(UUID console) {
        var c = consoles.get(console);
        var out = new LinkedHashMap<UUID, float[]>();
        if (c != null) for (var e : c.rings.entrySet()) out.put(e.getKey(), e.getValue().history());
        return out;
    }

    /** The online tick of console {@code console}'s newest sample, -1 before its first. */
    long newest(UUID console) {
        var c = consoles.get(console);
        return c == null ? -1 : c.newest;
    }

    /** Drops a removed console's rings. */
    void forget(UUID console) {
        consoles.remove(console);
    }
}
