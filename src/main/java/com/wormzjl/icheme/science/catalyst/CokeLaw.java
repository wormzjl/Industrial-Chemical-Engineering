package com.wormzjl.icheme.science.catalyst;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * The coke a catalyst holds and what it costs with time (batch 2026-12-25-catalyst-life). The law check's {@code cokeLevel},
 * {@code cokeFeed}, {@code cokeCovered}, {@code FAST} and {@code TAUSLOW} ({@code tools/catalyst-law/law.mjs}) with calibration 3's
 * constants, pinned by its fixture's {@code cokeLevels} case. Kilograms of coke per kilogram of fresh catalyst. The dissolved
 * hydrogen against the reference condition is an argument: this class calls no property.
 *
 * <p>Hydrogen split on the sulfide's sites spills over the surface and keeps the ground around them clear; the coke holds the
 * rest. With {@code r} the dissolved hydrogen times the sites, against the pair that clears half:
 * <ul>
 * <li>held coke {@code = whole layer (surface / 200 m²/g)^0.5 precursors / (1 + r²)} (READ: Richardson 1996, the cleared area
 * goes with the hydrogen's pressure squared). It comes and goes with the conditions;</li>
 * <li>hardened share: {@code d/dt = (1 − hardened) HARDENING precursors / (r + r0)}: with time on stream coke hardens on the
 * sites, and only a burn gives them back.</li>
 * </ul>
 */
public final class CokeLaw {
    private CokeLaw() {}

    /** The gas constant, J/(mol K) (the law check's). */
    public static final double GAS_CONSTANT = 8.314462;
    /** The whole layer, no hydrogen to clear it, of a residue at 380 °C on {@link #SURFACE}, kg/kg (fitted in calibration 3). */
    public static final double LAYER = 0.31677100703128686;
    /** The precursors' apparent energy, J/mol (fitted in calibration 3). */
    public static final double ENERGY = 17707.594591988607;
    /** The reference temperature, K (380 °C). */
    public static final double REFERENCE_KELVIN = 653.15;
    /** The surface's power against {@link #SURFACE} (FIT), and the surface the layer is stated at, m²/kg. */
    public static final double SURFACE_POWER = .5, SURFACE = 200e3;
    /** The dissolved hydrogen that keeps half the surface clear on the reference catalyst, against that at 380 °C and 12 MPa (fitted in calibration 3). */
    public static final double HALF_CLEAR = 0.9645806980764043;
    /** The precursors of an oil with neither asphaltenes nor resins (fitted on a diesel, READ), and a resin's weight against an asphaltene's (fitted on a gas oil, READ). */
    public static final double NO_PRECURSORS = 0.2511066319298488, RESIN = 0.17938318151597937;
    /** The precursors' half point, kg of asphaltenes per kg of oil (FIT). */
    public static final double PRECURSOR_HALF = .002;
    /** The coke that covers {@link Activity#COVER} of the sites on {@link #SURFACE}, kg/kg. */
    public static final double COVERED = .179;
    /** The hardening at {@code r + r0 = 1} on a residue at 380 °C, 1/h (fitted on a read plant rate, 0.9 °C a month at 5.57 MPa). */
    public static final double HARDENING = 7.896612971954743E-05;
    /** {@code r} at 0.69 MPa of hydrogen, under which a catalyst "cokes too rapidly" (READ, US 4,776,945): it bounds the hardening as the hydrogen goes. */
    public static final double HARDENING_FLOOR = .06;
    /** The share a fresh bed section takes at once, and the time constant of the rest, h (READ: Gualda, Marafi, Matsushita). */
    public static final double FAST = .75, SLOW_HOURS = 60;

    /** A catalyst's coke at a condition: the held coke it goes to ({@code level}, kg/kg) and the rate its working sites harden at ({@code hardening}, 1/h). */
    public record Level(double level, double hardening) {}

    /** The precursors' term of an oil of {@code asphaltenes} and {@code resins} (kg per kg of oil): 1 for a residue. */
    public static double precursors(double asphaltenes, double resins) {
        double c = asphaltenes + RESIN * resins;
        return NO_PRECURSORS + (1 - NO_PRECURSORS) * c / (c + PRECURSOR_HALF);
    }

    /** The coke at which its cover costs {@link Activity#COVER} of a pellet's sites, kg/kg: by its surface ({@code surface}, m²/kg), whatever the oil. */
    public static double covered(double surface) {
        return COVERED * DeterministicMath.pow(surface / SURFACE, SURFACE_POWER);
    }

    /**
     * The level on {@code pellet} against {@code reference} (the reference catalyst's pellet), on an oil of {@code asphaltenes} and
     * {@code resins} (kg/kg) with {@code hydrogenRatio} its dissolved hydrogen at the condition over that at 380 °C and 12 MPa, at {@code kelvin}.
     */
    public static Level level(Pellet pellet, Pellet reference, double asphaltenes, double resins, double hydrogenRatio, double kelvin) {
        return level(pellet.surface(), pellet.sites() / reference.sites(), asphaltenes, resins, hydrogenRatio, kelvin);
    }

    /** The level for a catalyst of {@code surface} (m²/kg) and {@code sites} against the reference catalyst's (no gain above 1: none was measured). */
    public static Level level(double surface, double sites, double asphaltenes, double resins, double hydrogenRatio, double kelvin) {
        double clear = Math.min(1, sites) * hydrogenRatio / HALF_CLEAR;
        double precursors = precursors(asphaltenes, resins) * DeterministicMath.exp(-ENERGY / GAS_CONSTANT * (1 / kelvin - 1 / REFERENCE_KELVIN));
        return new Level(LAYER * DeterministicMath.pow(surface / SURFACE, SURFACE_POWER) * precursors / (1 + clear * clear),
                HARDENING * precursors / (clear + HARDENING_FLOOR));
    }

    /**
     * The coke after {@code hours} at {@code level} from {@code coke}: the exact exponential toward the level with
     * {@link #SLOW_HOURS}, or toward full pores where they hold less: {@code coke} and the open pore volume {@code openVolume} (m³/kg).
     */
    public static double step(double coke, double level, double hours, double openVolume) {
        return coke + (Math.min(level, coke + Math.max(0, openVolume) * Wear.COKE_DENSITY) - coke) * (1 - DeterministicMath.exp(-hours / SLOW_HOURS));
    }

    /** The hardened share after {@code hours} at {@code hardening} (1/h) from {@code hardened}: first order in the sites left. */
    public static double harden(double hardened, double hardening, double hours) {
        return hardening * hours > 0 ? 1 - (1 - hardened) * DeterministicMath.exp(-hardening * hours) : hardened;
    }
}
