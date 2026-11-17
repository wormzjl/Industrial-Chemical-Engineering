package com.wormzjl.icheme.science.reaction;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * A salt's equilibrium with its two gases, the pure law (batch 2026-11-16-solute-reaction-system, plan 7.5, WP4d-1):
 * {@code NH3 + HCl = NH4Cl(s)}, {@code K = p_a p_b} over the solid ({@link Reaction.Equilibrium#constant}, bar^2). Where
 * the product of the two partial pressures is above {@code K}, {@code delta} bar of each gas forms the salt, the part of the
 * positive root that leaves {@code (p_a - delta)(p_b - delta) = K}; at and below {@code K} none (the salt giving gas back is
 * bounded by the salt there, WP4d-3). No site calls it yet.
 */
public final class SaltEquilibrium {
    private SaltEquilibrium() {}

    /**
     * {@code delta = [(p_a + p_b) - sqrt((p_a - p_b)^2 + 4K)] / 2} where {@code p_a p_b > K}, else 0, bar of each gas,
     * computed as {@code 2 (p_a p_b - K) / [(p_a + p_b) + sqrt((p_a - p_b)^2 + 4K)]} (the same root without the cancellation
     * near {@code K}); never above {@code min(p_a, p_b)}.
     */
    public static double reacted(double pa, double pb, double k) {
        if (!(pa >= 0) || !(pb >= 0) || !(k > 0) || Double.isInfinite(pa) || Double.isInfinite(pb) || Double.isInfinite(k))
            throw new IllegalArgumentException("salt equilibrium: pressures finite and not negative, K finite and above 0, got " + pa + ", " + pb + ", " + k);
        double product = pa * pb;
        if (!(product > k)) return 0;
        double d = pa - pb, delta = 2 * (product - k) / ((pa + pb) + Math.sqrt(d * d + 4 * k));
        return Math.min(delta, Math.min(pa, pb));
    }

    /** The temperature at which {@code p_a p_b = K} under {@code law}, K: {@code slope / (intercept - ln(p_a p_b))}. */
    public static double depositionKelvin(double pa, double pb, Reaction.Equilibrium law) {
        if (!(pa > 0) || !(pb > 0) || Double.isInfinite(pa) || Double.isInfinite(pb)) throw new IllegalArgumentException("salt equilibrium: pressures finite and above 0, got " + pa + ", " + pb);
        double below = law.intercept() - DeterministicMath.log(pa * pb);
        if (!(below > 0)) throw new IllegalArgumentException("salt equilibrium: the product " + pa * pb + " bar2 is above K at every temperature");
        return law.slopeKelvin() / below;
    }
}
