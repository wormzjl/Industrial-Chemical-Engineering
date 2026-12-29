package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;

/**
 * The pieces of the bed's rate laws that need no catalyst state (K3.5, its part that needs no {@code science/catalyst} class):
 * the sulfur law's hydrogen terms (plan T13; the law check's {@code press}), the Arrhenius factor, a class's intrinsic rate on
 * a pellet's functions, and saturation's equilibrium share (K0.6; {@code satEq}). The law constants are a parameter row
 * ({@link BedKinetics.Row}, SI: a catalytic record's through {@link BedKinetics.Row#of}); the pellet's factors are plain numbers.
 * SI: kelvin, mol/m³, Pa.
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
     * What the oil leaves of the sites a family works on, hydrocracking's acid function or saturation's hydrogenation function: {@code 1 / (1 + h + K (N + w A))}, {@code N} the organic nitrogen and {@code A} the
     * ammonia's, kg per kg of oil. The bed's march reads it along a zone, and {@link BedBands} at the inlet for when a table no longer stands.
     *
     * @param constant      {@code K}, per kg of nitrogen a kg of oil
     * @param ammoniaWeight {@code w}, the share of the ammonia's nitrogen that counts
     * @param nitrogen      the organic nitrogen, kg
     * @param ammonia       the ammonia, mol
     * @param atom          nitrogen's molar mass, kg/mol
     * @param oil           the petroleum cuts, kg
     * @param held          {@code h}, what else holds the sites: the aromatics, for saturation; none for cracking
     */
    static double nitrogenInhibition(double constant, double ammoniaWeight, double nitrogen, double ammonia, double atom, double oil, double held) {
        double organic = oil > 0 ? Math.max(0, nitrogen) / oil : 0;
        double basic = oil > 0 ? ammonia * atom / oil : 0;
        return 1 / (1 + held + constant * (organic + ammoniaWeight * basic));
    }

    /** The share of the ammonia's nitrogen that counts beside the organic nitrogen on the sites of {@code law}'s family; 0 where the family names none. */
    static double ammoniaWeight(Reaction.Catalytic law) {
        return law.kernel().map(Reaction.Catalytic.Kernel::ammoniaWeight).or(() -> law.saturation().map(Reaction.Catalytic.Saturation::ammoniaWeight)).orElse(0.0);
    }

    /**
     * The sulfur law's hydrogen terms (T13), the same on both routes: {@code C_H2^n / (1 + K kS C_H2S (C_ref / C_H2)^m)²}, the
     * dissolved concentrations {@code hydrogen} and {@code hydrogenSulfide} in mol/m³, {@code n} the record's hydrogen order, {@code m}
     * its ratio power, {@code C_ref} its reference hydrogen (Ma's; 0 with no dissolved hydrogen), {@code K} its hydrogen sulfide constant at {@code kelvin}
     * ({@code K0 exp(heat/R (1/T - 1/T0))}) and {@code pairFactor} the pellet's ({@code kH2S} of its metal pair). In
     * (mol/m³)^n.
     */
    public static double sulfurHydrogen(BedKinetics.Row law, double kelvin, double hydrogen, double hydrogenSulfide, double pairFactor) {
        if (!(hydrogen > 0)) return 0;
        double ref = law.hydrogenReference(), n = law.hydrogenOrder();
        double h = DeterministicMath.pow(ref, n) * DeterministicMath.pow(hydrogen / ref, n);
        double k = law.sulfideConstant() * DeterministicMath.exp(law.sulfideHeat() / GAS_CONSTANT * (1 / kelvin - 1 / law.sulfideReferenceKelvin())) * pairFactor;
        double inhibition = 1 + k * hydrogenSulfide * DeterministicMath.pow(ref / hydrogen, law.ratioPower());
        return h / (inhibition * inhibition);
    }

    /**
     * A class's intrinsic rate constant on a pellet, m³/(kg s): the record's constant at {@code kelvin} (its energy and reference
     * temperature), times the pellet's sites over the reference catalyst's ({@code siteRatio}), times the two routes on the
     * pellet's functions: {@code d direct termDirect + (1 - d) hydrogenation termHydrogenation}, {@code d} the record's direct
     * share. The terms are {@link #sulfurHydrogen}'s (or the hydrogen to its order for the other families).
     */
    public static double classRate(BedKinetics.Row law, double kelvin, double siteRatio, double direct, double hydrogenation, double termDirect, double termHydrogenation) {
        double d = law.directShare();
        return law.constant() * arrhenius(law.activation(), law.referenceKelvin(), kelvin) * siteRatio
                * (d * direct * termDirect + (1 - d) * hydrogenation * termHydrogenation);
    }

    /**
     * Saturation's equilibrium share of the capacity at {@code kelvin} and a hydrogen fugacity of {@code fugacityPascal}:
     * {@code y / (1 - y) = K f^n}, {@code K f^n = exp(n dH/R (1/T - 1/T_half)) (f/f_half)^n} (K0.6); 1 where {@code K f^n}
     * overflows.
     */
    public static double saturationShare(Reaction.Catalytic.Saturation law, double kelvin, double fugacityPascal) {
        double n = law.power();
        double k = DeterministicMath.exp(n * law.heatJoulePerMoleHydrogen() / GAS_CONSTANT * (1 / kelvin - 1 / law.halfKelvin()))
                * DeterministicMath.pow(fugacityPascal / law.halfFugacityPascal(), n);
        return k == Double.POSITIVE_INFINITY ? 1 : k / (1 + k);
    }
}
