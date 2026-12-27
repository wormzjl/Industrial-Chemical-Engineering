package com.wormzjl.icheme.science.adsorption;

import com.wormzjl.icheme.science.fluid.network.NetworkReduction;
import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import java.util.Arrays;
import java.util.List;

/**
 * A bed of an adsorbent record on a gas (batch 2026-12-25-pressure-swing-adsorption, C): the solid on the gas's compounds, the
 * model bed and the readings of its cycles. A sheet's adsorber, a process record's pilot trial and the world's set build their
 * beds here. The bed starts empty: the caller fills it ({@link #fill} as new, or {@link SwingBed#fill}) or restores a kept
 * state ({@link SwingBed#restore}).
 */
public final class AdsorbentBed {
    /** The model bed's cells. */
    public static final int CELLS = 20;
    /** From the product's pressure up to the beds' high pressure, Pa. */
    public static final double PRESSURE_DROP = 5e4;

    /**
     * What a bed reads of its gas, by compound.
     *
     * @param heatCapacity J/(mol K), of the ideal gas
     * @param molarMass    kg/mol
     * @param viscosity    Pa s; only the pressure drop and the lifting speed read it
     */
    public record Gases(double[] heatCapacity, double[] molarMass, double[] viscosity) {
        /** {@code compounds} in the package of {@code model} at {@code kelvin}, with one {@code viscosity} for every compound, the whole gas's. */
        public static Gases of(FluidThermodynamics model, List<String> compounds, double kelvin, double viscosity) {
            int n = compounds.size();
            double[] capacity = new double[n], mass = new double[n], viscosities = new double[n];
            Arrays.fill(viscosities, viscosity);
            for (int i = 0; i < n; i++) {
                String id = compounds.get(i);
                capacity[i] = model.hydrocarbon.evaluator().idealGas(model.hydrocarbon.species().indexOf(id)).heatCapacity(kelvin);
                mass[i] = model.molecularWeight(model.components().indexOf(id));
            }
            return new Gases(capacity, mass, viscosities);
        }
    }

    /** The viscosity of the gas in {@code state}, Pa s. */
    public static double viscosity(FluidThermodynamics model, FluidThermodynamics.State state) {
        return NetworkReduction.viscosity(model, state, new MixtureViscosity.Workspace(), model.defaultParticles());
    }

    private final SwingSolid solid;
    private final SwingBed bed;
    private final Gases gases;

    /** A bed {@code diameter} wide with {@code height} of {@code adsorbent} (m) in {@code cells} cells, empty; the record has an entry for each of {@code compounds}. */
    public AdsorbentBed(Adsorbent adsorbent, List<String> compounds, double diameter, double height, int cells, Gases gases) {
        this.gases = gases;
        solid = SwingSolid.of(adsorbent, compounds);
        bed = new SwingBed(diameter, height, cells, solid, gases.heatCapacity());
    }

    public SwingBed bed() {
        return bed;
    }

    public SwingSolid solid() {
        return solid;
    }

    /** Fills the bed as a new one starts: clean adsorbent in the compound it keeps least of {@code feed}, at the low pressure and the feed's temperature. */
    public void fill(SwingSettings set, SwingCycle.Feed feed) {
        double[] clean = new double[feed.shares().length];
        clean[solid.light(feed.shares(), set.high(), feed.kelvin(), set.adsorptionSeconds())] = 1;
        bed.fill(clean, set.low(), feed.kelvin());
    }

    /** What {@code result} means for the set, {@code light} the product's place among the compounds. */
    public SwingReadings readings(SwingSettings set, SwingCycle.Feed feed, SwingCycle.Result result, int light) {
        return SwingReadings.of(bed, solid, set, feed, result, light, gases.molarMass(), gases.viscosity());
    }
}
