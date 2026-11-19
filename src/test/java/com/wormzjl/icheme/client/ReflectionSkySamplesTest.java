package com.wormzjl.icheme.client;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import org.junit.jupiter.api.Test;

import java.util.function.LongToIntFunction;

import static org.junit.jupiter.api.Assertions.*;

class ReflectionSkySamplesTest {
    @Test
    void detectsAnInteriorShadowWhileTheTopAndCornersStayLit() {
        long interior = 17;
        var samples = new Long2IntOpenHashMap();
        for (long pos : new long[]{4, 5, 6, 7, 16, interior}) samples.put(pos, 15);
        var monitor = new ReflectionSkySamples(samples, 0, 0);
        LongToIntFunction newLight = pos -> pos == interior ? 8 : 15;

        boolean changed = false;
        for (long tick = 1; tick <= ReflectionSkySamples.PERIOD && !changed; tick++)
            changed = monitor.changed(tick, newLight);
        assertTrue(changed);
    }

    @Test
    void spreadsReadsOverGameTicksAndSkipsAdditionalFramesInTheSameTick() {
        int count = 2 * ReflectionSkySamples.PERIOD;
        var samples = new Long2IntOpenHashMap();
        for (int i = 0; i < count; i++) samples.put(i, 15);
        var monitor = new ReflectionSkySamples(samples, 100, 5);
        int[] reads = new int[count];
        LongToIntFunction steadyLight = pos -> {
            reads[(int) pos]++;
            return 15;
        };

        for (int i = 1; i <= ReflectionSkySamples.PERIOD; i++) {
            assertFalse(monitor.changed(100 + i, steadyLight));
            assertFalse(monitor.changed(100 + i, steadyLight));
            assertEquals(2 * i, java.util.Arrays.stream(reads).sum());
        }
        for (int calls : reads) assertEquals(1, calls);
    }
}
