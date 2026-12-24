package com.wormzjl.icheme.science.catalyst;

import com.wormzjl.icheme.science.math.DeterministicMath;

/**
 * Diffusion in a pellet's pores and the effectiveness of a first-order reaction in it (batch 2026-12-12-catalyst-records,
 * K2.4; CATALYST_REACTOR_PLAN.md 3.2). SI: m, m²/s, Pa s, K. The law check's {@code Fh}, {@code TAU}, {@code Deff},
 * {@code stokes}, {@code dMol} and {@code eta} ({@code tools/catalyst-law/law.mjs}), pinned by its fixture's
 * {@code effectiveness} case. The oil's viscosity is an argument: this class calls no property.
 */
public final class PoreDiffusion {
    private PoreDiffusion() {}

    /** Boltzmann's constant, J/K. */
    public static final double BOLTZMANN = 1.380649e-23;
    /** The tortuosity (READ: Chantong and Massoth 1983's fit). */
    public static final double TORTUOSITY = 1.4;
    /** The macropores' diameter, m: a parallel path for large molecules (the law check's 100 nm). */
    public static final double MACROPORE = 100e-9;
    /** The narrowest mesopore a hindrance is taken against, m (the law check's floor of 1e-9 nm). */
    public static final double NARROWEST = 1e-18;
    /** Below this Thiele modulus the effectiveness is 1. */
    public static final double SMALL_MODULUS = 1e-6;

    /**
     * The hindrance of a molecule over a pore of the ratio {@code lambda} (molecule over pore diameter): {@code (1 − λ)^3.5}, 0
     * from λ = 1 (READ: Chantong and Massoth 1983, eq. 12, measured for λ 0.045 to 0.39).
     */
    public static double hindrance(double lambda) {
        return lambda >= 1 ? 0 : DeterministicMath.pow(1 - lambda, 3.5);
    }

    /** A molecule's diameter, m, from its molar mass (kg/mol) and its liquid density (kg/m³): a sphere of its molar volume. */
    public static double moleculeDiameter(double molarMass, double density) {
        return 2 * DeterministicMath.cbrt(3 * molarMass / (4 * Math.PI * density * Pellet.AVOGADRO));
    }

    /** The bulk diffusivity, m²/s, of a molecule of {@code diameter} (m) in an oil of {@code viscosity} (Pa s) at {@code kelvin}: Stokes and Einstein. */
    public static double bulk(double kelvin, double viscosity, double diameter) {
        return BOLTZMANN * kelvin / (3 * Math.PI * viscosity * diameter);
    }

    /**
     * The effective diffusivity, m²/s, in {@code pellet} of a molecule of {@code diameter} (m) with bulk diffusivity
     * {@code bulk}: the macropores (100 nm) and the mesopores of {@code mesopore} (m; narrowed by deposits) as parallel paths,
     * each its share of the porosity, over the tortuosity.
     */
    public static double effective(double bulk, Pellet pellet, double diameter, double mesopore) {
        return effective(bulk, open(pellet, diameter, mesopore));
    }

    /** The share of {@code pellet} open to a molecule of {@code diameter}: each path's share of the porosity times its hindrance. It holds at any temperature. */
    public static double open(Pellet pellet, double diameter, double mesopore) {
        return pellet.porosity() * pellet.macroporeShare() * hindrance(diameter / MACROPORE)
                + pellet.porosity() * (1 - pellet.macroporeShare()) * hindrance(diameter / Math.max(mesopore, NARROWEST));
    }

    /** {@link #effective(double, Pellet, double, double)} on the pellet's {@link #open} share. */
    public static double effective(double bulk, double open) {
        return bulk / TORTUOSITY * open;
    }

    /** The Thiele modulus of a first-order rate {@code constant} (m³ per kg of catalyst per s) in {@code pellet} at effective diffusivity {@code effective}. */
    public static double modulus(Pellet pellet, double constant, double effective) {
        return pellet.length() * Math.sqrt(constant * pellet.pelletDensity() / effective);
    }

    /** The effectiveness {@code tanh φ / φ}, 1 below {@link #SMALL_MODULUS}; {@code tanh} from its exponential. */
    public static double effectiveness(double modulus) {
        if (modulus < SMALL_MODULUS) return 1;
        double e = DeterministicMath.exp(-2 * modulus);
        return (1 - e) / (1 + e) / modulus;
    }

    /** The effectiveness of {@code constant} in {@code pellet}, 0 where nothing diffuses in. */
    public static double effectiveness(Pellet pellet, double constant, double effective) {
        return effective <= 0 ? 0 : effectiveness(modulus(pellet, constant, effective));
    }
}
