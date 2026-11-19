package com.wormzjl.icheme.client;

import it.unimi.dsi.fastutil.longs.Long2IntMap;

import java.util.function.LongToIntFunction;

/** The world light samples used to choose and shade one region's reflection triangles. */
final class ReflectionSkySamples {
    static final int PERIOD = 20;

    private final long[] positions;
    private final byte[] levels;
    private long lastTick;
    private int remainder;
    private int next;

    ReflectionSkySamples(Long2IntMap samples, long tick, int phase) {
        positions = samples.keySet().toLongArray();
        levels = new byte[positions.length];
        for (int i = 0; i < positions.length; i++) levels[i] = (byte) samples.get(positions[i]);
        lastTick = tick;
        remainder = Math.floorMod(phase, PERIOD);
    }

    /** Check each sampled block once per period, spreading small regions across different ticks. */
    boolean changed(long tick, LongToIntFunction skyAt) {
        if (tick == lastTick) return false;
        long elapsed = tick < lastTick ? PERIOD : Math.min(PERIOD, tick - lastTick);
        lastTick = tick;
        long budget = remainder + elapsed * positions.length;
        int checks = (int) (budget / PERIOD);
        remainder = (int) (budget % PERIOD);
        for (int i = 0; i < checks; i++) {
            int index = next;
            if (++next == positions.length) next = 0;
            if (skyAt.applyAsInt(positions[index]) != levels[index]) return true;
        }
        return false;
    }
}
