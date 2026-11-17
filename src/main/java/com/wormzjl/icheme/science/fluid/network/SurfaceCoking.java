package com.wormzjl.icheme.science.fluid.network;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.reaction.Reaction;
import com.wormzjl.icheme.science.solute.TagModel;
import com.wormzjl.icheme.science.solute.TagSet;
import java.util.List;

/**
 * What the threshold law of surface coking ({@link Reaction.ThresholdDeposit}, batch 2026-11-16-solute-reaction-system,
 * WP4s) reads from a fluid: the oil liquid's properties at a side's hotter end (S4), and the crude's factor {@code p} from
 * the precursors the oil liquid holds (S3, S7). Shared by the walls' reactions ({@code runtime.fluid.Reactions}) and the
 * simulator's design deposit ({@code SheetMetallurgy.designFouling}). Pure; no state.
 *
 * <p>A tag is a share of its carrier's mass (S10): the oil liquid holds of a carrier's tag its share of the carrier's
 * moles, and the tag pass moves tags without changing a cut's moles.</p>
 */
public final class SurfaceCoking {
    private SurfaceCoking() {}

    /** The precursors the factor reads (S3): the resins (S7 only), the asphaltenes and the cores. */
    public static final String RESINS = "resins", ASPHALTENES = "asphaltenes", CORES = "asphaltene_cores";
    /** The chord over which an oil liquid's heat capacity is read, K. */
    static final double CHORD_KELVIN = 1;

    /**
     * An oil liquid's properties: density kg/m3, viscosity Pa s, heat capacity J/kgK, conductivity W/mK, its temperature K
     * and its mass kg.
     */
    public record OilLiquid(double density, double viscosity, double heatCapacity, double conductivity, double temperature, double mass) {}

    /** The heat-side record of {@code records} whose law is the threshold law, or null for none. */
    public static Reaction record(List<Reaction> records) {
        for (var r : records) if (r.law() instanceof Reaction.ThresholdDeposit && r.sites().contains(Reaction.Site.HEAT_SIDE)) return r;
        return null;
    }

    /**
     * {@code state}'s oil liquid's properties, from the calls the liquid film of D15 uses: its slot's viscosity, the petroleum
     * conductivity rule at its temperature ({@link HeatCurve#oilConductivity}), and its heat capacity as the enthalpy chord of
     * the oil liquid alone from two to one {@link #CHORD_KELVIN} below its temperature (an oil at its bubble point is all
     * liquid there). Its viscosity reads {@code particles}, the particle vector of the node it is read at (WP5v). Null without
     * oil liquid, or where a property is refused or not positive and finite.
     */
    public static OilLiquid oilLiquid(FluidThermodynamics model, FluidThermodynamics.State state, double[] particles) {
        if (!FluidThermodynamics.holdsPhase(state, FluidThermodynamics.OIL)) return null;
        int slot = state.slot(FluidThermodynamics.OIL);
        var moles = FluidThermodynamics.phaseMoles(state, FluidThermodynamics.OIL);
        double volume = FluidThermodynamics.phaseVolume(state, FluidThermodynamics.OIL), t = state.temperature(), mass = 0;
        var mw = model.molecularWeights();
        for (int c = 0; c < moles.length; c++) mass += moles[c] * mw[c];
        if (slot < 0 || !(volume > 0) || !(mass > 0)) return null;
        try {
            double mu = model.slotViscosity(state, slot, null, null, particles);
            var low = model.flashTP(t - 2 * CHORD_KELVIN, state.pressure(), moles, () -> {});
            var high = model.flashTP(t - CHORD_KELVIN, state.pressure(), moles, () -> {});
            double cp = (high.enthalpy() - low.enthalpy()) / mass / CHORD_KELVIN;
            double k = HeatCurve.oilConductivity(t);
            if (!(mu > 0) || !(cp > 0) || !Double.isFinite(mu + cp)) return null;
            return new OilLiquid(mass / volume, mu, cp, k, t, mass);
        } catch (IllegalArgumentException refused) {
            return null;
        }
    }

    /**
     * The precursors the oil liquid of {@code state} holds, kg per kg of the oil liquid of mass {@code oilMass}: resins,
     * asphaltenes, cores. {@code held} is the stock's own contents on the carriers' whole moles {@code moles}; null reads
     * the cuts' default contents ({@link TagModel#defaults}, the static path). A tag the axis does not hold reads 0.
     */
    public static double[] precursors(TagModel tags, TagSet held, double[] moles, FluidThermodynamics.State state, double oilMass) {
        var out = new double[3];
        if (!(oilMass > 0)) return out;
        var set = held != null ? held : tags.defaults(moles);
        var oil = FluidThermodynamics.phaseMoles(state, FluidThermodynamics.OIL);
        String[] ids = {RESINS, ASPHALTENES, CORES};
        for (int k = 0; k < 3; k++) {
            int t = index(tags, ids[k]);
            if (t < 0) continue;
            double kg = 0;
            for (int c = 0; c < oil.length && c < moles.length; c++) if (moles[c] > 0 && oil[c] > 0) kg += set.get(t, c) * Math.min(1, oil[c] / moles[c]);
            out[k] = kg / oilMass;
        }
        return out;
    }

    /** The index of tag {@code id} on {@code tags}' axis, -1 for none. */
    public static int index(TagModel tags, String id) {
        for (int t = 0; t < tags.tagCount(); t++) if (tags.tags().get(t).id().equals(id)) return t;
        return -1;
    }

    /** The wetted wall of {@code pipe}, m2: each section's {@code pi d} times its length times its channels. */
    public static double wall(PassiveNetwork.Pipe pipe) {
        double a = 0;
        for (var s : pipe.sections()) a += Math.PI * s.diameter() * s.length() * s.channels();
        return a;
    }
}
