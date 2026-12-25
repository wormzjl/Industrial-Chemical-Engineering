package com.wormzjl.icheme.science.column.v3.thermo;

import com.wormzjl.icheme.science.column.v3.V3ColumnInput;
import com.wormzjl.icheme.science.thermo.TraceTruncationPolicy;
import java.util.List;

/**
 * The property model of a whole column calculation: the phase properties of {@link V3ThermoModel} and what the route, the
 * audit, the tray hydraulics and the publication read beside them (package C1 of batch 2026-12-25-amine-absorption).
 *
 * <p>The residual, the Jacobian, the seeds and the duties read the narrow {@link V3ThermoModel} alone. A model may add
 * {@link V3ThermoDerivatives}; without it the block Jacobian probes the model by finite differences.</p>
 */
public interface V3ColumnProperties extends V3ThermoModel {
    /**
     * The property model {@code input} asks for, on the current catalog: the one place a column calculation takes its model
     * from. Today it is the PR78 model of the input's package for every input.
     *
     * @throws IllegalArgumentException when the package is unknown or the column cannot run it
     */
    static V3ColumnProperties of(V3ColumnInput input) {
        return V3PengRobinsonThermo.fromRegisteredPackage(input.packageId());
    }

    /** The identity of the model and its data: seeds, digests, the feed flash and published results are keyed on it. */
    String datasetRevision();

    /** Immutable, non-blocking dataset evidence for the audit and the solver diagnostics. */
    List<String> advisoryEvidence();

    /** Whether a state is outside the model's data range; a status only, evaluations continue within the numerical box. */
    boolean outsideDataRange(double temperatureKelvin, double pressurePascal);

    /** The inclusive lower absolute-pressure bound of the model. */
    double minimumPressurePascal();

    /** The inclusive upper absolute-pressure bound of the model. */
    double maximumPressurePascal();

    /**
     * {@link V3ThermoModel#flashTP} under a trace truncation policy, with cooperative cancellation checkpoints. A failed
     * unrestricted reference or a cancellation is never turned into an approximate success.
     */
    V3FlashResult flashTP(double temperatureKelvin, double pressurePascal, double[] overallComposition,
            TraceTruncationPolicy policy, V3ThermoWorkspace workspace, Runnable checkpoint);

    /** Molecular weight of a component of the public axis: the streams' mass flows and the tray hydraulics. */
    double componentMolecularWeightKgPerMol(int publicComponent);

    /** Critical temperature of a component of the public axis: the tray hydraulics' liquid density alone. */
    double componentCriticalTemperatureKelvin(int publicComponent);

    /** Acentric factor of a component of the public axis: the tray hydraulics' liquid density alone. */
    double componentAcentricFactor(int publicComponent);

    /** Standard liquid density of a component of the public axis: the tray hydraulics' liquid density alone. */
    double componentStandardLiquidDensityKgPerCubicMetre(int publicComponent);
}
