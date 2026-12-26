package com.wormzjl.icheme.science.catalyst;

/**
 * The wear of one bed section of catalyst (batch 2026-12-12-catalyst-records, K2.5; CATALYST_REACTOR_PLAN.md 3.3): coke, the
 * nickel and vanadium laid down (as metal; their sulfides take {@link Wear#SULFIDE_VOLUME} each), the metal laid in the pore
 * mouth layer, the mouth layer's share of the pellet (0 until the first step sets it: the thinnest shell a class reaches), the
 * sintered and sulfided shares and the process hours. Kilograms per kilogram of fresh catalyst. A value; rounding for an
 * item is the item codec's, never this class's.
 *
 * <p>The active metals (base and promoter alike) stand in three parts: {@code sulfided}; {@code reduced}, what a strip in hot
 * gas without hydrogen sulfide left with neither sulfur nor oxygen; and the oxide, the rest. {@code reduced} is an appended
 * fact: a state saved before it reads 0.
 *
 * <p>{@code hardened}: the share of the sites lost to coke that has hardened on them ({@link CokeLaw#harden}); hydrogen does not
 * give them back, a burn does. An appended fact: a state saved before it reads 0.
 */
public record CatalystState(double coke, double nickel, double vanadium, double mouthMetal, double mouthShare, double sintered, double sulfided,
                            double processHours, double reduced, double hardened) {
    /** A state with no reduced metal and no hardened coke. */
    public CatalystState(double coke, double nickel, double vanadium, double mouthMetal, double mouthShare, double sintered, double sulfided, double processHours) {
        this(coke, nickel, vanadium, mouthMetal, mouthShare, sintered, sulfided, processHours, 0, 0);
    }

    /** A fresh catalyst: nothing laid down, unsintered, sulfided as {@code sulfided} (1 presulfided, 0 an oxide). */
    public static CatalystState fresh(double sulfided) { return new CatalystState(0, 0, 0, 0, 0, 0, sulfided, 0); }

    public CatalystState {
        for (double v : new double[]{coke, nickel, vanadium, mouthMetal, processHours})
            if (!(v >= 0) || Double.isInfinite(v)) throw new IllegalArgumentException("catalyst state: an amount below 0 or not finite");
        for (double v : new double[]{mouthShare, sintered, sulfided, hardened})
            if (!(v >= 0 && v <= 1)) throw new IllegalArgumentException("catalyst state: a share outside 0 to 1");
        if (!(reduced >= 0 && reduced <= 1 - sulfided)) throw new IllegalArgumentException("catalyst state: a reduced share outside 0 to what is not sulfided");
    }

    /** This state with its metals' shares {@code sulfided} and {@code reduced} (a reduced share over 1 − sulfided by a rounding is cut to it). */
    public CatalystState withMetals(double sulfided, double reduced) {
        return new CatalystState(coke, nickel, vanadium, mouthMetal, mouthShare, sintered, sulfided, processHours, Math.min(Math.max(0, reduced), 1 - sulfided), hardened);
    }

    /**
     * This state with its sulfided share moved to {@code share}: a rise sulfides the reduced metal first and the oxide after
     * it; a fall (a strip) leaves the metal reduced. {@link Wear#sulfiding(Wear.SulfurHeld, CatalystState, double, double)}
     * gives the move's gases.
     */
    public CatalystState sulfidedTo(double share) {
        return share == sulfided ? this : withMetals(share, share > sulfided ? reduced - Math.min(reduced, share - sulfided) : reduced + (sulfided - share));
    }

    /** Nickel and vanadium together, kg per kg. */
    public double metal() { return nickel + vanadium; }

    /**
     * The state of {@code states} mixed by {@code masses} (kg of fresh catalyst, at least 0, not all 0): each deposit, the
     * sintered, sulfided, reduced and hardened shares and the hours on stream weighted by mass; the mouth share weighted by mass over the parts
     * where it is set (above 0), 0 where none is. A part of mass 0 changes nothing; one part, or parts all equal, give that
     * state to the bit (W3.1, a zone's load).
     */
    public static CatalystState mean(java.util.List<CatalystState> states, double[] masses) {
        if (states.isEmpty() || states.size() != masses.length) throw new IllegalArgumentException("catalyst mean: one mass per state");
        double total = 0, set = 0;
        for (int i = 0; i < masses.length; i++) {
            if (!(masses[i] >= 0) || Double.isInfinite(masses[i])) throw new IllegalArgumentException("catalyst mean: a mass below 0 or not finite");
            total += masses[i];
            if (states.get(i).mouthShare > 0) set += masses[i];
        }
        if (!(total > 0)) throw new IllegalArgumentException("catalyst mean: no mass");
        double[] sum = new double[10];
        CatalystState only = null;
        boolean same = true;
        for (int i = 0; i < masses.length; i++) {
            if (masses[i] == 0) continue;
            var s = states.get(i);
            if (only == null) only = s; else same &= only.equals(s);
            double w = masses[i];
            sum[0] += w * s.coke; sum[1] += w * s.nickel; sum[2] += w * s.vanadium; sum[3] += w * s.mouthMetal;
            if (s.mouthShare > 0) sum[4] += w * s.mouthShare;
            sum[5] += w * s.sintered; sum[6] += w * s.sulfided; sum[7] += w * s.processHours; sum[8] += w * s.reduced; sum[9] += w * s.hardened;
        }
        if (same) return only;
        double sulfided = Math.min(1, sum[6] / total);
        return new CatalystState(sum[0] / total, sum[1] / total, sum[2] / total, sum[3] / total, set > 0 ? Math.min(1, sum[4] / set) : 0,
                Math.min(1, sum[5] / total), sulfided, sum[7] / total, Math.min(1 - sulfided, sum[8] / total), Math.min(1, sum[9] / total));
    }
}
