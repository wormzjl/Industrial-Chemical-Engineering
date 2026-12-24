package com.wormzjl.icheme.science.thermo;

/**
 * The dominant-eigenvalue extrapolation of successive substitution (Michelsen and Mollerup, ch. 9): with the ratio
 * {@code lambda = |d_k|^2 / (d_(k-1) . d_k)} of two consecutive steps, the remaining geometric series adds
 * {@code lambda/(1 - lambda)} times the last step. The stability test and the equilibrium engine's two substitutions
 * (the flash and the three-slot balance) share these pieces, each in its old operation order (S16 of batch
 * 2026-11-13-codebase-review).
 *
 * <p>A negative ratio is a substitution that overshoots: at -1 each step undoes the last and it goes round between two
 * points for ever, as a trial liquid of water, ammonia and hydrogen sulfide does, whose gases dissolve the better the less
 * of them it holds (batch 2026-12-23-test-world-hydroprocessing, fault 34). The same series then takes a part of the last
 * step back, half of it at -1 ({@link #undoes}), and from then on the
 * ratio is measured at every step: a swing that grows is back within the steps of a cycle.</p>
 *
 * <p>Two parts stay with their callers on purpose, because merging them would change results at the edges: the
 * stability test accepts the ratio when {@code denominator > 0 && numerator < denominator} (a quotient that rounds to
 * one is accepted there, refused by {@link #admissible}) and caps the added multiple itself
 * ({@code extra = MAXIMUM / largest}, not {@code factor * scale}).</p>
 */
public final class SubstitutionAcceleration {
    /** How far one extrapolation may move any log variable, in both users. */
    public static final double MAXIMUM_EXTRAPOLATION = 20.0;

    private SubstitutionAcceleration() {}

    /** The added multiple of the last step, {@code lambda / (1 - lambda)}. */
    public static double factor(double lambda) {
        return lambda / (1.0 - lambda);
    }

    /** The engine's acceptance of a ratio: strictly inside {@code (0, 1)} (false for NaN). */
    public static boolean admissible(double lambda) {
        return lambda > 0.0 && lambda < 1.0;
    }

    /** The ratio at and below which a step undoes so much of the last one that it is shortened by {@link #factor}. */
    private static final double OSCILLATION = -0.5;

    /** Whether the substitution goes back and forth: {@code lambda} at or below {@link #OSCILLATION} (false for NaN). */
    public static boolean undoes(double lambda) {
        return lambda <= OSCILLATION;
    }

    /**
     * The engine's cap: the scale that keeps {@code change * factor} (the largest move, {@code change} the largest
     * component of the last step) at most {@link #MAXIMUM_EXTRAPOLATION}; one where it already is.
     */
    public static double scale(double change, double factor) {
        double largest = change * factor;
        return largest > MAXIMUM_EXTRAPOLATION ? MAXIMUM_EXTRAPOLATION / largest : 1.0;
    }
}
