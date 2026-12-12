package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * A bed's hydraulics (K3.4; the law check's {@code hydro}): Larachi and others 1991's pressure gradient and liquid
 * saturation (eqs. 3 and 5) and Al-Dahhan and Dudukovic 1995's wetting (eq. 9) for a trickle bed; Ergun's equation for a bed
 * that holds one phase. SI: mass fluxes kg/(m² s), densities kg/m³, viscosities Pa s, lengths m, the gradient Pa/m. The pellet
 * enters by its equivalent diameter {@code 6 L} ({@code L} its volume over its outer surface, {@code science/catalyst.Pellet})
 * and the pellet's bed void (every deposit lies inside the pellets, so the void between them stays). Pure: no property call.
 */
public final class BedHydraulics {
    private BedHydraulics() {
    }

    /** Gravity, m/s² (the law check's). */
    static final double GRAVITY = 9.81;
    /** The oil's surface tension, N/m: one constant, as the engine gives none (recalled; the law check's, pinned by its fixture). */
    public static final double SURFACE_TENSION = .009;
    /** Ergun's viscous and inertial constants (Ergun 1952, the textbook form). */
    static final double ERGUN_VISCOUS = 150, ERGUN_INERTIAL = 1.75;

    /** A bed's flow: the pressure gradient (Pa/m, the pressure falling downwards), the liquid's share of the void and the wetted share of the pellets. */
    public record Flow(double pressureGradient, double liquidSaturation, double wetting) {
    }

    /** The equivalent diameter, m, of a pellet whose volume over outer surface is {@code length} m: {@code 6 L}. */
    public static double equivalentDiameter(double length) {
        return 6 * length;
    }

    /**
     * The flow of a bed with liquid flux {@code liquid} and gas flux {@code gas} (kg/(m² s)). Both above 0: the trickle-bed
     * correlations. Gas alone: Ergun on the gas, no liquid, wetting 1 (plan K3.4). Liquid alone: Ergun on the liquid, the void
     * full, wetting 1. Neither: no gradient.
     */
    public static Flow of(double liquid, double gas, double liquidDensity, double liquidViscosity, double gasDensity, double gasViscosity,
                          double surfaceTension, double equivalentDiameter, double bedVoid) {
        if (liquid > 0 && gas > 0) return trickle(liquid, gas, liquidDensity, liquidViscosity, gasDensity, surfaceTension, equivalentDiameter, bedVoid);
        if (gas > 0) return new Flow(ergun(gas, gasDensity, gasViscosity, equivalentDiameter, bedVoid), 0, 1);
        if (liquid > 0) return new Flow(ergun(liquid, liquidDensity, liquidViscosity, equivalentDiameter, bedVoid), 1, 1);
        return new Flow(0, 0, 1);
    }

    /**
     * Larachi 1991 and Al-Dahhan and Dudukovic 1995, as the law check's {@code hydro(L, G, rhoL, muL, rhoG, sigma, dp, e)}:
     * {@code X_G = G/L sqrt(ρ_L/ρ_G)}, {@code κ = X_G (Re_L We_L)^0.25} ({@code X_G} outside the quarter power), the friction
     * factor {@code (31.3 + 17.3/sqrt κ)/κ^1.5} on the bed's hydraulic diameter {@code d (16 e³/(9π (1-e)²))^(1/3)}; the
     * saturation {@code 1 - 10^(-1.22 We_L^0.15/(X_G^0.15 Re_L^0.2))}; the wetting
     * {@code min(1, 1.104 Re^(1/3) ((1 + (dP/dz)/(ρ_L g))/Ga)^(1/9))}, both groups carrying the bed void.
     */
    public static Flow trickle(double liquid, double gas, double liquidDensity, double liquidViscosity, double gasDensity,
                               double surfaceTension, double equivalentDiameter, double bedVoid) {
        double d = equivalentDiameter, e = bedVoid;
        double xg = gas / liquid * Math.sqrt(liquidDensity / gasDensity);
        double reL = liquid * d / liquidViscosity, weL = liquid * liquid * d / (liquidDensity * surfaceTension);
        double kappa = xg * DeterministicMath.pow(reL * weL, .25);
        double friction = (31.3 + 17.3 / Math.sqrt(kappa)) / DeterministicMath.pow(kappa, 1.5);
        double hydraulic = d * DeterministicMath.cbrt(16 * e * e * e / (9 * Math.PI * (1 - e) * (1 - e)));
        double gradient = friction * 2 * gas * gas / (hydraulic * gasDensity);
        double saturation = 1 - DeterministicMath.pow(10, -1.22 * DeterministicMath.pow(weL, .15) / (DeterministicMath.pow(xg, .15) * DeterministicMath.pow(reL, .2)));
        double re = liquid * d / (liquidViscosity * (1 - e));
        double ga = d * d * d * liquidDensity * liquidDensity * GRAVITY * e * e * e / (liquidViscosity * liquidViscosity * (1 - e) * (1 - e) * (1 - e));
        double wetting = Math.min(1, 1.104 * DeterministicMath.cbrt(re) * DeterministicMath.pow((1 + gradient / (liquidDensity * GRAVITY)) / ga, 1.0 / 9));
        return new Flow(gradient, saturation, wetting);
    }

    /** Ergun's gradient, Pa/m, of one phase of mass flux {@code flux}, {@code density} and {@code viscosity} through the bed. */
    public static double ergun(double flux, double density, double viscosity, double equivalentDiameter, double bedVoid) {
        double u = flux / density, e = bedVoid, d = equivalentDiameter, e3 = e * e * e;
        return ERGUN_VISCOUS * viscosity * (1 - e) * (1 - e) * u / (e3 * d * d) + ERGUN_INERTIAL * density * (1 - e) * u * u / (e3 * d);
    }
}
