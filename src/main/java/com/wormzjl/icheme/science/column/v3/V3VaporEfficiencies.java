package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoModel;
import java.util.Arrays;

/**
 * The Murphree vapour efficiencies of a problem by node, and the vapour its rows pass on. The row of a component with an
 * efficiency E is {@code y_n = (1 - E) y_in + E K_n x_n}, with {@code y_in} the vapour that enters the node: the one from below
 * and what a feed brings. The residual ({@link V3MeshResidualEvaluator}) and the rules on absent phases
 * ({@link V3StageEquilibriumRatios}) both read it here.
 */
final class V3VaporEfficiencies {
    /**
     * The least efficiency of a tray: a component the entering vapour lacks has only the liquid to come from, and one value for
     * both keeps the row continuous where that vapour runs out.
     */
    private static final double LEAST_EFFICIENCY = 1.0e-6;

    /** By node and component of the active axis; NaN where the row is the equilibrium. */
    private final double[][] values;
    /** The vapour the process feeds bring to each node. */
    private final double[][] feedVapor;

    private V3VaporEfficiencies(double[][] values, double[][] feedVapor) {
        this.values = values;
        this.feedVapor = feedVapor;
    }

    /**
     * Those of the problem's request, null for one without. An efficiency of 1 is the equilibrium row itself. A reboiler boils to
     * equilibrium; an absorber's sump does not bubble its gas, and passes on what the gas brings unchanged.
     */
    static V3VaporEfficiencies of(V3ColumnProblem problem, V3ThermoModel thermo) {
        V3TrayEfficiencies given = problem.input().trayEfficiencies();
        if (given == null) return null;
        V3ActiveComponentBasis basis = problem.activeComponentBasis();
        double[][] values = new double[problem.topology().nodeCount()][basis.componentCount()];
        double[][] feedVapor = V3ProcessFeeds.nodeVaporMolPerSecond(problem, thermo);
        for (double[] node : values) Arrays.fill(node, Double.NaN);
        int sump = problem.topology().reboilerNode();
        for (int c = 0; c < basis.componentCount(); c++) {
            int index = given.componentIds().indexOf(problem.input().componentBasis().componentIds().get(basis.publicIndex(c)));
            if (index < 0) continue;
            for (int tray = 1; tray <= problem.topology().trayCount(); tray++) {
                double value = given.at(tray, index);
                values[tray][c] = value == 1.0 ? Double.NaN : Math.max(value, LEAST_EFFICIENCY);
            }
            if (problem.input().absorber()) values[sump][c] = feedVapor[sump][c] > 0.0 ? 0.0 : LEAST_EFFICIENCY;
        }
        return new V3VaporEfficiencies(values, feedVapor);
    }

    /** NaN where the row of the component at the node is the equilibrium. */
    double at(int node, int component) { return values[node][component]; }

    /** The flow of a component into the node's vapour, of which {@code below} comes from the node below. */
    double entering(int node, int component, double below) { return feedVapor[node][component] + below; }

    double entering(V3DryMeshState state, int node, int component) {
        return entering(node, component, node + 1 < state.nodeCount() ? state.vaporFlow(node + 1, component) : 0.0);
    }

    double enteringTotal(V3DryMeshState state, int node) {
        double total = 0.0;
        for (int component = 0; component < state.componentCount(); component++) total += entering(state, node, component);
        return total;
    }

    /** What the row passes on, {@code (1 - E) y_in}, of a component whose row is not the equilibrium. */
    double passedOn(int node, int component, double entering, double enteringTotal) {
        return (1.0 - values[node][component]) * (entering / enteringTotal);
    }
}
