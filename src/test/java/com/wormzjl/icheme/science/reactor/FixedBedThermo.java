package com.wormzjl.icheme.science.reactor;

import java.util.List;

/**
 * The tests' {@link BedThermo} (K3.2): stated properties, no engine. A component is gas or liquid by a fixed flag; each phase
 * has one density and one viscosity; the enthalpy is {@code sum n_i cp_i (T - T0)} in index order, so a PH flash inverts a TP
 * flash exactly ({@code T = T0 + H / sum n_i cp_i}) and gives back the enthalpy it was asked. The standard density mixes the
 * cuts (components with a standard density above 0) by volume, as {@link EngineBedThermo} does.
 */
final class FixedBedThermo implements BedThermo {
    private final List<String> components;
    private final double[] molarMass, heatCapacity, cutDensity;
    private final boolean[] gas;
    private final double liquidDensity, gasDensity, liquidViscosity, gasViscosity, referenceKelvin;

    FixedBedThermo(List<String> components, double[] molarMass, boolean[] gas, double[] heatCapacity, double[] cutDensity,
                   double liquidDensity, double gasDensity, double liquidViscosity, double gasViscosity, double referenceKelvin) {
        this.components = List.copyOf(components);
        this.molarMass = molarMass.clone(); this.gas = gas.clone(); this.heatCapacity = heatCapacity.clone(); this.cutDensity = cutDensity.clone();
        this.liquidDensity = liquidDensity; this.gasDensity = gasDensity; this.liquidViscosity = liquidViscosity; this.gasViscosity = gasViscosity;
        this.referenceKelvin = referenceKelvin;
    }

    /**
     * Hydrogen, hydrogen sulfide, ammonia and three diesel cuts with stated properties: the oil 683 kg/m³ and 0.17 mPa s and the
     * gas 7 kg/m³ (the law check's diesel bed at 345 °C and 6 MPa, its case {@code hydraulics}), heat capacities of 29, 36 and 38
     * J/(mol K) for the gases and 2.9 kJ/(kg K) for the cuts.
     */
    static FixedBedThermo diesel() {
        var names = List.of("Hydrogen", "HydrogenSulfide", "Ammonia", "crude_pc05", "crude_pc06", "crude_pc07");
        double[] m = {.002016, .034081, .017031, .197, .245, .300};
        double[] cp = {29, 36, 38, 2900 * .197, 2900 * .245, 2900 * .300};
        return new FixedBedThermo(names, m, new boolean[]{true, true, true, false, false, false}, cp, new double[]{0, 0, 0, 850, 870, 890},
                682.7, 7.0, 1.7e-4, 1.6e-5, 298.15);
    }

    @Override public List<String> components() {
        return components;
    }

    private double capacity(double[] moles) {
        double c = 0;
        for (int i = 0; i < moles.length; i++) c += moles[i] * heatCapacity[i];
        return c;
    }

    private Phases phases(double kelvin, double pascal, double[] moles, double enthalpy) {
        int n = moles.length;
        double[] liquid = new double[n], vapour = new double[n];
        boolean anyLiquid = false, anyGas = false;
        for (int i = 0; i < n; i++) {
            if (gas[i]) { vapour[i] = moles[i]; anyGas |= moles[i] > 0; }
            else { liquid[i] = moles[i]; anyLiquid |= moles[i] > 0; }
        }
        return new Phases(kelvin, pascal, liquid, vapour, anyLiquid ? liquidDensity : 0, anyGas ? gasDensity : 0,
                anyLiquid ? liquidViscosity : 0, anyGas ? gasViscosity : 0, enthalpy);
    }

    @Override public Flash tp(double kelvin, double pascal, double[] moles, Runnable checkpoint) {
        checkpoint.run();
        if (!(kelvin > 0 && pascal > 0)) return new Refused("a state at " + kelvin + " K and " + pascal + " Pa");
        return phases(kelvin, pascal, moles, capacity(moles) * (kelvin - referenceKelvin));
    }

    @Override public Flash ph(double pascal, double joule, double[] moles, double guessKelvin, Runnable checkpoint) {
        checkpoint.run();
        double c = capacity(moles), kelvin = referenceKelvin + joule / c;
        if (!(c > 0 && kelvin > 0 && pascal > 0)) return new Refused("no temperature holds " + joule + " J");
        return phases(kelvin, pascal, moles, joule);
    }

    @Override public double heatCapacity(Phases phases) {
        return capacity(phases.moles());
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
}
