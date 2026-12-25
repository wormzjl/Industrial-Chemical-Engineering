package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.thermo.TraceTruncationPolicy;
import java.util.List;

/**
 * A manufactured property model that meets the auditor: it writes the phase properties, and has no evidence, no data range
 * and no component data. A tray hydraulics test needs a registered package.
 */
interface V3ManufacturedProperties extends V3ColumnProperties {
    @Override default String datasetRevision() { return "manufactured"; }
    @Override default List<String> advisoryEvidence() { return List.of(); }
    @Override default boolean outsideDataRange(double temperatureKelvin, double pressurePascal) { return false; }
    @Override default double minimumPressurePascal() { return Double.MIN_NORMAL; }
    @Override default double maximumPressurePascal() { return Double.MAX_VALUE; }

    @Override default V3FlashResult flashTP(double temperatureKelvin, double pressurePascal, double[] overallComposition,
            TraceTruncationPolicy policy, V3ThermoWorkspace workspace, Runnable checkpoint) {
        throw noComponentData();
    }

    @Override default double componentMolecularWeightKgPerMol(int publicComponent) { throw noComponentData(); }
    @Override default double componentCriticalTemperatureKelvin(int publicComponent) { throw noComponentData(); }
    @Override default double componentAcentricFactor(int publicComponent) { throw noComponentData(); }
    @Override default double componentStandardLiquidDensityKgPerCubicMetre(int publicComponent) { throw noComponentData(); }

    private static UnsupportedOperationException noComponentData() {
        return new UnsupportedOperationException("a manufactured model has no component data and no truncated flash");
    }
}
