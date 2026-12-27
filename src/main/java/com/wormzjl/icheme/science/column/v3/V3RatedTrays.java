package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import java.util.Locale;
import java.util.function.BiFunction;

/**
 * The rate law's trays ({@link V3AbsorberEfficiencies}) for a column that boils its water: a stripper, a regenerator. The efficiencies
 * are lagged as an absorber's are: a pass takes those of the profile before and the request stands where its own profile implies the
 * ones it took. A request without a diameter has no tray for the law to read; its trays are equilibrium trays, as those of an
 * oil are.
 */
public final class V3RatedTrays {
    private V3RatedTrays() {}

    /**
     * The outcome of {@code input} on the trays its own profile implies. {@code solve} is one pass, of a request and the profile it starts
     * from or null. {@code warm} gives the first pass its efficiencies; without it, or where that pass fails, the first is on equilibrium
     * trays. A later pass that fails, and a profile the law refuses, leave the pass before with a notice.
     */
    public static V3ColumnOutcome solve(V3ColumnInput input, V3NeuralSeed warm, BiFunction<V3ColumnInput, V3NeuralSeed, V3ColumnOutcome> solve) {
        if (input.absorber() || input.trayEfficiencies() != null || !input.usesTrayHydraulics() || !V3AbsorberEfficiencies.served(input)) return solve.apply(input, warm);
        V3NeuralSeed seed = warm;
        V3TrayEfficiencies taken = ofWarm(input, warm);
        V3ColumnOutcome.Success last = null;
        double apart = Double.NaN;
        for (int pass = 1; pass <= 1 + V3AbsorberEfficiencies.MAXIMUM_PASSES; pass++) {
            V3ColumnOutcome outcome = solve.apply(taken == null ? input : input.withTrayEfficiencies(taken), seed);
            if (!(outcome instanceof V3ColumnOutcome.Success success)) {
                // Null of a solve that gives no answer to report ({@link V3ColumnCalculator#calculatePressureRise}).
                var failure = (V3ColumnOutcome.Failure) outcome;
                if (last != null) return last.withNotice(String.format(Locale.ROOT, "Warning: the trays' efficiencies have not settled: solve %d, on those of solve %d, failed (%s)",
                        pass, pass - 1, failure == null ? "no answer" : failure.code()));
                if (taken == null || failure != null && V3ColumnCalculator.endsTheRequest(failure)) return outcome;
                taken = null;
                continue;
            }
            V3NeuralSeed profile = success.result().warmSeed().orElseThrow();
            V3TrayEfficiencies own;
            try {
                own = V3AbsorberEfficiencies.of(profile);
            } catch (V3ThermoException | IllegalArgumentException refused) {
                return success.withNotice("Warning: the trays' efficiencies stand as this solve took them, since its profile gives none: "
                        + V3SolveReport.boundedSummary(refused.getMessage()));
            }
            if (taken != null && (apart = V3AbsorberEfficiencies.apart(taken, own)) < V3AbsorberEfficiencies.SETTLED_EFFICIENCY) return success;
            last = success;
            seed = profile;
            taken = own;
        }
        return last.withNotice(String.format(Locale.ROOT, "Warning: the trays' efficiencies have not settled: the last solve's are still %.3f from its profile's", apart));
    }

    /** What the last accepted profile implies on this request's trays; null where it is of others or implies none. */
    private static V3TrayEfficiencies ofWarm(V3ColumnInput input, V3NeuralSeed warm) {
        if (warm == null || warm.input().stageCount() != input.stageCount() || !warm.input().componentBasis().equals(input.componentBasis())) return null;
        try {
            return V3AbsorberEfficiencies.of(warm);
        } catch (V3ThermoException | IllegalArgumentException refused) {
            return null;
        }
    }
}
