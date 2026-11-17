package com.wormzjl.icheme.science.combustion;

/**
 * A reactor's outlet (CK-1): the species' amounts, mol/s; the carbon used, mol/s, in all and by step (0 for a gas step);
 * the outlet temperature, K; the standard heat released, {@code -sum dn_i Hf_i} on the records' formation enthalpies (carbon
 * 0), W; the rate evaluations; the steps rejected and forced; for a stirred zone whether it came to rest (a plug: true); and
 * whether a gas step ran below its fit (the caller's notice).
 */
public record Result(double[] amounts, double carbon, double[] carbonByStep, double kelvin, double standardHeat, long evaluations, int rejected, int forced,
                     boolean atRest, boolean belowFit) {
    public Result {
        amounts = amounts.clone(); carbonByStep = carbonByStep.clone();
    }

    @Override public double[] amounts() { return amounts.clone(); }

    @Override public double[] carbonByStep() { return carbonByStep.clone(); }
}
