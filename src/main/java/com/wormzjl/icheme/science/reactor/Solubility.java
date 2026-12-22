package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * Dissolved hydrogen and hydrogen sulfide in a bed's oil: Korsten and Hoffmann 1996's solubility correlations
 * (eqs. 27 to 29, read on the paper's pages 1354 to 1359; the law check's {@code lamH2}, {@code lamH2S}, {@code henry}) on the
 * gas's partial pressures ({@code y_i P} from the flash's gas moles), the temperature and the oil's standard density. Every rate
 * law of the bed reads these concentrations, never a pressure and never the engine's own dissolved hydrogen (every hydrogen
 * pair is zero by rule). SI: mol/m³ and Pa m³/mol; the correlations' own units are converted at the constants.
 *
 * <p>Outside the measured range (above 380 °C, a specific gravity above 0.97) the correlations extrapolate and
 * {@link #outside} says so: a notice on the table, never a hold.
 */
public final class Solubility {
    private Solubility() {
    }

    /** Kelvin to the correlations' Celsius. */
    static final double CELSIUS = 273.15;
    /** A normal litre per mole (0 °C, 1 atm), the correlations' unit: Nl/mol. */
    static final double NORMAL_LITRES_PER_MOLE = 22.414;
    /** Pa per MPa: the correlations' lambda is in Nl/(kg MPa). */
    static final double PASCAL_PER_MEGAPASCAL = 1e6;
    /**
     * Water's standard density, kg/m³: a standard density over it is the specific gravity the law check feeds the correlation as
     * the 20 °C density in g/cm³ ({@code sg} in {@code law.mjs}; 0.1 % above the density over 1000).
     */
    static final double WATER_STANDARD_DENSITY = 999.016;
    /** The measured range's top temperature (380 °C) and specific gravity. */
    public static final double MEASURED_KELVIN = 653.15, MEASURED_GRAVITY = .97;

    /** The specific gravity of an oil of {@code standardDensity} kg/m³: the correlation's 20 °C density. */
    public static double gravity(double standardDensity) {
        return standardDensity / WATER_STANDARD_DENSITY;
    }

    /** Hydrogen's solubility coefficient, Nl/(kg MPa), at {@code kelvin} in an oil of specific gravity {@code gravity} (eq. 28). */
    public static double hydrogenLambda(double kelvin, double gravity) {
        double t = kelvin - CELSIUS;
        return -0.559729 - 0.42947e-3 * t + 3.07539e-3 * t / gravity + 1.94593e-6 * t * t + 0.835783 / (gravity * gravity);
    }

    /** Hydrogen sulfide's solubility coefficient, Nl/(kg MPa), at {@code kelvin} (eq. 29). */
    public static double hydrogenSulfideLambda(double kelvin) {
        return DeterministicMath.exp(3.3670 - 0.008470 * (kelvin - CELSIUS));
    }

    /**
     * Henry's constant, Pa m³/mol, of a gas of solubility coefficient {@code lambda} (Nl/(kg MPa)) in an oil of {@code liquidDensity}
     * kg/m³ at the bed's state (eq. 27): {@code 22.414 Nl/mol × 1e6 Pa/MPa / (lambda ρ_L)}.
     */
    public static double henry(double lambda, double liquidDensity) {
        return NORMAL_LITRES_PER_MOLE * PASCAL_PER_MEGAPASCAL / (lambda * liquidDensity);
    }

    /**
     * The law's reference state's oil density, kg/m³, at {@code kelvin} for an oil of specific gravity {@code gravity}: the law
     * check's linear expansion {@code 999 sg (1 - 0.00065 (T - 288.7))} (a fit). For saturation's reference hydrogen only
     * ({@link #referenceHydrogen}); every bed state reads its flash's density.
     */
    public static double referenceDensity(double gravity, double kelvin) {
        return 999 * gravity * (1 - .00065 * (kelvin - 288.7));
    }

    /**
     * Saturation's reference dissolved hydrogen, mol/m³: {@code law}'s reference hydrogen pressure over the Henry constant at its
     * reference temperature, in an oil of {@code standardDensity} kg/m³ at {@link #referenceDensity} (the law's reference state,
     * no flash). 0 with no cut.
     */
    public static double referenceHydrogen(double referencePascal, double referenceKelvin, double standardDensity) {
        if (!(standardDensity > 0)) return 0;
        double sg = gravity(standardDensity);
        return referencePascal / henry(hydrogenLambda(referenceKelvin, sg), referenceDensity(sg, referenceKelvin));
    }

    /** Whether a state of {@code kelvin} and {@code gravity} lies outside the correlations' measured range. */
    public static boolean outside(double kelvin, double gravity) {
        return kelvin > MEASURED_KELVIN || gravity > MEASURED_GRAVITY;
    }
}
