package com.wormzjl.icheme.science.reactor;

import java.util.List;

/**
 * A test thermo that holds the temperature and releases no heat into it (an infinite heat capacity): every flash is at
 * {@code kelvin}, the cuts are the liquid with a case's stated density and viscosity, every other component is gas. For the
 * bed solve against the law check's isothermal plug (K3 part 2, the main thread's decision 3).
 */
final class IsothermalBedThermo implements BedThermo {
    private final BedTable.Axis axis;
    private final double kelvin, liquidDensity, liquidViscosity, gasDensity, gasViscosity;
    private final double[] cutDensity;

    IsothermalBedThermo(BedTable.Axis axis, double kelvin, double liquidDensity, double liquidViscosity, double gasDensity, double gasViscosity, double[] cutDensity) {
        this.axis = axis;
        this.kelvin = kelvin;
        this.liquidDensity = liquidDensity;
        this.liquidViscosity = liquidViscosity;
        this.gasDensity = gasDensity;
        this.gasViscosity = gasViscosity;
        this.cutDensity = cutDensity.clone();
    }

    @Override public List<String> components() {
        return axis.components();
    }

    private Phases phases(double pascal, double[] moles) {
        int n = moles.length;
        double[] liquid = new double[n], gas = new double[n];
        boolean anyLiquid = false, anyGas = false;
        for (int i = 0; i < n; i++) {
            if (axis.cut()[i]) { liquid[i] = moles[i]; anyLiquid |= moles[i] > 0; }
            else { gas[i] = moles[i]; anyGas |= moles[i] > 0; }
        }
        return new Phases(kelvin, pascal, liquid, gas, anyLiquid ? liquidDensity : 0, anyGas ? gasDensity : 0, anyLiquid ? liquidViscosity : 0,
                anyGas ? gasViscosity : 0, 0);
    }

    @Override public Flash tp(double kelvin, double pascal, double[] moles, Runnable checkpoint) {
        checkpoint.run();
        return phases(pascal, moles);
    }

    @Override public Flash ph(double pascal, double joule, double[] moles, double guessKelvin, Runnable checkpoint) {
        checkpoint.run();
        return phases(pascal, moles);
    }

    @Override public double heatCapacity(Phases phases) {
        return Double.POSITIVE_INFINITY;
    }

    @Override public double standardDensity(double[] moles) {
        double mass = 0, volume = 0;
        for (int i = 0; i < moles.length; i++) {
            if (cutDensity[i] > 0 && moles[i] > 0) {
                double m = moles[i] * axis.molarMass()[i];
                mass += m;
                volume += m / cutDensity[i];
            }
        }
        return volume > 0 ? mass / volume : 0;
    }
}
