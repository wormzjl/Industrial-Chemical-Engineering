package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;
import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoModel;
import java.util.Arrays;

/**
 * What the process feeds of a column bring to its nodes. The first feed's molar enthalpy is worked out once per attempt
 * ({@link V3AttemptLoop#feedFlash}) and handed down; a further feed's is its own flash at its node's pressure, by the model
 * the column runs on.
 */
final class V3ProcessFeeds {
    private V3ProcessFeeds() {}

    /** Flows of the public axis on the active one. */
    static double[] active(double[] publicFlows, V3ActiveComponentBasis basis) {
        double[] flows = new double[basis.componentCount()];
        for (int c = 0; c < flows.length; c++) flows[c] = publicFlows[basis.publicIndex(c)];
        return flows;
    }

    /** The flash of {@code feed} at its node's pressure, kept for the calculation as the first feed's is. */
    static V3FlashResult flash(V3ColumnProblem problem, V3ThermoModel thermo, V3FeedSpec feed) {
        double pascal = problem.nodePressurePascal(feed.stageNumber());
        double[] flows = feed.flows();
        return thermo instanceof V3ColumnProperties model
                ? V3SolveScratch.feedFlash(model.datasetRevision(), problem.input().chemistry(), feed.temperatureKelvin(), pascal, flows,
                        () -> thermo.flashTP(feed.temperatureKelvin(), pascal, flows, thermo.newWorkspace()))
                : thermo.flashTP(feed.temperatureKelvin(), pascal, flows, thermo.newWorkspace());
    }

    /** The vapour the feeds bring to each node, by component of the active axis: what enters a tray beside the vapour from below. */
    static double[][] nodeVaporMolPerSecond(V3ColumnProblem problem, V3ThermoModel thermo) {
        double[][] vapor = new double[problem.topology().nodeCount()][problem.activeComponentBasis().componentCount()];
        for (V3FeedSpec feed : problem.input().feeds()) {
            V3FlashResult flash = flash(problem, thermo, feed);
            if (!(flash.vaporFraction() > 0.0)) continue;
            double[] y = active(flash.vaporComposition(), problem.activeComponentBasis());
            for (int c = 0; c < y.length; c++) vapor[feed.stageNumber()][c] += feed.totalMolPerSecond() * flash.vaporFraction() * y[c];
        }
        return vapor;
    }

    /** The enthalpy the feeds bring to each node, in watts. */
    static double[] nodeEnthalpyWatts(V3ColumnProblem problem, V3ThermoModel thermo, double firstFeedMolarEnthalpyJoulesPerMol) {
        double[] watts = new double[problem.topology().nodeCount()];
        watts[problem.topology().feedTrayNumber()] = Arrays.stream(active(problem.input().feedComponentMolarFlowsMolPerSecond(),
                problem.activeComponentBasis())).sum() * firstFeedMolarEnthalpyJoulesPerMol;
        for (V3FeedSpec feed : problem.input().furtherFeeds()) {
            watts[feed.stageNumber()] += feed.totalMolPerSecond() * flash(problem, thermo, feed).referenceMolarEnthalpyJoulesPerMol();
        }
        return watts;
    }

    /** The enthalpy of all feeds, in watts. */
    static double enthalpyWatts(V3ColumnProblem problem, V3ThermoModel thermo, double firstFeedMolarEnthalpyJoulesPerMol) {
        double total = 0.0;
        for (double watts : nodeEnthalpyWatts(problem, thermo, firstFeedMolarEnthalpyJoulesPerMol)) total += watts;
        return total;
    }

    /**
     * The problem with its feeds as one, at the first feed's stage and at their mean temperature: what the classical seed starts
     * from, whose splits, temperatures and traffic know one feed. The trays, the axis and the pressures are the problem's own, so
     * its state is a state of the problem.
     */
    static V3ColumnProblem asOneFeed(V3ColumnProblem problem) {
        V3ColumnInput input = problem.input();
        if (input.furtherFeeds().isEmpty()) return problem;
        double total = 0.0, kelvin = 0.0;
        for (V3FeedSpec feed : input.feeds()) {
            total += feed.totalMolPerSecond();
            kelvin += feed.totalMolPerSecond() * feed.temperatureKelvin();
        }
        V3ColumnInput one = input.copy().feed(input.totalFeedFlowsMolPerSecond(), kelvin / total).furtherFeeds(java.util.List.of()).build();
        return new V3ColumnProblem(one, problem.topology(), problem.activeComponentBasis(), problem.condenserComponentPhases(),
                problem.nodePressuresPascal(), problem.degreeOfFreedomLedger(), problem.truncationSupport(), problem.wetTraySet());
    }
}
