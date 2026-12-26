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

/**
 * The cold start of a column without condenser and reboiler (package A1 of batch 2026-12-25-amine-absorption): the whole
 * request from Kremser's seed ({@link V3AbsorberInitializer}). Where that fails, a column of fewer trays refined to the
 * request; where that fails, the request with equilibrium trays, whose efficiencies come down to the set ones in
 * {@value #EFFICIENCY_STEPS} warm steps.
 *
 * <p>{@link #fromAWarmerSolvent} is the last start of a request that no other one solved.</p>
 */
final class V3AbsorberRoute {
    private static final int EFFICIENCY_STEPS = 4;
    /** The last start's solvent is this much warmer than the gas, K. */
    private static final double WARMER_KELVIN = 5.0;
    /** The least step of its temperature, K, and the most solves on the way down. */
    private static final double LEAST_STEP_KELVIN = 1.0;
    private static final int MOST_COOLINGS = 16;
    private static final String FROM_WARMER = "cold/absorber/solvent-continuation/fine-fd";

    private V3AbsorberRoute() {}

    static V3SolvePass solve(V3ColumnInput input, V3ColumnProblem problem, V3ColumnProperties thermo, V3SolveControl control,
            V3SolvePolicy policy, CondenserAttempts attempts) {
        V3SolvePass direct = null;
        RuntimeException refused = null;
        try {
            direct = rung(problem, thermo, seed(problem, thermo), control, "cold/absorber/fine-fd", policy, attempts);
            if (publishesSuccess(direct.attempt(), direct.audit())) return direct;
        } catch (V3ThermoException | InitializationFailure failure) {
            refused = failure;
        }
        for (boolean byTrays : new boolean[] {true, false}) {
            V3SolvePass pass = V3AqueousRoute.fallback(() -> byTrays ? byTrays(input, thermo, control, policy, attempts)
                    : byEfficiency(input, thermo, control, policy, attempts));
            if (pass != null) return withEvents(pass, mergedEvents(List.of(byTrays ? "absorber start failed; solved from a column of fewer trays"
                    : "absorber start failed; solved from equilibrium trays"), pass.solverEvents()));
        }
        if (direct == null) throw refused;
        return direct;
    }

    /**
     * The solved request, reached from the same column on a solvent {@value #WARMER_KELVIN} K warmer than its gas, whose temperature comes down
     * to the request's in warm steps: all of it at once, and half the step wherever one fails. Null where none is, and for a request whose
     * solvent is that warm itself. An event names the temperature, and the iterations are all of {@code spent}, which holds those of every rung.
     *
     * <p>Little solvent under much gas is heated by the gas on the top trays, and the heat of absorption leaves with the gas: the
     * column is as warm at its top as in its sump. The seed gives that heat to the rich solvent and puts the top at the solvent's own
     * temperature. On a solvent warmer than the gas the two are near each other; on a colder one the seed is no start.</p>
     */
    static V3SolvePass fromAWarmerSolvent(V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy, CondenserAttempts spent) {
        double asked = input.feedTemperatureKelvin(), warm = WARMER_KELVIN + input.furtherFeeds().stream()
                .filter(feed -> feed.stageNumber() == input.stageCount() + 1).mapToDouble(V3FeedSpec::temperatureKelvin).max().orElse(Double.NaN);
        if (!(asked < warm)) return null;
        V3SolvePass pass = onSolventOf(warm, null, input, control, policy, spent);
        double at = warm, step = warm - asked;
        for (int cooling = 0; pass != null && cooling < MOST_COOLINGS && step >= Math.min(LEAST_STEP_KELVIN, warm - asked); cooling++) {
            // What a last step of less than the least one would leave goes with this one.
            double next = at - step < asked + 0.5 * LEAST_STEP_KELVIN ? asked : at - step;
            V3SolvePass cooler = onSolventOf(next, pass.attempt().state(), input, control, policy, spent);
            if (cooler == null) {
                step *= 0.5;
                continue;
            }
            pass = cooler;
            at = next;
            if (at == asked) return V3AqueousRoute.withIterations(withEvents(pass, mergedEvents(List.of(String.format(Locale.ROOT,
                    "no seed solved the request; reached from the same column on a solvent of %.1f °C", warm - 273.15)), pass.solverEvents())), spent.iterations());
        }
        return null;
    }

    /** {@code input} on a solvent of {@code kelvin}, from {@code start} or, where that is null, from the seeds; null where it does not solve. */
    private static V3SolvePass onSolventOf(double kelvin, V3DryMeshState start, V3ColumnInput input, V3SolveControl control, V3SolvePolicy policy,
            CondenserAttempts spent) {
        return V3AqueousRoute.fallback(() -> {
            V3ColumnInput stage = kelvin == input.feedTemperatureKelvin() ? input : input.copy().feed(input.feedComponentMolarFlowsMolPerSecond(), kelvin).build();
            V3ColumnProperties thermo = policy.properties(stage);
            V3ColumnProblem problem = problem(stage);
            V3SolvePass pass = start == null ? solve(stage, problem, thermo, control, policy, spent)
                    : rung(problem, thermo, start, control, FROM_WARMER, policy, spent);
            return publishesSuccess(pass.attempt(), pass.audit()) ? pass : null;
        });
    }

    /** The request from a column of fewer trays, or null where a rung fails. */
    private static V3SolvePass byTrays(V3ColumnInput input, V3ColumnProperties thermo, V3SolveControl control, V3SolvePolicy policy, CondenserAttempts attempts) {
        V3SolvePass pass = null;
        for (int count : V3ContinuationLadder.continuationStageCounts(input.stageCount())) {
            if (pass == null && count == input.stageCount()) return null;
            V3ColumnProblem stage = problem(count == input.stageCount() ? input : V3ContinuationLadder.withStageGeometry(input, count));
            pass = rung(stage, thermo, pass == null ? seed(stage, thermo) : V3ContinuationLadder.continuationSeed(
                    stage, pass.prepared().problem().topology(), pass.attempt().state(), thermo, control), control,
                    "cold/absorber/stage-continuation/fine-fd", policy, attempts);
            if (!publishesSuccess(pass.attempt(), pass.audit())) return null;
        }
        return pass;
    }

    /** The request from its own equilibrium trays, or null where a step fails or it has no efficiencies. */
    static V3SolvePass byEfficiency(V3ColumnInput input, V3ColumnProperties thermo, V3SolveControl control, V3SolvePolicy policy, CondenserAttempts attempts) {
        if (input.trayEfficiencies() == null) return null;
        V3SolvePass pass = null;
        for (int step = 0; step <= EFFICIENCY_STEPS; step++) {
            V3ColumnProblem stage = problem(input.withTrayEfficiencies(input.trayEfficiencies().fromEquilibrium(step / (double) EFFICIENCY_STEPS)));
            pass = rung(stage, thermo, pass == null ? seed(stage, thermo) : pass.attempt().state(), control,
                    "cold/absorber/efficiency-continuation/fine-fd", policy, attempts);
            if (!publishesSuccess(pass.attempt(), pass.audit())) return null;
        }
        return pass;
    }

    private static V3ColumnProblem problem(V3ColumnInput input) {
        return V3ColumnProblemResolver.resolve(input, V3CondenserPhaseBranch.VAPOR_ONLY);
    }

    private static V3SolvePass rung(V3ColumnProblem problem, V3ColumnProperties thermo, V3DryMeshState seed, V3SolveControl control,
            String path, V3SolvePolicy policy, CondenserAttempts attempts) {
        control.checkpoint();
        V3SolvePass pass = runRung(problem, thermo, seed, control, path,
                RungOptions.of(ContinuationJacobianPolicy.STAGE_LOCAL_BLOCKS, MAXIMUM_NEWTON_ITERATIONS), policy, attempts);
        attempts.recordIterations(pass.attempt().evidence().iterations());
        return withEvents(pass, pass.solverEvents());
    }

    /** The pass with these events, closed to the classical material-closed fallback. */
    private static V3SolvePass withEvents(V3SolvePass pass, List<String> events) {
        return new V3SolvePass(pass.attempt(), pass.audit(), pass.feedMolarEnthalpyJoulesPerMol(), pass.solvePath(),
                pass.recoverySeed(), pass.terminalStageCount(), pass.reachedRequestedProblem(), pass.attemptedRequestedProblem(),
                false, events, pass.prepared());
    }

    static V3DryMeshState seed(V3ColumnProblem problem, V3ColumnProperties thermo) {
        try {
            return V3AbsorberInitializer.initialize(problem, thermo, thermo.newWorkspace());
        } catch (V3ThermoException | IllegalArgumentException failure) {
            throw new InitializationFailure("V3 absorber initialization failed: " + boundedSummary(failure.getMessage()), failure);
        }
    }
}
