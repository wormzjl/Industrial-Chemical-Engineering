package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One instance of each catalyst design the reactors hold (batch 2026-12-11-catalyst-trickle-bed, W2.8; plan T17): a zone's
 * design is shared by reference across zones and reactors. A world holds few designs (C1's count: 15 to 25 by value), so a
 * bounded map by value serves every reader; a design pushed out is still held by the zones that hold it, and the next read of
 * an equal one makes a new shared instance.
 */
public final class CatalystDesigns {
    /** The designs kept: well above a world's few. */
    static final int KEPT = 256;
    private static final Map<CatalystDesign, CatalystDesign> SHARED = new LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<CatalystDesign, CatalystDesign> eldest) {
            return size() > KEPT;
        }
    };

    private CatalystDesigns() {
    }

    /** The shared instance equal to {@code design} (null: null). */
    public static CatalystDesign intern(CatalystDesign design) {
        if (design == null) return null;
        synchronized (SHARED) {
            var kept = SHARED.putIfAbsent(design, design);
            return kept != null ? kept : design;
        }
    }
}
