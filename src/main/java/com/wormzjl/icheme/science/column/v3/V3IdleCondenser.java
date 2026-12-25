package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The condenser of a column with chemistry that is set at or above the temperature of the top tray's vapour: a condenser
 * cannot heat, so it takes no duty, nothing condenses, and the overhead leaves as the top tray's vapour. The column then has
 * no reflux, and a regenerator loses the water its reflux returned.
 *
 * <p>It is solved as the request with a reflux ratio of 0 on {@link V3CondenserPhaseBranch#VAPOR_ONLY}, whose trays above the
 * feed are dry. With no liquid returned the condenser's temperature stands in no tray's equation, so the solved trays stand,
 * and the published condenser takes the top tray's temperature. A refluxed column has a cooler top tray than one without
 * reflux, so at one set temperature at most one of the two exists: {@link #idles} decides. The result's own request is the
 * column that was solved: reflux 0 and the condenser at the top tray's temperature.</p>
 */
final class V3IdleCondenser {
    private V3IdleCondenser() {}

    /** {@code input} with no reflux. */
    static V3ColumnInput request(V3ColumnInput input) {
        return with(input, new V3ColumnSpecification.OrganicRefluxRatio(0.0));
    }

    /** Whether a problem is a column with chemistry whose condenser condenses nothing. */
    static boolean of(V3ColumnProblem problem) {
        return problem.input().chemistry() != null
                && problem.topology().condenserPhaseBranch() == V3CondenserPhaseBranch.VAPOR_ONLY;
    }

    /** Whether the condenser's set temperature is at or above the solved top tray's: below it, it would condense. */
    static boolean idles(V3ColumnProblem problem, V3DryMeshState state) {
        return setKelvin(problem) >= state.temperatureKelvin(1);
    }

    /** The publication with the condenser at the top tray's temperature, its duty zero, and the notice a plant shows. */
    static HydraulicPublication close(HydraulicPublication publication, V3ColumnProperties thermo, V3SolveControl control, V3SolvePolicy policy) {
        V3SolvePass pass = publication.pass();
        V3ColumnProblem solved = pass.prepared().problem();
        V3DryMeshState state = pass.attempt().state();
        double top = state.temperatureKelvin(1), set = setKelvin(solved);
        V3ColumnProblem resolved = V3ColumnProblemResolver.resolve(
                with(solved.input(), new V3ColumnSpecification.CondenserOutletTemperature(top)),
                V3CondenserPhaseBranch.VAPOR_ONLY, solved.nodePressuresPascal());
        V3ColumnProblem problem = V3ColumnProblemResolver.withTruncation(resolved, solved.truncationSupport(), solved.wetTraySet());
        V3DryMeshState closed = atCondenser(state, problem.topology(), top);
        V3AcceptanceAudit audit = V3AttemptLoop.audit(problem, thermo, pass.feedMolarEnthalpyJoulesPerMol(), closed, control, policy);
        if (!audit.accepted()) throw new IllegalStateException("V3 idle condenser does not close at the top tray's temperature");
        List<String> evidence = new ArrayList<>(publication.audit().advisoryEvidence());
        // The package's own lines can fill the audit's sixteen; the notice then takes the place of the last of them.
        if (evidence.size() == 16) evidence.remove(15);
        evidence.add(String.format(Locale.ROOT, "Warning: the condenser takes no duty at its set temperature of %.1f °C: "
                + "the overhead leaves uncondensed at %.1f °C and the column has no reflux", set - 273.15, top - 273.15));
        audit = new V3AcceptanceAudit(audit.checks(), evidence);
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
        int amine = request.componentBasis().componentIds().indexOf(request.chemistry().amineId());
        for (int n = 1; n < request.feedStageNumber(); n++) {
            for (int c = 0; c < overhead.length; c++) liquid[n][c] = returned * liquid[0][c];
            liquid[n][amine] = vapor[n][amine];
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

    /** {@code input} with {@code by} in place of its specification of that quantity; total reflux and a ratio are one quantity. */
    private static V3ColumnInput with(V3ColumnInput input, V3ColumnSpecification by) {
        List<V3ColumnSpecification> specifications = new ArrayList<>(input.specifications());
        specifications.replaceAll(held -> held.controlledQuantity() == by.controlledQuantity() ? by : held);
        return new V3ColumnInput(input.schemaVersion(), input.packageId(), input.assayId(), input.componentBasis(),
                input.feedComponentMolarFlowsMolPerSecond(), input.feedTemperatureKelvin(), input.stageCount(), input.feedStageNumber(),
                input.topPressurePascal(), input.stagePressureDropPascal(), specifications, input.sideDraws(), input.steamFeeds(),
                input.pumparounds(), input.columnDiameterMetres(), input.refluxFreeWaterMolPerSecond(), input.chemistry());
    }
}
