package com.wormzjl.icheme.client;

import it.unimi.dsi.fastutil.longs.Long2IntMap;

import java.util.function.LongToIntFunction;

/** Detect changes at a region mesh's sampled blocks. Each stored value fits in an unsigned byte. */
final class RegionLightSamples {
    static final int PERIOD = 20;

    private final long[] positions;
    private final byte[] levels;
    private long lastTick;
    private int remainder;
    private int next;

    RegionLightSamples(Long2IntMap samples, long tick, int phase) {
        positions = samples.keySet().toLongArray();
        levels = new byte[positions.length];
        for (int i = 0; i < positions.length; i++) levels[i] = (byte) samples.get(positions[i]);
        lastTick = tick;
        remainder = Math.floorMod(phase, PERIOD);
    }

    /** Check each sampled block once per period, spreading small regions across different ticks. */
    boolean changed(long tick, LongToIntFunction read) {
        if (tick == lastTick) return false;
        long elapsed = tick < lastTick ? PERIOD : Math.min(PERIOD, tick - lastTick);
        lastTick = tick;
        long budget = remainder + elapsed * positions.length;
        int checks = (int) (budget / PERIOD);
        remainder = (int) (budget % PERIOD);
        for (int i = 0; i < checks; i++) {
            int index = next;
            if (++next == positions.length) next = 0;
            if (read.applyAsInt(positions[index]) != Byte.toUnsignedInt(levels[index])) return true;
        }
        return false;
    }
}
