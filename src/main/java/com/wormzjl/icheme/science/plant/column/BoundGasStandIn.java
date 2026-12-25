package com.wormzjl.icheme.science.plant.column;

import com.wormzjl.icheme.science.solute.AmineLaw;

/**
 * Stands in for the shared split of a solvent's gas into bound and molecular, {@code science/solute/BoundGas}, until that class is
 * merged (batch 2026-12-25-amine-absorption): the same calls, moles in and out. {@link SolventService} is its one caller. The gas in
 * ions is bound as far as the protonated amine and the carbamate balance those ions; the rest of the ions belong to water's own.
 */
final class BoundGasStandIn {
    record Split(double boundCarbonDioxide, double boundHydrogenSulfide) {}
    record Amine(AmineLaw.Amine law) {}
    static Amine amine(String id) {
        return new Amine(switch (id) { case "Monoethanolamine" -> AmineLaw.MEA; case "Diethanolamine" -> AmineLaw.DEA; case "Methyldiethanolamine" -> AmineLaw.MDEA; default -> throw new IllegalArgumentException(id); });
    }
    static Split split(Amine amine, double kelvin, double water, double a, double c, double s, double anion) {
        double kg = water * 0.0180153, trace = 1e-14 * a / kg;
        var state = new AmineLaw.State();
        AmineLaw.solve(amine.law(), kelvin, a / kg, Math.max(c / kg, trace), Math.max(s / kg, trace), anion / kg, state);
        if (!state.converged) throw new IllegalArgumentException("no split");
        double p = state.molality(AmineLaw.Species.PROTONATED_AMINE) + state.molality(AmineLaw.Species.CARBAMATE), h = state.molality(AmineLaw.Species.HYDROGEN_ION), f = p / (p + h);
        return new Split(c > 0 ? kg * f * (state.molality(AmineLaw.Species.BICARBONATE) + state.molality(AmineLaw.Species.CARBONATE) + state.molality(AmineLaw.Species.CARBAMATE)) : 0,
                s > 0 ? kg * f * state.molality(AmineLaw.Species.BISULFIDE) : 0);
    }
}
