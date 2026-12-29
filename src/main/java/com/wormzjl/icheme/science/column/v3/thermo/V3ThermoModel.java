package com.wormzjl.icheme.science.column.v3.thermo;

import com.wormzjl.icheme.science.column.v3.V3ComponentBasis;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;

/** Narrow immutable hydrocarbon thermodynamic boundary for V3; free-water steam is handled by {@link V3WaterProperties}. */
public interface V3ThermoModel {
    V3ComponentBasis componentBasis();

    V3ThermoWorkspace newWorkspace();

    V3FugacityResult fugacity(
            double temperatureKelvin, double pressurePascal, double[] composition, Root phase,
            V3ThermoWorkspace workspace);

    double molarEnthalpy(
            double temperatureKelvin, double pressurePascal, double[] composition, Root phase,
            V3ThermoWorkspace workspace);

    V3FlashResult flashTP(
            double temperatureKelvin, double pressurePascal, double[] overallComposition, V3ThermoWorkspace workspace);

    /**
     * Wilson's K of every component of the public axis: a start for a seed whose two phases are one fluid, never a property. A
     * model that forwards to another forwards this too. Null, the default, for a model that has none: the water trays' own, whose liquid and
     * gas are never one fluid.
     */
    default double[] wilsonRatios(double temperatureKelvin, double pressurePascal, V3ThermoWorkspace workspace) {
        return null;
    }
}
