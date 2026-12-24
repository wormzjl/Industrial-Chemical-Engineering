package com.wormzjl.icheme.science.catalyst;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * The coke a catalyst holds: its level and how a bed section
 * reaches it. The law check's {@code cokeLevel}, {@code cokeFeed}, {@code FAST} and {@code TAUSLOW}
 * ({@code tools/catalyst-law/law.mjs}) with calibration 3's constants, pinned by its fixture's {@code cokeLevels} case.
 * Kilograms of coke per kilogram of fresh catalyst. The dissolved hydrogen against the reference condition is an argument:
 * this class calls no property.
 */
public final class CokeLaw {
    private CokeLaw() {}

    /** The gas constant, J/(mol K) (the law check's). */
    public static final double GAS_CONSTANT = 8.314462;
    /** The level at 380 °C and 12 MPa on the reference catalyst before the feed term, kg/kg (fitted in calibration 3). */
    public static final double LEVEL = 0.17901457147753191;
    /** The level's apparent energy, J/mol (fitted in calibration 3, on Matsushita 2004b's runs). */
    public static final double ENERGY = 27059.235554885086;
    /** The reference temperature, K (380 °C). */
    public static final double REFERENCE_KELVIN = 653.15;
    /** The surface's power against 200 m²/g (FIT) and the weak hydrogenation function's term (FIT, calibration 3). */
    public static final double SURFACE_POWER = .5, WEAK = .6;
    /** The surface the level is stated at, m²/kg. */
    public static final double SURFACE = 200e3;
    /** The power of the dissolved hydrogen (READ on pressure: Gualda 0.44, Richardson 0.52 to 0.65). */
    public static final double HYDROGEN_POWER = .5;
    /** The feed term: 0.65 with no asphaltenes, saturating with a half at 0.002 kg/kg (FIT between reads). */
    public static final double NO_ASPHALTENES = .65, ASPHALTENE_HALF = .002;
    /** The share a fresh bed section takes at once, and the time constant of the rest, h (READ: Gualda, Marafi, Matsushita). */
    public static final double FAST = .75, SLOW_HOURS = 60;

    /**
     * A catalyst's coke level at a condition: {@code atReference} at 380 °C and the reference dissolved hydrogen (the cover of
     * the sites is counted against it), {@code level} at the condition, and the missing share of the reference catalyst's
     * hydrogenation function.
     */
    public record Level(double atReference, double level, double weak) {}

    /** The feed's term for its asphaltenes (kg per kg of oil). */
    public static double feed(double asphaltenes) {
        return NO_ASPHALTENES + (1 - NO_ASPHALTENES) * asphaltenes / (asphaltenes + ASPHALTENE_HALF);
    }

    /**
     * The level on {@code pellet} against {@code reference} (the reference catalyst's pellet), on an oil of {@code asphaltenes}
     * (kg/kg) with {@code hydrogenRatio} its dissolved hydrogen at the condition over that at 380 °C and 12 MPa, at {@code kelvin}.
     */
    public static Level level(Pellet pellet, Pellet reference, double asphaltenes, double hydrogenRatio, double kelvin) {
        return level(pellet.surface(), pellet.sites() / reference.sites() * pellet.hydrogenation(), asphaltenes, hydrogenRatio, kelvin);
    }

    /** The level for a catalyst of {@code surface} (m²/kg) and hydrogenation function {@code hydrogenation} against the reference catalyst's (sites × factor). */
    public static Level level(double surface, double hydrogenation, double asphaltenes, double hydrogenRatio, double kelvin) {
        double weak = 1 - Math.min(1, hydrogenation);
        double atReference = LEVEL * DeterministicMath.pow(surface / SURFACE, SURFACE_POWER) * (1 + WEAK * weak) * feed(asphaltenes);
        double level = atReference * DeterministicMath.pow(hydrogenRatio, -HYDROGEN_POWER) * DeterministicMath.exp(-ENERGY / GAS_CONSTANT * (1 / kelvin - 1 / REFERENCE_KELVIN));
        return new Level(atReference, level, weak);
    }

    /**
     * The coke after {@code hours} at {@code level} from {@code coke}: the exact exponential toward the level with
     * {@link #SLOW_HOURS}, or toward full pores where they hold less: {@code coke} and the open pore volume {@code openVolume} (m³/kg).
     * The level grows without bound as the hydrogen goes ({@link #HYDROGEN_POWER}, read between 2 and 15 MPa): aimed at it, a bed that lost its
     * hydrogen filled its pores in one cycle and laid all of its oil as coke (batch 2026-12-23-test-world-hydroprocessing, fault 49).
     */
    public static double step(double coke, double level, double hours, double openVolume) {
        return coke + (Math.min(level, coke + Math.max(0, openVolume) * Wear.COKE_DENSITY) - coke) * (1 - DeterministicMath.exp(-hours / SLOW_HOURS));
    }
}
