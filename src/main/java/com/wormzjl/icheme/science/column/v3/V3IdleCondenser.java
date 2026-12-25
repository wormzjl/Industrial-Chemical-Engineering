package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.column.v3.thermo.V3FeedPhase;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The condenser of a column with chemistry that condenses nothing: it is set above the dew point of the top tray's vapour. The
 * column then has no reflux, and a regenerator loses the water its reflux returned. Set at or above the top tray's
 * temperature the condenser takes no duty, since it cannot heat, and the overhead leaves at the top tray's temperature. Set
 * between that and the dew point, which lies a few tenths of a kelvin lower where dry trays drop the pressure, it cools the
 * overhead and leaves it a vapour.
 *
 * <p>It is solved as the request with a reflux ratio of 0 on {@link V3CondenserPhaseBranch#VAPOR_ONLY}, whose trays above the
 * feed are dry. With no liquid returned the condenser's temperature stands in no tray's equation, so the solved trays stand,
 * and the published condenser is no hotter than the top tray. A refluxed column has a cooler top tray than one without
 * reflux, so at one set temperature at most one of the two exists: {@link #idles} decides. The result's own request is the
 * column that was solved: reflux 0 and the condenser at the overhead's temperature.</p>
 */
final class V3IdleCondenser {
    private V3IdleCondenser() {}

    /** {@code input} with no reflux. */
    static V3ColumnInput request(V3ColumnInput input) {
        return input.copy().specification(new V3ColumnSpecification.OrganicRefluxRatio(0.0)).build();
    }

    /** Whether a problem is a column with chemistry whose condenser condenses nothing. */
    static boolean of(V3ColumnProblem problem) {
        return problem.input().chemistry() != null && !problem.input().absorber()
                && problem.topology().condenserPhaseBranch() == V3CondenserPhaseBranch.VAPOR_ONLY;
    }

    /** The solved column without reflux that its condenser would condense: the answer to no request, but a start for the one with reflux. */
    static final class Condenses extends IllegalStateException {
        final transient V3NeuralSeed solved;

        Condenses(V3NeuralSeed solved) {
            super("The condenser would condense the overhead of this column");
            this.solved = solved;
        }
    }

    /**
     * Whether the solved overhead stays a vapour at the condenser's set temperature. Where its flash does not close, which happens
     * at the dew point alone, it is not shown to condense.
     */
    static boolean idles(V3ColumnProblem problem, V3DryMeshState state, V3ColumnProperties thermo) {
        double set = setKelvin(problem);
        if (set >= state.temperatureKelvin(1)) return true;
        double[] overhead = new double[problem.input().componentBasis().componentCount()];
        for (int c = 0; c < state.componentCount(); c++) overhead[problem.activeComponentBasis().publicIndex(c)] = state.vaporFlow(0, c);
        try {
            return thermo.flashTP(set, problem.nodePressurePascal(0), overhead, thermo.newWorkspace()).phase() == V3FeedPhase.VAPOR;
        } catch (V3ThermoException atTheDewPoint) {
            return true;
        }
    }

    /**
     * The publication with the condenser no hotter than the top tray, and the notice a plant shows.
     *
     * @throws Condenses where the state that would be published does not idle
     */
    static HydraulicPublication close(HydraulicPublication publication, V3ColumnProperties thermo, V3SolveControl control, V3SolvePolicy policy) {
        V3SolvePass pass = publication.pass();
        V3ColumnProblem solved = pass.prepared().problem();
        V3DryMeshState state = pass.attempt().state();
        if (!idles(solved, state, thermo)) throw new Condenses(V3NeuralSeed.capture(solved, state, thermo.datasetRevision()));
        double set = setKelvin(solved), overhead = Math.min(set, state.temperatureKelvin(1));
        V3ColumnProblem resolved = V3ColumnProblemResolver.resolve(
                solved.input().copy().specification(new V3ColumnSpecification.CondenserOutletTemperature(overhead)).build(),
                V3CondenserPhaseBranch.VAPOR_ONLY, solved.nodePressuresPascal());
        V3ColumnProblem problem = V3ColumnProblemResolver.withTruncation(resolved, solved.truncationSupport(), solved.wetTraySet());
        V3DryMeshState closed = atCondenser(state, problem.topology(), overhead);
        V3AcceptanceAudit audit = V3AttemptLoop.audit(problem, thermo, pass.feedMolarEnthalpyJoulesPerMol(), closed, control, policy);
        if (!audit.accepted()) throw new IllegalStateException("V3 idle condenser does not close at the overhead's temperature");
        audit = new V3AcceptanceAudit(audit.checks(), publication.audit().advisoryEvidence()).withNotice(String.format(Locale.ROOT, "Warning: the condenser %s at its set temperature of %.1f °C: "
                + "the overhead leaves uncondensed at %.1f °C and the column has no reflux",
                set > overhead ? "takes no duty" : "condenses nothing", set - 273.15, overhead - 273.15));
        var attempt = new V3SimultaneousColumnSolver.Attempt.Converged(closed, pass.attempt().evidence());
        var prepared = new PreparedAttempt(problem, pass.prepared().support(), pass.prepared().wetTrays(), closed);
        return new HydraulicPublication(new V3SolvePass(attempt, audit, pass.feedMolarEnthalpyJoulesPerMol(), pass.solvePath(), pass.recoverySeed(),
                pass.terminalStageCount(), pass.reachedRequestedProblem(), pass.attemptedRequestedProblem(),
                pass.allowsFreshMaterialClosedFallback(), pass.solverEvents(), prepared), audit,
                publication.solvePath(), publication.solverEvents(), publication.summary());
    }

    /**
     * A start of {@code request} from its column without reflux, whose condenser would condense a little: the solved trays, this
     * model's flash of the overhead at the set temperature, and the condensate's returned share on the dry trays, at the
     * condensate's own composition, washing back the amine that rises. A column just below the switch returns so little that no cold start
     * finds it.
     */
    static V3NeuralSeed refluxed(V3ColumnInput request, V3NeuralSeed idle, V3ColumnProperties thermo) {
        double[][] liquid = idle.liquid(), vapor = idle.vapor();
        double[] temperatures = idle.temperatures(), overhead = vapor[1].clone();
        temperatures[0] = V3ColumnCalculator.specValue(request, V3ColumnSpecification.CondenserOutletTemperature.class);
        V3AqueousInitializer.condense(thermo, temperatures[0], request.topPressurePascal(), overhead, liquid[0], vapor[0], thermo.newWorkspace());
        double returned = V3Reflux.of(request).returnedFraction();
        int amine = V3AqueousInitializer.amine(request);
        for (int n = 1; n < request.topFeedStageNumber(); n++) {
            for (int c = 0; c < overhead.length; c++) liquid[n][c] = returned * liquid[0][c];
            if (amine >= 0) liquid[n][amine] = vapor[n][amine];
        }
        return new V3NeuralSeed(request, idle.propertyRevision(), V3CondenserPhaseBranch.TWO_PHASE, liquid, vapor, temperatures, idle.freeWater(), idle.wetTrays());
    }

    private static double setKelvin(V3ColumnProblem problem) {
        return V3ColumnCalculator.specValue(problem.input(), V3ColumnSpecification.CondenserOutletTemperature.class);
    }

    private static V3DryMeshState atCondenser(V3DryMeshState state, V3ColumnTopology topology, double kelvin) {
        int nodes = state.nodeCount(), components = state.componentCount();
        double[][] liquid = new double[nodes][components], vapor = new double[nodes][components];
        double[] temperatures = new double[nodes];
        for (int n = 0; n < nodes; n++) {
            temperatures[n] = n == 0 ? kelvin : state.temperatureKelvin(n);
            for (int c = 0; c < components; c++) {
                liquid[n][c] = state.liquidFlow(n, c);
                vapor[n][c] = state.vaporFlow(n, c);
            }
        }
        return new V3DryMeshState(topology, components, liquid, vapor, temperatures);
    }
}
