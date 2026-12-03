package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.runtime.instrument.Instrument;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import net.minecraft.core.BlockPos;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A console's plotted readings' history (batch 2026-12-01-control-system, brief 11 step 2): one sample a cadence in SI, NaN
 * for no signal, a ring of 1440, the newest tick shared; rings follow the facts; the plotted hosts join the cadence's reads.
 */
class TrendStoreTest {
    private static final UUID CONSOLE = new UUID(0, 2);
    private static final ControlInput LEVEL = ControlInput.builtIn(10, 10, "level", Sensor.Kind.LEVEL, "");
    private static final ControlInput PRESSURE = ControlInput.builtIn(11, 11, "pressure", Sensor.Kind.PRESSURE, "");
    private static final Map<UUID, ControlInput> SENSORS = Map.of(LEVEL.instance(), LEVEL, PRESSURE.instance(), PRESSURE);

    private static ControlFacts.Panel console(List<UUID> trends) {
        return new ControlFacts.Panel(CONSOLE, "minecraft:overworld", BlockPos.ZERO, true, 1, ControlSettings.EMPTY, null, 0, trends);
    }

    private static Sensor.Reading reading(ControlInput s, double value, Instrument.Availability a) {
        return new Sensor.Reading(s.instance(), s.kind(), "", value, 0, 0, 0, a);
    }

    @Test
    void eachCadenceAddsOneSampleInSiAndNoSignalIsAGap() {
        var store = new TrendStore();
        store.prepare(List.of(console(List.of(LEVEL.instance(), PRESSURE.instance()))), id -> Set.of(10L, 11L));
        store.sample(SENSORS, Map.of(LEVEL.instance(), reading(LEVEL, 1.25, Instrument.Availability.AVAILABLE),
                PRESSURE.instance(), reading(PRESSURE, 101325, Instrument.Availability.UNAVAILABLE)), 100);
        store.sample(SENSORS, Map.of(PRESSURE.instance(), reading(PRESSURE, 2e5, Instrument.Availability.NO_FLOW)), 200);
        assertArrayEquals(new float[] {1.25f, Float.NaN}, store.ring(CONSOLE, LEVEL.instance()).history(), "no reading: a gap");
        assertArrayEquals(new float[] {Float.NaN, 2e5f}, store.ring(CONSOLE, PRESSURE.instance()).history(), "unavailable: a gap; a held value stands");
        assertEquals(200, store.newest(CONSOLE), "the newest sample's tick, every ring's");
    }

    @Test
    void aReadingNoLongerReachedIsAGapAndItsHostIsNotRead() {
        var store = new TrendStore();
        store.prepare(List.of(console(List.of(LEVEL.instance(), PRESSURE.instance()))), id -> Set.of(10L));
        var needed = new HashSet<Long>();
        store.neededHosts(SENSORS, needed);
        assertEquals(Set.of(10L), needed, "only the reached plotted hosts");
        store.sample(SENSORS, Map.of(LEVEL.instance(), reading(LEVEL, 1, Instrument.Availability.AVAILABLE),
                PRESSURE.instance(), reading(PRESSURE, 1e5, Instrument.Availability.AVAILABLE)), 100);
        assertTrue(Float.isNaN(store.ring(CONSOLE, PRESSURE.instance()).history()[0]));
    }

    @Test
    void theRingKeeps1440SamplesOldestFirst() {
        var store = new TrendStore();
        store.prepare(List.of(console(List.of(LEVEL.instance()))), id -> Set.of(10L));
        for (int i = 0; i < TrendStore.SAMPLES + 10; i++)
            store.sample(SENSORS, Map.of(LEVEL.instance(), reading(LEVEL, i, Instrument.Availability.AVAILABLE)), 100L * (i + 1));
        var h = store.ring(CONSOLE, LEVEL.instance()).history();
        assertEquals(TrendStore.SAMPLES, h.length);
        assertEquals(10f, h[0]);
        assertEquals(TrendStore.SAMPLES + 9f, h[h.length - 1]);
    }

    @Test
    void anUnchangedListKeepsItsRingObjects() {
        var store = new TrendStore();
        var panels = List.of(console(List.of(LEVEL.instance(), PRESSURE.instance())));
        store.prepare(panels, id -> Set.of(10L, 11L));
        var level = store.ring(CONSOLE, LEVEL.instance());
        var pressure = store.ring(CONSOLE, PRESSURE.instance());
        store.prepare(panels, id -> Set.of(10L, 11L));
        assertSame(level, store.ring(CONSOLE, LEVEL.instance()));
        assertSame(pressure, store.ring(CONSOLE, PRESSURE.instance()));
        // A changed list keeps the kept reading's ring itself.
        store.prepare(List.of(console(List.of(PRESSURE.instance()))), id -> Set.of(10L, 11L));
        assertSame(pressure, store.ring(CONSOLE, PRESSURE.instance()));
    }

    @Test
    void ringsFollowTheFacts() {
        var store = new TrendStore();
        Map<UUID, Sensor.Reading> both = new HashMap<>(Map.of(LEVEL.instance(), reading(LEVEL, 1, Instrument.Availability.AVAILABLE),
                PRESSURE.instance(), reading(PRESSURE, 2, Instrument.Availability.AVAILABLE)));
        store.prepare(List.of(console(List.of(LEVEL.instance()))), id -> Set.of(10L, 11L));
        store.sample(SENSORS, both, 100);
        // Adding a reading starts an empty ring; the kept one keeps its history.
        store.prepare(List.of(console(List.of(LEVEL.instance(), PRESSURE.instance()))), id -> Set.of(10L, 11L));
        assertEquals(0, store.ring(CONSOLE, PRESSURE.instance()).size());
        assertEquals(1, store.ring(CONSOLE, LEVEL.instance()).size());
        store.sample(SENSORS, both, 200);
        // Removing one drops its ring: added again, it starts empty.
        store.prepare(List.of(console(List.of(PRESSURE.instance()))), id -> Set.of(10L, 11L));
        assertNull(store.ring(CONSOLE, LEVEL.instance()));
        store.prepare(List.of(console(List.of(PRESSURE.instance(), LEVEL.instance()))), id -> Set.of(10L, 11L));
        assertEquals(0, store.ring(CONSOLE, LEVEL.instance()).size());
        assertEquals(1, store.ring(CONSOLE, PRESSURE.instance()).size());
        // A console that plots nothing, or is gone, drops all; a box never plots.
        store.prepare(List.of(console(List.of())), id -> Set.of(10L, 11L));
        assertFalse(store.plots());
        store.prepare(List.of(console(List.of(LEVEL.instance()))), id -> Set.of(10L));
        store.forget(CONSOLE);
        assertFalse(store.plots());
        assertEquals(-1, store.newest(CONSOLE));
    }
}
