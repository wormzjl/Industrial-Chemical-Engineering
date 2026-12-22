package com.wormzjl.icheme.science.reactor;

/**
 * A bed state's two phases (K3.2): the liquid's and the gas's moles by component on the thermo's axis, each phase's density
 * (kg/m³) and viscosity (Pa s), 0 for a phase the state does not hold; the enthalpy of the whole (J, the property model's
 * datum), the temperature (K) and the pressure (Pa). The arrays belong to the record: callers must not change them.
 */
public record Phases(double kelvin, double pascal, double[] liquidMoles, double[] gasMoles, double liquidDensity, double gasDensity,
                     double liquidViscosity, double gasViscosity, double enthalpy) implements BedThermo.Flash {
    public Phases {
        if (liquidMoles.length != gasMoles.length) throw new IllegalArgumentException("phases: the liquid's and the gas's axes differ");
    }

    /** The moles of both phases, component by component. */
    public double[] moles() {
        var all = new double[liquidMoles.length];
        for (int i = 0; i < all.length; i++) all[i] = liquidMoles[i] + gasMoles[i];
        return all;
    }

    /** Whether the state holds liquid. */
    public boolean holdsLiquid() {
        for (double n : liquidMoles) if (n > 0) return true;
        return false;
    }

    /** Whether the state holds gas. */
    public boolean holdsGas() {
        for (double n : gasMoles) if (n > 0) return true;
        return false;
    }

    /**
     * The partial pressure of component {@code i} in the gas, Pa: its mole share of the gas times the pressure ({@code y_i P}; the
     * engine has no partial-pressure accessor). 0 where the state holds no gas.
     */
    public double partialPressure(int i) {
        double total = 0;
        for (double n : gasMoles) total += n;
        return total > 0 ? gasMoles[i] / total * pascal : 0;
    }
}
