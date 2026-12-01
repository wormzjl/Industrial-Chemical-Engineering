package com.wormzjl.icheme.runtime.instrument;

import com.wormzjl.icheme.science.fluid.thermo.FluidThermodynamics;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel;
import java.util.concurrent.atomic.LongAdder;

/**
 * A composition sensor's partial molar volumes (batch 2026-12-01-control-system, brief 6, rule B): one evaluation of the
 * model's equation of state on one phase row, through {@code HydrocarbonModel}'s public entries only. It changes nothing of
 * the solver's and keeps nothing between calls.
 */
public final class PartialVolumes {
    private PartialVolumes() {}

    /** The evaluations made, process-wide; a test resets it. */
    static final LongAdder EVALUATIONS = new LongAdder();

    public static long evaluations() { return EVALUATIONS.sum(); }

    static void resetEvaluations() { EVALUATIONS.reset(); }

    /**
     * The kernel's partial molar volumes (m3/mol, water last, 0 where the kernel holds no water) of row {@code row} (0 oil,
     * 1 aqueous, 2 gas) of {@code rows} at (t, p); null where the root cannot be differentiated. The liquid root for both
     * liquids, the gas root for the gas; the compounds carried are those any row holds. The phase's volume also holds the
     * model's water volume correction, which rule B gives to water as the rest.
     */
    public static double[] of(FluidThermodynamics model, double t, double p, double[][] rows, int row) {
        if (rows.length != 3 || row < 0 || row > 2) throw new IllegalArgumentException("Invalid composition rows");
        EVALUATIONS.increment();
        var hydrocarbon = model.hydrocarbon;
        int n = rows[row].length;
        double[] support = new double[n];
        for (var r : rows) {
            if (r.length != n) throw new IllegalArgumentException("Fluid basis mismatch");
            for (int i = 0; i < n; i++) support[i] += r[i];
        }
        boolean gas = false;
        for (double x : rows[2]) gas |= x > 0;
        var terms = hydrocarbon.prepare(t);
        hydrocarbon.carry(terms, support);
        var tangent = hydrocarbon.tangent(t, p, rows[row], row == 2 ? PengRobinsonKernel.Root.VAPOR : PengRobinsonKernel.Root.LIQUID,
                terms, row != 2 && gas);
        if (tangent == null) return null;
        // The kernel's compounds are the conserved basis's, water (last) among them only in a wet list.
        double[] volumes = new double[n];
        int kernel = hydrocarbon.wet() ? n : n - 1;
        for (int i = 0; i < kernel; i++) volumes[i] = tangent.partialMolarVolume(i);
        return volumes;
    }
}
