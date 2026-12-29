package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.Activity;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.PoreDiffusion;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;

import java.util.function.DoubleUnaryOperator;

/**
 * The rate of a catalytic class in a bed zone (K3.5): its parameter row's constant, energy and hydrogen terms
 * ({@link Row}, {@link RateTerms}) on the dissolved concentrations ({@link Solubility}), the pellet's sites and functions against the
 * reference catalyst's, the zone's wear ({@code science/catalyst.Activity}), pore diffusion and the effectiveness
 * ({@code PoreDiffusion}), and the wetting as the law check applies it ({@code o.wet} in {@code hds} and {@code hdn}: a factor
 * on the effective constant). First order in the class's amount. SI: a constant in m³ per kg of catalyst per s. Pure.
 */
public final class BedKinetics {
    private BedKinetics() {
    }

    /**
     * A class's parameters, SI: the constant (m³/(kg s) (m³/mol)^order on the reference catalyst's sites), its energy (J/mol)
     * and reference temperature (K), the direct route's share, the reacting molecule ({@code size}), the hydrogen order and
     * reference concentration (mol/m³), the ratio power, the hydrogen sulfide constant (m³/mol; 0: none), its reference
     * temperature and heat, and the hydrogen one unit takes (per unit, or by route). One row per class: a record's through
     * {@link #of}; the tests build rows from the law check's classes.
     */
    public record Row(double constant, double activation, double referenceKelvin, double directShare, Reaction.Catalytic.Size size,
                      double hydrogenOrder, double hydrogenReference, double ratioPower, double sulfideConstant, double sulfideReferenceKelvin,
                      double sulfideHeat, double hydrogenPerUnit, double hydrogenDirect, double hydrogenHydrogenation) {
        /** {@code law}'s row. */
        public static Row of(Reaction.Catalytic law) {
            return new Row(law.constant(), law.activationJoulePerMole(), law.referenceKelvin(), law.directShare(), law.size(), law.hydrogenOrder(),
                    law.hydrogenReferenceConcentration(), law.ratioPower(), law.hydrogenSulfideConstant(), law.hydrogenSulfideReferenceKelvin(),
                    law.hydrogenSulfideHeat(), law.hydrogenPerUnit(), law.hydrogenDirect(), law.hydrogenHydrogenation());
        }
    }

    /** The liquid at a point of the march: its temperature (K), viscosity (Pa s), dissolved hydrogen and hydrogen sulfide (mol/m³) and the wetted share of the pellets. */
    public record Liquid(double kelvin, double viscosity, double hydrogen, double hydrogenSulfide, double wetting) {
    }

    /**
     * What a zone's wear leaves for the sulfur, nitrogen, saturation and cracking laws: the share of the fresh sites that work
     * and the effective diffusivity (m²/s) of a molecule of a diameter (m) with a bulk diffusivity (m²/s).
     */
    public interface Pores {
        double sites();

        double effective(double bulk, double diameter);

        /** {@link #effective} of a molecule of {@code diameter} as a function of its bulk diffusivity: what a march calls again and again. */
        default DoubleUnaryOperator effective(double diameter) {
            return bulk -> effective(bulk, diameter);
        }
    }

    /** {@code activity}'s pores in {@code pellet}: its sites and its mouth layer and core in series ({@link Activity#effective}). */
    public static Pores pores(Pellet pellet, Activity activity) {
        return new Pores() {
            @Override public double sites() {
                return activity.sites();
            }

            @Override public double effective(double bulk, double diameter) {
                return activity.effective(bulk, pellet, diameter);
            }

            @Override public DoubleUnaryOperator effective(double diameter) {
                return activity.effective(pellet, diameter);
            }
        };
    }

    /**
     * A first-order rate in a zone: the intrinsic constant on the zone's sites, the effectiveness, the constant that acts
     * ({@code intrinsic × effectiveness × wetting}) and the hydrogen one unit converted takes (mol per mol of the atom; the
     * routes weighted by their rates where the record names two).
     */
    public record Rate(double intrinsic, double effectiveness, double constant, double hydrogen) {
    }

    /**
     * The reacting molecule's diameter, m: a fixed carrier's, or the cut's own from its molar mass (kg/mol) and standard
     * density (kg/m³), the law check's {@code dMol} on the cut's specific gravity in g/cm³.
     */
    public static double diameter(Row law, double molarMass, double standardDensity) {
        return law.size().ownMolecule() ? PoreDiffusion.moleculeDiameter(molarMass, Solubility.gravity(standardDensity) * 1000) : law.size().diameterMetres();
    }

    /**
     * The hydrogen terms of {@code law} on {@code liquid}: the sulfur law's (plan T13) where the record has a hydrogen sulfide
     * term, else the dissolved hydrogen to the record's order.
     */
    public static double hydrogenTerm(Row law, Pellet pellet, Liquid liquid) {
        return law.sulfideConstant() > 0 ? RateTerms.sulfurHydrogen(law, liquid.kelvin, liquid.hydrogen, liquid.hydrogenSulfide, pellet.hydrogenSulfide())
                : DeterministicMath.pow(liquid.hydrogen, law.hydrogenOrder());
    }

    /**
     * A desulfurisation, denitrogenation or deoxygenation record's rate on {@code pellet} (whose fresh sites are counted against
     * {@code reference}'s, the record's reference catalyst) worn to {@code pores}, for a molecule of {@code diameter} (m). The
     * law check's {@code hds} and {@code hdn}: {@code k = constant × arrhenius × sites/reference × (d direct + (1 - d)
     * hydrogenation) × term × share of sites working}; {@code η = tanh φ / φ} on the zone's effective diffusivity.
     */
    public static Rate first(Row law, Pellet pellet, Pellet reference, Pores pores, Liquid liquid, double diameter) {
        double intrinsic = intrinsic(law, pellet, reference, pores, liquid);
        double effective = pores.effective(PoreDiffusion.bulk(liquid.kelvin, liquid.viscosity, diameter), diameter);
        double eta = PoreDiffusion.effectiveness(pellet, intrinsic, effective);
        double hydrogen;
        if (law.hydrogenPerUnit() > 0) hydrogen = law.hydrogenPerUnit();
        else {
            double d = law.directShare(), direct = d * pellet.direct(), hydrogenation = (1 - d) * pellet.hydrogenation(); // the routes' common term cancels
            hydrogen = (law.hydrogenDirect() * direct + law.hydrogenHydrogenation() * hydrogenation) / (direct + hydrogenation);
        }
        return new Rate(intrinsic, eta, intrinsic * eta * liquid.wetting, hydrogen);
    }

    /** {@link #first}'s intrinsic constant on the zone's sites: the same for every molecule {@code law} takes. */
    static double intrinsic(Row law, Pellet pellet, Pellet reference, Pores pores, Liquid liquid) {
        double term = hydrogenTerm(law, pellet, liquid);
        return RateTerms.classRate(law, liquid.kelvin, pellet.sites() / reference.sites(), pellet.direct(), pellet.hydrogenation(), term, term) * pores.sites();
    }

    /**
     * The rate of a cut's saturated share, 1/s of the unit {@code constant} has: {@code constant} on the oil's standard volume and the zone's sites, {@code volume} what carries
     * it to m³/(kg s) of the liquid, as the sulfur classes' constants. The first {@link Reaction.Catalytic.Saturation#firstStepShare} of the capacity runs toward the equilibrium
     * {@code share} at that constant, and the whole share toward it at {@link Reaction.Catalytic.Saturation#laterStepsRate} of it; each step diffuses at its own constant. One
     * expression, continuous in the share {@code held}: at the first step's end only its slope changes. No step runs back.
     */
    static double saturation(Reaction.Catalytic.Saturation law, double constant, double volume, double share, double held, Pellet pellet, DoubleUnaryOperator effective, Liquid liquid, double diameter) {
        double first = Math.max(0, Math.min(share, law.firstStepShare()) - held), all = Math.max(0, share - held), rate = 0;
        if (first > 0) rate += constant(constant * volume, pellet, effective, liquid, diameter) * first;
        if (all > 0) rate += constant(constant * volume * law.laterStepsRate(), pellet, effective, liquid, diameter) * all;
        return rate / volume;
    }

    /** {@link #first}'s acting constant from its {@code intrinsic} one, for a molecule of {@code diameter} (m) whose effective diffusivity is {@code effective}. */
    static double constant(double intrinsic, Pellet pellet, DoubleUnaryOperator effective, Liquid liquid, double diameter) {
        return intrinsic * PoreDiffusion.effectiveness(pellet, intrinsic, effective.applyAsDouble(PoreDiffusion.bulk(liquid.kelvin, liquid.viscosity, diameter))) * liquid.wetting;
    }
}
