package com.wormzjl.icheme.science.reactor;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.fluid.transport.MixtureViscosity;
import java.util.List;

/**
 * The bed's properties from the fluid engine (K3.2): {@link FluidThermodynamics#equilibriumTP} and
 * {@link FluidThermodynamics#equilibriumPH} on the model's axis (a model taken {@code on} the bed's compounds), each phase's
 * moles, density and viscosity, and the fluid's enthalpy. A null answer, an engine refusal ({@code ThermoRefusal}, an
 * {@code IllegalArgumentException} outside the numerical box or for a basis it cannot carry) and an aqueous phase become
 * {@link BedThermo.Refused}; a checkpoint's cancel passes through. The standard density is the cuts' (components of kind
 * {@code petroleum_fraction}) from their property records.
 *
 * <p>An aqueous phase is refused: the bed's model has one liquid (the oil) and the solubility law is the oil's. The engine's
 * own dissolved hydrogen is never read for a rate (plan T5): only the phase split, the densities, the viscosities and the gas's
 * moles are. One instance serves one solve at a time (its viscosity workspace is its own): a caller makes one per solve, or
 * keeps one per thread (review K3R-08).
 */
public final class EngineBedThermo implements BedThermo {
    private final FluidThermodynamics model;
    private final List<String> components;
    /** Each component's standard liquid density, kg/m³, and molar mass, kg/mol; the density 0 for a component that is no cut. */
    private final double[] cutDensity, molarMass;
    private final MixtureViscosity.Workspace scratch = new MixtureViscosity.Workspace();

    public EngineBedThermo(FluidThermodynamics model) {
        this.model = model;
        this.components = model.components();
        var catalog = model.catalog();
        var pack = catalog.requirePackage(model.domain().packageId());
        int n = components.size();
        cutDensity = new double[n];
        molarMass = model.molecularWeights();
        for (int i = 0; i < n; i++) {
            String id = components.get(i);
            int k = pack.components().indexOf(id);
            if (k >= 0 && catalog.name(id).kind().equals("petroleum_fraction")) cutDensity[i] = pack.properties().get(k).density();
        }
    }

    @Override public List<String> components() {
        return components;
    }

    /** The bed's axis on this thermo's components, in its order: the model's molar masses (kg/mol), the cuts by kind, {@code tags}. */
    public BedTable.Axis axis(List<com.wormzjl.icheme.science.solute.TagKind> tags) {
        boolean[] cut = new boolean[components.size()];
        for (int i = 0; i < cut.length; i++) cut[i] = cutDensity[i] > 0;
        return BedTable.Axis.of(components, molarMass.clone(), cut, tags);
    }

    @Override public Flash tp(double kelvin, double pascal, double[] moles, Runnable checkpoint) {
        FluidThermodynamics.State state;
        try {
            state = model.equilibriumTP(kelvin, pascal, moles, checkpoint, null);
        } catch (IllegalArgumentException refused) {
            return new Refused("TP flash at " + kelvin + " K and " + pascal + " Pa: " + refused.getMessage());
        }
        if (state == null) return new Refused("TP flash at " + kelvin + " K and " + pascal + " Pa did not converge");
        return phases(state);
    }

    @Override public Flash ph(double pascal, double joule, double[] moles, double guessKelvin, Runnable checkpoint) {
        FluidThermodynamics.State state;
        try {
            state = model.equilibriumPH(guessKelvin, pascal, joule, moles, checkpoint);
        } catch (IllegalArgumentException refused) {
            return new Refused("PH flash at " + pascal + " Pa and " + joule + " J: " + refused.getMessage());
        }
        if (state == null) return new Refused("PH flash at " + pascal + " Pa and " + joule + " J did not converge");
        return phases(state);
    }

    @Override public double standardDensity(double[] moles) {
        double mass = 0, volume = 0;
        for (int i = 0; i < moles.length; i++) {
            if (cutDensity[i] > 0 && moles[i] > 0) {
                double m = moles[i] * molarMass[i];
                mass += m;
                volume += m / cutDensity[i];
            }
        }
        return volume > 0 ? mass / volume : 0;
    }

    private Flash phases(FluidThermodynamics.State state) {
        if (FluidThermodynamics.holdsPhase(state, FluidThermodynamics.AQUEOUS))
            return new Refused("free water at the inlet: heat the feed (an aqueous phase at " + state.temperature() + " K and " + state.pressure() + " Pa, and the bed's model has one liquid)");
        boolean liquid = FluidThermodynamics.holdsPhase(state, FluidThermodynamics.OIL), gas = FluidThermodynamics.holdsPhase(state, FluidThermodynamics.GAS);
        int n = components.size();
        double[] liquidMoles = liquid ? FluidThermodynamics.phaseMoles(state, FluidThermodynamics.OIL) : new double[n];
        double[] gasMoles = gas ? FluidThermodynamics.phaseMoles(state, FluidThermodynamics.GAS) : new double[n];
        double liquidDensity = liquid ? model.phaseMass(state, FluidThermodynamics.OIL) / FluidThermodynamics.phaseVolume(state, FluidThermodynamics.OIL) : 0;
        double gasDensity = gas ? model.vaporDensity(state) : 0;
        double liquidViscosity = liquid ? model.phaseViscosity(state, FluidThermodynamics.OIL, scratch, null, model.defaultParticles()) : 0;
        double gasViscosity = gas ? model.vaporViscosity(state, scratch, null) : 0;
        return new Phases(state.temperature(), state.pressure(), liquidMoles, gasMoles, liquidDensity, gasDensity, liquidViscosity, gasViscosity, state.fluidEnthalpy());
    }
}
