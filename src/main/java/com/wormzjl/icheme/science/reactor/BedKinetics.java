package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.catalyst.Activity;
import com.wormzjl.icheme.science.catalyst.Pellet;
import com.wormzjl.icheme.science.catalyst.PoreDiffusion;
import com.wormzjl.icheme.science.math.DeterministicMath;
import com.wormzjl.icheme.science.reaction.Reaction;

/**
 * The rate of a catalytic record on a bed slice (K3.5): the record's constant, energy and hydrogen terms
 * ({@link RateTerms}) on the dissolved concentrations ({@link Solubility}), the pellet's sites and functions against the
 * reference catalyst's, the slice's wear ({@code science/catalyst.Activity}), pore diffusion and the effectiveness
 * ({@code PoreDiffusion}), and the wetting as the law check applies it ({@code o.wet} in {@code hds} and {@code hdn}: a factor
 * on the effective constant). First order in the class's amount. SI: a constant in m³ per kg of catalyst per s. Pure.
 */
public final class BedKinetics {
    private BedKinetics() {
    }

    /** A slice's liquid: its temperature (K), viscosity (Pa s), dissolved hydrogen and hydrogen sulfide (mol/m³) and the wetted share of the pellets. */
    public record Liquid(double kelvin, double viscosity, double hydrogen, double hydrogenSulfide, double wetting) {
    }

    /**
     * What a slice's wear leaves for the sulfur, nitrogen, saturation and cracking laws: the share of the fresh sites that work
     * and the effective diffusivity (m²/s) of a molecule of a diameter (m) with a bulk diffusivity (m²/s).
     */
    public interface Pores {
        double sites();

        double effective(double bulk, double diameter);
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
        };
    }

    /**
     * A first-order rate on a slice: the intrinsic constant on the slice's sites, the effectiveness, the constant that acts
     * ({@code intrinsic × effectiveness × wetting}) and the hydrogen one unit converted takes (mol per mol of the atom; the
     * routes weighted by their rates where the record names two).
     */
    public record Rate(double intrinsic, double effectiveness, double constant, double hydrogen) {
    }

    /**
     * The reacting molecule's diameter, m: a fixed carrier's, or the cut's own from its molar mass (kg/mol) and standard
     * density (kg/m³), the law check's {@code dMol} on the cut's specific gravity in g/cm³.
     */
    public static double diameter(Reaction.Catalytic law, double molarMass, double standardDensity) {
        return law.size().ownMolecule() ? PoreDiffusion.moleculeDiameter(molarMass, Solubility.gravity(standardDensity) * 1000) : law.size().diameterMetres();
    }

    /**
     * The hydrogen terms of {@code law} on {@code liquid}: the sulfur law's (plan T13) where the record has a hydrogen sulfide
     * term, else the dissolved hydrogen to the record's order.
     */
    public static double hydrogenTerm(Reaction.Catalytic law, Pellet pellet, Liquid liquid) {
        return law.hydrogenSulfideConstant() > 0 ? RateTerms.sulfurHydrogen(law, liquid.kelvin, liquid.hydrogen, liquid.hydrogenSulfide, pellet.hydrogenSulfide())
                : DeterministicMath.pow(liquid.hydrogen, law.hydrogenOrder());
    }

    /**
     * A desulfurisation or denitrogenation record's rate on a slice of {@code pellet} (whose fresh sites are counted against
     * {@code reference}'s, the record's reference catalyst) worn to {@code pores}, for a molecule of {@code diameter} (m). The
     * law check's {@code hds} and {@code hdn}: {@code k = constant × arrhenius × sites/reference × (d direct + (1 - d)
     * hydrogenation) × term × share of sites working}; {@code η = tanh φ / φ} on the slice's effective diffusivity.
     */
    public static Rate first(Reaction.Catalytic law, Pellet pellet, Pellet reference, Pores pores, Liquid liquid, double diameter) {
        double term = hydrogenTerm(law, pellet, liquid);
        double intrinsic = RateTerms.classRate(law, liquid.kelvin, pellet.sites() / reference.sites(), pellet.direct(), pellet.hydrogenation(), term, term) * pores.sites();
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
}
