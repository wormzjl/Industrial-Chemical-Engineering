package com.wormzjl.icheme.science.column.v3;

import static com.wormzjl.icheme.science.column.v3.V3AttemptLoop.runRung;
import static com.wormzjl.icheme.science.column.v3.V3ColumnCalculator.MAXIMUM_NEWTON_ITERATIONS;
import static com.wormzjl.icheme.science.column.v3.V3ColumnCalculator.publishesSuccess;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.boundedSummary;
import static com.wormzjl.icheme.science.column.v3.V3SolveReport.mergedEvents;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.function.Supplier;

/**
 * The cold start of a column with chemistry (package C4 of batch 2026-12-25-amine-absorption): the whole request from the
 * aqueous seed ({@link V3AqueousInitializer}). Where that fails, a column of fewer trays, refined in warm steps to the
 * request: a tall stripper holds a short front between two pinched sections, and Newton moves a front tray by tray, while a
 * short column places it. None of the classical seeds, features and pressure anchors runs: they are those of a crude.
 *
 * <p>{@link #fromAnotherDuty} is the last start of a request that no other one solved.</p>
 */
final class V3AqueousRoute {
    /** The reboiler's duty the last start is made at, by the request's own: well over it, then well under it. */
    private static final double[] DUTIES = {2.0, 0.3};
    private static final int DUTY_STEPS = 2;
    private static final String FROM_DUTY = "cold/aqueous/duty-continuation/fine-fd";

    private V3AqueousRoute() {}

    static V3SolvePass solve(V3ColumnInput input, V3ColumnProblem problem, V3ColumnProperties thermo, V3SolveControl control,
            V3SolvePolicy policy, CondenserAttempts condenserAttempts) {
        V3SolvePass direct = null;
        RuntimeException refused = null;
        try {
            direct = rung(problem, thermo, seed(problem, thermo), control, "cold/aqueous/fine-fd", policy, condenserAttempts);
            if (publishesSuccess(direct.attempt(), direct.audit())) return direct;
        } catch (V3ThermoException | InitializationFailure failure) {
            refused = failure;
        }
        V3SolvePass refined = fallback(() -> refined(input, problem, thermo, control, policy, condenserAttempts));
        if (refined != null) return refined;
        if (direct == null) throw refused;
        return direct;
    }

    /**
     * What a chain of rungs answers, or null where it ends without starting: whatever it ends on, the failure that is published is
     * the whole request's own.
     */
    static <T> T fallback(Supplier<T> rungs) {
        try {
            return rungs.get();
        } catch (CancellationException cancelled) {
            throw cancelled;
        } catch (V3ThermoException | InitializationFailure | PathDependentHeatBound | IllegalArgumentException | IllegalStateException failed) {
            return null;
        }
    }

    /** The request from a column of fewer trays, or null where a rung fails. */
    private static V3SolvePass refined(V3ColumnInput input, V3ColumnProblem problem, V3ColumnProperties thermo, V3SolveControl control,
            V3SolvePolicy policy, CondenserAttempts condenserAttempts) {
        V3SolvePass pass = null;
        for (int count : V3ContinuationLadder.continuationStageCounts(input.stageCount())) {
            if (pass == null && count == input.stageCount()) return null;
            control.checkpoint();
            // A rung may have ended on the other condenser branch; the next one starts there.
            V3CondenserPhaseBranch branch = (pass == null ? problem : pass.prepared().problem()).topology().condenserPhaseBranch();
            V3ColumnProblem stage = count == input.stageCount() && branch == problem.topology().condenserPhaseBranch() ? problem
                    : V3ColumnProblemResolver.resolve(count == input.stageCount() ? input
                            : V3ContinuationLadder.withStageGeometry(input, count), branch);
            V3DryMeshState start = pass == null ? seed(stage, thermo) : V3ContinuationLadder.continuationSeed(
                    stage, pass.prepared().problem().topology(), pass.attempt().state(), thermo, control);
            pass = rung(stage, thermo, start, control, "cold/aqueous/stage-continuation/fine-fd", policy, condenserAttempts);
            if (!publishesSuccess(pass.attempt(), pass.audit())) return null;
        }
        return withoutFallback(pass, mergedEvents(
                List.of("aqueous start failed; solved from a column of fewer trays"), pass.solverEvents()));
    }

    /**
     * The solved request, reached from the same column on another duty in {@value #DUTY_STEPS} warm steps; null where none is. An event
     * names that duty, and the iterations are all of {@code spent}, which holds those of every rung on the way. The duty
     * says where on the trays the gas leaves the liquid. A column near a boundary (a reboiler that barely boils its feed, a feed that is
     * all steam) holds that place loosely and no seed finds it; on twice the duty the gas leaves at the top, on a third of it the
     * trays below stand full of it, and both are easy to start. A column without a reboiler has no such path.
     */
    static V3SolvePass fromAnotherDuty(V3ColumnInput input, V3CondenserPhaseBranch branch, V3SolveControl control, V3SolvePolicy policy,
            CondenserAttempts spent) {
        double duty = V3ColumnCalculator.specValue(input, V3ColumnSpecification.ReboilerDuty.class);
        if (!(duty > 0.0)) return null;
        for (double factor : DUTIES) {
            V3SolvePass solved = fallback(() -> {
                V3SolvePass pass = null;
                for (int step = 0; step <= DUTY_STEPS; step++) {
                    double share = step / (double) DUTY_STEPS;
                    V3ColumnInput stage = step == DUTY_STEPS ? input : input.copy()
                            .specification(new V3ColumnSpecification.ReboilerDuty(duty * (factor + (1.0 - factor) * share))).build();
                    V3ColumnProperties thermo = policy.properties(stage);
                    V3ColumnProblem problem = V3ColumnProblemResolver.resolve(stage, branch);
                    CondenserAttempts attempts = new CondenserAttempts();
                    try {
                        pass = pass == null ? solve(stage, problem, thermo, control, policy, attempts)
                                : rung(problem, thermo, pass.attempt().state(), control, FROM_DUTY, policy, attempts);
                    } finally {
                        spent.recordIterations(attempts.iterations());
                    }
                    if (!publishesSuccess(pass.attempt(), pass.audit())) return null;
                }
                return pass;
            });
            if (solved != null) return withIterations(withoutFallback(solved, mergedEvents(List.of(String.format(Locale.ROOT,
                    "no seed solved the request; reached from the same column on %.4g MW of reboiler duty", factor * duty / 1.0e6)),
                    solved.solverEvents())), spent.iterations());
        }
        return null;
    }

    /**
     * {@code input}, with its reflux, from its column without: {@code idle} of {@link #fromAnotherDuty}, whose {@code solved} state its
     * condenser would condense. Null where it does not solve.
     */
    static V3SolvePass refluxed(V3ColumnInput input, V3SolvePass idle, V3NeuralSeed solved, V3SolveControl control, V3SolvePolicy policy,
            CondenserAttempts spent) {
        V3ColumnProperties thermo = policy.properties(input);
        V3ColumnProblem problem = V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.TWO_PHASE);
        V3SolvePass pass = rung(problem, thermo, V3IdleCondenser.refluxed(input, solved, thermo).stateFor(problem), control, FROM_DUTY, policy, spent);
        if (!publishesSuccess(pass.attempt(), pass.audit())) return null;
        return withIterations(withoutFallback(pass, mergedEvents(idle.solverEvents(), pass.solverEvents())), spent.iterations());
    }

    /** The solved {@code pass}, whose way took {@code iterations}. */
    static V3SolvePass withIterations(V3SolvePass pass, int iterations) {
        var evidence = pass.attempt().evidence();
        var attempt = new V3SimultaneousColumnSolver.Attempt.Converged(pass.attempt().state(), new V3SimultaneousColumnSolver.Evidence(iterations,
                evidence.maximumScaledResidual(), evidence.scaledMerit(), evidence.acceptedStep(), evidence.pivotGrowth(), evidence.termination(),
                evidence.convergenceEvidence()));
        return new V3SolvePass(attempt, pass.audit(), pass.feedMolarEnthalpyJoulesPerMol(), pass.solvePath(), pass.recoverySeed(), pass.terminalStageCount(),
                pass.reachedRequestedProblem(), pass.attemptedRequestedProblem(), pass.allowsFreshMaterialClosedFallback(), pass.solverEvents(), pass.prepared());
    }

    private static V3SolvePass rung(V3ColumnProblem problem, V3ColumnProperties thermo, V3DryMeshState seed, V3SolveControl control,
            String path, V3SolvePolicy policy, CondenserAttempts condenserAttempts) {
        V3SolvePass pass = runRung(problem, thermo, seed, control, path,
                RungOptions.of(ContinuationJacobianPolicy.STAGE_LOCAL_BLOCKS, MAXIMUM_NEWTON_ITERATIONS), policy, condenserAttempts);
        condenserAttempts.recordIterations(pass.attempt().evidence().iterations());
        return withoutFallback(pass, pass.solverEvents());
    }

    /** The pass closed to the classical material-closed fallback. */
    private static V3SolvePass withoutFallback(V3SolvePass pass, List<String> events) {
        return new V3SolvePass(pass.attempt(), pass.audit(), pass.feedMolarEnthalpyJoulesPerMol(), pass.solvePath(),
                pass.recoverySeed(), pass.terminalStageCount(), pass.reachedRequestedProblem(), pass.attemptedRequestedProblem(),
                false, events, pass.prepared());
    }

    private static V3DryMeshState seed(V3ColumnProblem problem, V3ColumnProperties thermo) {
        try {
            return V3AqueousInitializer.initialize(problem, thermo, thermo.newWorkspace());
        } catch (V3ThermoException | IllegalArgumentException failure) {
            throw new InitializationFailure("V3 aqueous initialization failed: " + boundedSummary(failure.getMessage()), failure);
        }
    }
}
