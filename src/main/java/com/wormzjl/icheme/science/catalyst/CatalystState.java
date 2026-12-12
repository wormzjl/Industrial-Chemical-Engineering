package com.wormzjl.icheme.science.catalyst;

/**
 * The wear of one bed section of catalyst (batch 2026-12-12-catalyst-records, K2.5; CATALYST_REACTOR_PLAN.md 3.3): coke, the
 * nickel and vanadium laid down (as metal; their sulfides take {@link Wear#SULFIDE_VOLUME} each), the metal laid in the pore
 * mouth layer, the mouth layer's share of the pellet (0 until the first step sets it: the thinnest shell a class reaches), the
 * sintered and sulfided shares and the process hours. Kilograms per kilogram of fresh catalyst. A value; rounding for an
 * item is the item codec's, never this class's.
 */
public record CatalystState(double coke, double nickel, double vanadium, double mouthMetal, double mouthShare, double sintered, double sulfided,
                            double processHours) {
    /** A fresh catalyst: nothing laid down, unsintered, sulfided as {@code sulfided} (1 presulfided, 0 an oxide). */
    public static CatalystState fresh(double sulfided) { return new CatalystState(0, 0, 0, 0, 0, 0, sulfided, 0); }

    public CatalystState {
        for (double v : new double[]{coke, nickel, vanadium, mouthMetal, processHours})
            if (!(v >= 0) || Double.isInfinite(v)) throw new IllegalArgumentException("catalyst state: an amount below 0 or not finite");
        for (double v : new double[]{mouthShare, sintered, sulfided})
            if (!(v >= 0 && v <= 1)) throw new IllegalArgumentException("catalyst state: a share outside 0 to 1");
    }

    /** Nickel and vanadium together, kg per kg. */
    public double metal() { return nickel + vanadium; }
}
