package com.wormzjl.icheme.science.column.v3;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An absorber in a running unit (plan A2 of batch 2026-12-25-amine-absorption): one call per solve. The tray efficiencies of the
 * acid gases, the oil that condenses on the trays and the solvent the treated gas carries over are lagged: a solve takes them
 * from the last accepted profile ({@link Lagged}) and returns those of its own. The unit keeps nothing else between two solves.
 *
 * <p>Without a profile it is a first solve, which repeats until the treated gas stands ({@link V3AbsorberEfficiencies#solve}).
 * With one it is a single solve; where the state moved much since, {@link Answer#settled} is false and the same request, asked
 * again on the answer's own values, comes to what a first solve finds. An absorber on an oil has
 * nothing lagged: its trays are equilibrium trays.</p>
 */
public final class V3AbsorberRun {
    private V3AbsorberRun() {}

    /**
     * What a solve leaves to the next: its accepted profile, and the efficiencies and the foaming that the profile implies, each null
     * for a column without. State, which a first solve makes again.
     */
    public record Lagged(V3NeuralSeed profile, V3TrayEfficiencies efficiencies, V3Foaming foaming) {}

    /**
     * @param outcome the solved column, or the typed failure
     * @param next    what the next solve takes; null for a failure, after which the caller keeps what it had
     * @param passes  the solves behind the outcome
     * @param settled whether the next solve of this same request would give the same; false for a failure
     */
    public record Answer(V3ColumnOutcome outcome, Lagged next, int passes, boolean settled) {}

    /**
     * Solves {@code input}, which states its solvent's foaming or none and no tray efficiencies. {@code last} is the
     * {@link Answer#next} of the solve before, or null. One of another set of components or trays is no start, nor one that carries over all
     * that is fed; one on which the request fails gives way to a first solve, whose answer or failure is the request's own. A request
     * refused as such is not asked again.
     */
    public static Answer solve(V3ColumnInput input, Lagged last, V3SolveControl control) {
        if (input.absorber() && !V3AbsorberEfficiencies.served(input) && input.trayEfficiencies() == null) return onEquilibriumTrays(input, last, control);
        var solved = new AtomicReference<V3AbsorberEfficiencies.Solved>();
        int passes = 0;
        if (input.absorber() && input.trayEfficiencies() == null && serves(last, input)) {
            V3Foaming foaming = input.foaming() == null ? null
                    : input.foaming().with(last.foaming().condensingOil(), last.foaming().carriedOverMolPerSecond());
            V3ColumnOutcome outcome = V3AbsorberEfficiencies.solveOn(input.copy().foaming(foaming).build(), last.profile(), last.efficiencies(), control, solved);
            if (outcome instanceof V3ColumnOutcome.Success || outcome instanceof V3ColumnOutcome.Failure failure && V3ColumnCalculator.endsTheRequest(failure)) {
                return answer(outcome, solved.get(), solved.get() == null ? 1 : solved.get().passes());
            }
            passes = 1;
        }
        V3ColumnOutcome outcome = V3AbsorberEfficiencies.solve(input, control, solved);
        return answer(outcome, solved.get(), passes + (solved.get() == null ? 1 : solved.get().passes()));
    }

    private static Answer answer(V3ColumnOutcome outcome, V3AbsorberEfficiencies.Solved solved, int passes) {
        if (outcome instanceof V3ColumnOutcome.Failure) return new Answer(outcome, null, passes, false);
        return new Answer(outcome, new Lagged(solved.profile(), solved.implied(), solved.foaming()), passes, solved.settled());
    }

    private static Answer onEquilibriumTrays(V3ColumnInput input, Lagged last, V3SolveControl control) {
        V3ColumnOutcome outcome = V3ColumnCalculator.calculateWithStrategy(input, control, V3SolveStrategy.DRIFT_SPEC, last == null ? null : last.profile(),
                V3ColumnCalculator.DEFAULT_LIQUID_SUPPLY_SCREEN_RATIO);
        if (!(outcome instanceof V3ColumnOutcome.Success success)) return new Answer(outcome, null, 1, false);
        return new Answer(outcome, new Lagged(success.result().warmSeed().orElseThrow(), null, null), 1, true);
    }

    /** Whether the values stand on this request's trays, for its gases, with its foaming, and leave it solvent. */
    private static boolean serves(Lagged last, V3ColumnInput input) {
        return last != null && last.efficiencies() != null && (input.foaming() == null || last.foaming() != null)
                && last.profile().input().stageCount() == input.stageCount() && last.profile().input().componentBasis().equals(input.componentBasis())
                && (input.foaming() == null || last.foaming().carriedOverMolPerSecond() < Arrays.stream(input.totalFeedFlowsMolPerSecond()).sum());
    }
}
