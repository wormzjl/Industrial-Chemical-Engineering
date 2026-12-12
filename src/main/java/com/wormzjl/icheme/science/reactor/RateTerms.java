package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;

/**
 * The pieces of the bed's rate laws that need no catalyst state (K3.5, its part that needs no {@code science/catalyst} class):
 * the sulfur law's hydrogen terms (plan T13; the law check's {@code press}), the Arrhenius factor, a class's intrinsic rate on
 * a pellet's functions, and saturation's equilibrium share and capacity (K0.6; {@code satEq}, {@code satCapacity}). The law
 * constants are the catalytic records' ({@link Reaction.Catalytic}, SI); the pellet's factors are plain numbers. SI: kelvin,
 * mol/m³, Pa.
 */
public final class RateTerms {
    private RateTerms() {
    }

    /** The gas constant, J/(mol K): the law check's value, which its constants were fitted with. */
    public static final double GAS_CONSTANT = 8.314462;

    /** {@code exp(-energy/R (1/T - 1/Tref))}: a rate at {@code kelvin} over its value at {@code referenceKelvin}. */
    public static double arrhenius(double energy, double referenceKelvin, double kelvin) {
        return DeterministicMath.exp(-energy / GAS_CONSTANT * (1 / kelvin - 1 / referenceKelvin));
    }

    /**
     * The sulfur law's hydrogen terms (T13), the same on both routes: {@code C_H2^n / (1 + K kS C_H2S (C_ref / C_H2)^m)²}, the
     * dissolved concentrations {@code hydrogen} and {@code hydrogenSulfide} in mol/m³, {@code n} the record's hydrogen order, {@code m}
     * its ratio power, {@code C_ref} its reference hydrogen (Ma's; 0 with no dissolved hydrogen), {@code K} its hydrogen sulfide constant at {@code kelvin}
     * ({@code K0 exp(heat/R (1/T - 1/T0))}) and {@code pairFactor} the pellet's ({@code kH2S} of its metal pair). In
     * (mol/m³)^n.
     */
    public static double sulfurHydrogen(Reaction.Catalytic law, double kelvin, double hydrogen, double hydrogenSulfide, double pairFactor) {
        if (!(hydrogen > 0)) return 0;
        double ref = law.hydrogenReferenceConcentration(), n = law.hydrogenOrder();
        double h = DeterministicMath.pow(ref, n) * DeterministicMath.pow(hydrogen / ref, n);
        double k = law.hydrogenSulfideConstant() * DeterministicMath.exp(law.hydrogenSulfideHeat() / GAS_CONSTANT * (1 / kelvin - 1 / law.hydrogenSulfideReferenceKelvin())) * pairFactor;
        double inhibition = 1 + k * hydrogenSulfide * DeterministicMath.pow(ref / hydrogen, law.ratioPower());
        return h / (inhibition * inhibition);
    }

    /**
     * A class's intrinsic rate constant on a pellet, m³/(kg s): the record's constant at {@code kelvin} (its energy and reference
     * temperature), times the pellet's sites over the reference catalyst's ({@code siteRatio}), times the two routes on the
     * pellet's functions: {@code d direct termDirect + (1 - d) hydrogenation termHydrogenation}, {@code d} the record's direct
     * share. The terms are {@link #sulfurHydrogen}'s (or the hydrogen to its order for the other families).
     */
    public static double classRate(Reaction.Catalytic law, double kelvin, double siteRatio, double direct, double hydrogenation, double termDirect, double termHydrogenation) {
        double d = law.directShare();
        return law.constant() * arrhenius(law.activationJoulePerMole(), law.referenceKelvin(), kelvin) * siteRatio
                * (d * direct * termDirect + (1 - d) * hydrogenation * termHydrogenation);
    }

    /**
     * Saturation's equilibrium share of the capacity at {@code kelvin} and a hydrogen fugacity of {@code fugacityPascal}:
     * {@code y / (1 - y) = K f^n}, {@code K f^n = exp(n dH/R (1/T - 1/T_half)) (f/f_half)^n} (K0.6).
     */
    public static double saturationShare(Reaction.Catalytic.Saturation law, double kelvin, double fugacityPascal) {
        double n = law.power();
        double k = DeterministicMath.exp(n * law.heatJoulePerMoleHydrogen() / GAS_CONSTANT * (1 / kelvin - 1 / law.halfKelvin()))
                * DeterministicMath.pow(fugacityPascal / law.halfFugacityPascal(), n);
        return k / (1 + k);
    }

    /** The aromatic share of a cut's carbon from its formula: {@code 0.4 (2.2 - H/C)}, in 0 to 1 (K0.6, a fit). */
    public static double aromaticShare(double carbon, double hydrogen) {
        return Math.min(1, Math.max(0, .4 * (2.2 - hydrogen / carbon)));
    }

    /**
     * A cut's capacity for hydrogen, mol per kg: half a mole per mole of aromatic carbon (K0.6), {@code carbon} and
     * {@code hydrogen} the atoms of its formula, {@code molarMass} kg/mol.
     */
    public static double saturationCapacity(double carbon, double hydrogen, double molarMass) {
        return .5 * aromaticShare(carbon, hydrogen) * (carbon / molarMass);
    }
}
