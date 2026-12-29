package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.math.DeterministicMath;

import com.wormzjl.icheme.science.column.v3.thermo.V3FlashResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3FugacityResult;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoModel;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import com.wormzjl.icheme.science.thermo.PengRobinsonKernel.Root;
import java.util.Objects;

/**
 * Constructs a finite dry-MESH seed through a sequential-modular PR material/VLE preconditioner.
 *
 * <p>Like a Wang-Henke bubble-point initializer, it partitions the component material equations from the phase
 * update: given staged temperatures and PR K-values, it solves one tridiagonal material system per active component,
 * updates phase compositions/K-values, and repeats a small bounded number of times. This is only a cold numerical
 * seed; the simultaneous MESH solver and independent audit still exclusively own publication.</p>
 */
final class V3ColumnInitializer {
    private static final double TWO_PHASE_EXTERNAL_LIQUID_FRACTION = 0.20;
    private static final double TWO_PHASE_EXTERNAL_VAPOR_FRACTION = 0.10;
    private static final double VAPOR_ONLY_EXTERNAL_VAPOR_FRACTION = 0.30;
    private static final double ZERO_REFLUX_TRAFFIC_FRACTION = 0.10;
    /** The material-closed seed's reflux at total reflux, over the feed: a finite start, which the energy rows correct. */
    private static final double TOTAL_REFLUX_TRAFFIC_FRACTION = 0.20;
    /** The overhead vapour products a total-reflux seed tries, over the feed: this many, from the first down by the factor. */
    private static final int TOTAL_REFLUX_VAPOR_STEPS = 20;
    private static final double TOTAL_REFLUX_LARGEST_VAPOR_FRACTION = 0.8;
    private static final double TOTAL_REFLUX_VAPOR_STEP_FACTOR = 0.7;
    private static final int COLD_TRAFFIC_GRID_DIVISIONS = 8;
    private static final int MAXIMUM_PARTIAL_CONDENSER_TEAR_SWEEPS = 100;
    private static final double MINIMUM_PHASE_RATIO = 1.0e-12;
    private static final double MAXIMUM_PHASE_RATIO = 1.0e12;
    private static final double COLD_TRAFFIC_DAMPING = 0.5;
    private static final double BUBBLE_POINT_DIFFERENCE_KELVIN = 1.0;
    private static final double BUBBLE_POINT_MAXIMUM_TEMPERATURE_CHANGE_KELVIN = 5.0;
    private static final double BUBBLE_POINT_DAMPING = 0.5;
    private static final int MATERIAL_BALANCE_PROJECTION_SWEEPS = 3;
    private static final double MATERIAL_BALANCE_PROJECTION_DAMPING = 0.5;

    private V3ColumnInitializer() {}

    static Seed initialize(V3ColumnProblem problem, V3ThermoModel thermo, V3ThermoWorkspace workspace) {
        return initialize(problem, thermo, workspace, Mode.MATERIAL_CLOSED);
    }

    /**
     * The seed of {@code mode}. A column with several process feeds is seeded as one with all of them at the first feed's stage
     * ({@link V3ProcessFeeds#asOneFeed}); the solve that follows has each at its own.
     */
    static Seed initialize(
            V3ColumnProblem problem, V3ThermoModel thermo, V3ThermoWorkspace workspace, Mode mode) {
        problem = V3ProcessFeeds.asOneFeed(Objects.requireNonNull(problem, "problem"));
        thermo = Objects.requireNonNull(thermo, "thermo");
        workspace = Objects.requireNonNull(workspace, "workspace");
        mode = Objects.requireNonNull(mode, "mode");
        if (!problem.input().componentBasis().equals(thermo.componentBasis())) {
            throw new IllegalArgumentException("V3 initializer thermodynamic basis differs from the resolved problem basis");
        }
        if (mode == Mode.SEQUENTIAL_MATERIAL_VLE && problem.hasSteamFeeds()) {
            throw new IllegalArgumentException("V3 sequential material/VLE initialization is dry-only; use the steam continuation ramp");
        }
        int components = problem.activeComponentBasis().componentCount();
        double[] publicFeed = problem.input().feedComponentMolarFlowsMolPerSecond();
        double totalFeed = 0.0;
        for (double flow : publicFeed) totalFeed += flow;
        double[] feedComposition = new double[publicFeed.length];
        for (int component = 0; component < publicFeed.length; component++) feedComposition[component] = publicFeed[component] / totalFeed;
        int feedNode = problem.topology().feedTrayNumber();
        V3FlashResult feedFlash = thermo.flashTP(problem.input().feedTemperatureKelvin(), problem.nodePressurePascal(feedNode),
                feedComposition, workspace);
        V3Reflux organicReflux = V3Reflux.of(problem.input());
        double refluxRatio = organicReflux.ratio();
        V3ColumnTopology topology = problem.topology();
        int nodes = topology.nodeCount();
        double[][] liquid = new double[nodes][components];
        double[][] vapor = new double[nodes][components];
        double[] temperatures = temperatures(problem, nodes);

        for (int component = 0; component < components; component++) {
            double feed = problem.activeComponentBasis().feedFlowMolPerSecond(component);
            boolean condenserLiquidComponent = problem.condenserComponentPhases().hasLiquid(topology, 0, component);
            double externalLiquid = condenserLiquidComponent ? TWO_PHASE_EXTERNAL_LIQUID_FRACTION * feed : 0.0;
            double externalVapor = topology.hasVaporPhase(0)
                    ? (topology.hasLiquidPhase(0) ? TWO_PHASE_EXTERNAL_VAPOR_FRACTION
                    : VAPOR_ONLY_EXTERNAL_VAPOR_FRACTION) * feed : 0.0;
            double returned = organicReflux.total() ? TOTAL_REFLUX_TRAFFIC_FRACTION * feed : refluxRatio * externalLiquid;
            if (condenserLiquidComponent) {
                liquid[0][component] = organicReflux.total() ? returned : (1.0 + refluxRatio) * externalLiquid;
            }
            vapor[0][component] = externalVapor;
            vapor[1][component] = vapor[0][component] + liquid[0][component];

            double reflux = condenserLiquidComponent ? returned : 0.0;
            double traffic = condenserLiquidComponent && refluxRatio > 0.0
                    ? reflux : ZERO_REFLUX_TRAFFIC_FRACTION * feed;
            double previousLiquid = traffic;
            for (int tray = 1; tray <= topology.trayCount(); tray++) {
                double feedAtTray = tray == topology.feedTrayNumber() ? feed : 0.0;
                liquid[tray][component] = topology.hasLiquidPhase(tray) ? previousLiquid + feedAtTray : 0.0;
                double liquidIn = tray == 1 ? reflux : previousLiquid;
                vapor[tray + 1][component] = liquid[tray][component] + vapor[tray][component] - liquidIn - feedAtTray;
                if (!Double.isFinite(vapor[tray + 1][component]) || vapor[tray + 1][component] <= 0.0) {
                    throw new IllegalArgumentException("V3 initializer generated a nonpositive stage vapor seed");
                }
                previousLiquid = liquid[tray][component] - Math.min(0.95 * liquid[tray][component],
                        problem.nodeSideDrawMolPerSecond(tray) * feed / totalFeed);
            }
            liquid[topology.reboilerNode()][component] = (topology.trayCount() == 0 ? reflux : previousLiquid)
                    + (topology.feedTrayNumber() == topology.reboilerNode() ? feed : 0.0)
                    - vapor[topology.reboilerNode()][component];
            if (!Double.isFinite(liquid[topology.reboilerNode()][component])
                    || liquid[topology.reboilerNode()][component] <= 0.0) {
                throw new IllegalArgumentException("V3 initializer generated a nonpositive bottoms seed");
            }
        }
        V3DryMeshState materialClosed = new V3DryMeshState(topology, components, liquid, vapor, temperatures);
        if (topology.dryTopTrayCount() > 0 && problem.input().pumparounds().isEmpty() && !problem.hasSideDraws()) {
            materialClosed = drySectionSeed(problem, feedFlash, feedComposition, materialClosed);
            V3DryMeshState best = materialClosed;
            double bestMerit = Double.POSITIVE_INFINITY;
            for (int sweep = 0; sweep < 24; sweep++) {
                try {
                    materialClosed = projectMaterialBalancesAtFixedTemperature(problem, thermo, workspace, materialClosed);
                    var prediction = V3EnergyShiftPredictor.predict(problem, thermo, feedFlash.molarEnthalpyJoulesPerMol(),
                            materialClosed, workspace, V3SolveControl.UNBOUNDED);
                    if (prediction.applied()) materialClosed = prediction.applyTo(materialClosed, topology);
                    var residual = new V3MeshResidualEvaluator(problem, thermo, feedFlash.molarEnthalpyJoulesPerMol())
                            .evaluate(materialClosed, workspace);
                    double merit = residual.maximumAbsoluteScaledResidual();
                    if (merit < bestMerit) { best = materialClosed; bestMerit = merit; }
                    if (merit < 1e-4) break;
                } catch (V3ThermoException | IllegalArgumentException unavailablePreconditioner) {
                    break; // Only a seed: let the simultaneous solve judge the best finite state.
                }
            }
            materialClosed = best;
        }
        V3DryMeshState state = materialClosed;
        String trafficPolicy = refluxRatio == 0.0
                ? "zero-reflux finite traffic seed" : "organic-reflux material-closed traffic seed";
        try {
            if (mode == Mode.SEQUENTIAL_MATERIAL_VLE && topology.dryTopTrayCount() == 0) {
                state = sequentialModularSeed(problem, thermo, workspace, materialClosed, feedFlash.vaporFraction(),
                        feedFlash.molarEnthalpyJoulesPerMol());
                trafficPolicy = "sequential-modular PR material/VLE seed";
            }
        } catch (V3ThermoException | IllegalArgumentException unavailablePreconditioner) {
            // Retaining the exact material-closed seed is safer than inventing a phase profile when a registered
            // property call cannot provide a physical root. The later rigorous solve returns its normal typed result.
            state = materialClosed;
            trafficPolicy = refluxRatio == 0.0 ? "zero-reflux finite traffic seed" : "organic-reflux material-closed traffic seed";
        }
        return new Seed(state, new Evidence(feedFlash.phase().name(), feedFlash.vaporFraction(),
                trafficPolicy));
    }

    /** A dry rectifying section advects the feed-flash vapor and a finite sump boilup, without invented reflux. */
    private static V3DryMeshState drySectionSeed(V3ColumnProblem problem,
            V3FlashResult flash, double[] feedComposition, V3DryMeshState fallback) {
        V3ColumnTopology topology = problem.topology();
        int components = fallback.componentCount(), nodes = topology.nodeCount();
        double[][] liquid = new double[nodes][components], vapor = new double[nodes][components];
        double[] temperatures = new double[nodes];
        java.util.Arrays.fill(temperatures, problem.input().feedTemperatureKelvin());
        temperatures[0] = specification(problem, V3ColumnSpecification.CondenserOutletTemperature.class).kelvin();
        double beta = flash.vaporFraction();
        double[] x = flash.liquidComposition().length == 0 ? feedComposition : flash.liquidComposition();
        double[] y = flash.vaporComposition().length == 0 ? feedComposition : flash.vaporComposition();
        double total = problem.activeComponentBasis().totalFeedFlowMolPerSecond();
        for (int c = 0; c < components; c++) {
            int publicIndex = problem.activeComponentBasis().publicIndex(c);
            double feedLiquid = total * (1.0 - beta) * x[publicIndex];
            double boilup = Math.max(problem.activeComponentBasis().flowScale(c) * 1e-8, 0.25 * feedLiquid);
            // A feed with no liquid needs the ordinary material-closed fallback, not a negative sump.
            if (!(feedLiquid > boilup)) return fallback;
            double upperVapor = total * beta * y[publicIndex] + boilup;
            vapor[0][c] = topology.hasVaporPhase(0) ? (topology.hasLiquidPhase(0) ? 0.01 : 1.0) * upperVapor : 0;
            liquid[0][c] = topology.hasLiquidPhase(0) ? upperVapor - vapor[0][c] : 0;
            for (int n = 1; n < nodes; n++) {
                vapor[n][c] = n <= topology.feedTrayNumber() ? upperVapor : boilup;
                liquid[n][c] = !topology.hasLiquidPhase(n) ? 0 : n == topology.reboilerNode() ? feedLiquid - boilup : feedLiquid;
            }
        }
        return new V3DryMeshState(topology, components, liquid, vapor, temperatures);
    }

    /**
     * Applies a bounded Wang-Henke-style material/VLE projection to an existing cold state.
     *
     * <p>The temperature profile is intentionally held fixed. Each sweep calculates PR phase ratios from the
     * current compositions, solves the component tridiagonal material balances, and reconstructs the corresponding
     * phase flows. This is a solver recovery preconditioner only; a subsequent simultaneous MESH solve and fresh
     * audit remain required before publication.</p>
     */
    static V3DryMeshState projectMaterialBalancesAtFixedTemperature(
            V3ColumnProblem problem, V3ThermoModel thermo, V3ThermoWorkspace workspace, V3DryMeshState state) {
        problem = Objects.requireNonNull(problem, "problem");
        thermo = Objects.requireNonNull(thermo, "thermo");
        workspace = Objects.requireNonNull(workspace, "workspace");
        state = Objects.requireNonNull(state, "state");
        if (state.nodeCount() != problem.topology().nodeCount()
                || state.componentCount() != problem.activeComponentBasis().componentCount()) {
            throw new IllegalArgumentException("V3 material projection state does not match its problem");
        }
        V3ColumnTopology topology = problem.topology();
        double[][] liquid = flows(state, true);
        double[][] vapor = flows(state, false);
        double[] temperatures = temperatures(state);
        double[] fixedTotalVaporToLiquidRatios = totalPhaseFlowRatios(liquid, vapor);
        for (int sweep = 0; sweep < MATERIAL_BALANCE_PROJECTION_SWEEPS; sweep++) {
            double[][] updatedLiquid = copyFlows(liquid);
            double[][] updatedVapor = copyFlows(vapor);
            double[][] phaseFlowRatios = phaseFlowRatios(
                    phaseRatios(problem, thermo, workspace, liquid, vapor, temperatures),
                    fixedTotalVaporToLiquidRatios);
            solveMaterialBalancesWithPhaseFlowRatios(problem, phaseFlowRatios, updatedLiquid, updatedVapor);
            blendFlows(liquid, updatedLiquid, MATERIAL_BALANCE_PROJECTION_DAMPING);
            blendFlows(vapor, updatedVapor, MATERIAL_BALANCE_PROJECTION_DAMPING);
            updateBubblePointTemperatures(problem, thermo, workspace, liquid, vapor, temperatures);
        }
        // A material/VLE projection moves hydrocarbon flows and temperatures only; the candidate's free
        // water is carried through unchanged so a recovery seed does not silently dry the wet trays.
        return new V3DryMeshState(topology, state.componentCount(), liquid, vapor, temperatures,
                freeWaterFlows(state));
    }

    private static double[][] copyFlows(double[][] source) {
        double[][] copy = new double[source.length][];
        for (int node = 0; node < source.length; node++) copy[node] = source[node].clone();
        return copy;
    }

    private static void blendFlows(double[][] current, double[][] target, double damping) {
        if (!Double.isFinite(damping) || damping <= 0.0 || damping > 1.0 || current.length != target.length) {
            throw new IllegalArgumentException("V3 material projection flow damping is invalid");
        }
        for (int node = 0; node < current.length; node++) {
            if (current[node].length != target[node].length) {
                throw new IllegalArgumentException("V3 material projection flow rows disagree");
            }
            for (int component = 0; component < current[node].length; component++) {
                double value = current[node][component] + damping * (target[node][component] - current[node][component]);
                if (!Double.isFinite(value) || value < 0.0) {
                    throw new IllegalArgumentException("V3 material projection generated an invalid component flow");
                }
                current[node][component] = value;
            }
        }
    }

    private static void solveMaterialBalancesWithPhaseFlowRatios(
            V3ColumnProblem problem, double[][] phaseFlowRatios, double[][] liquid, double[][] vapor) {
        V3ColumnTopology topology = problem.topology();
        if (topology.dryTopTrayCount() > 0) {
            solvePhaseAvailableMaterialBalances(problem, phaseFlowRatios, liquid, vapor);
            return;
        }
        double[] liquidTotals = new double[liquid.length];
        for (int node = 0; node < liquid.length; node++) liquidTotals[node] = sum(liquid[node]);
        double[] withdrawals = estimatedWithdrawals(problem, liquidTotals);
        for (int component = 0; component < liquid[0].length; component++) {
            double[] componentLiquid = problem.condenserComponentPhases().isVaporOnlyAtCondenser(component)
                    ? solveVaporOnlyCondenserComponentMaterialBalance(
                            problem, component, phaseRatiosColumn(phaseFlowRatios, component), withdrawals)
                    : solveComponentMaterialBalance(
                            problem, component, phaseRatiosColumn(phaseFlowRatios, component), organicRefluxFraction(problem), withdrawals);
            for (int node = 0; node < topology.nodeCount(); node++) {
                liquid[node][component] = componentLiquid[node];
                vapor[node][component] = node == topology.condenserNode()
                        && problem.condenserComponentPhases().isVaporOnlyAtCondenser(component)
                        ? phaseFlowRatios[1][component] * componentLiquid[1]
                        : phaseFlowRatios[node][component] * componentLiquid[node];
            }
        }
    }

    /** Use total component traffic as the TDMA coordinate where a liquid phase can be absent. */
    private static void solvePhaseAvailableMaterialBalances(V3ColumnProblem problem, double[][] ratios,
            double[][] liquid, double[][] vapor) {
        V3ColumnTopology topology = problem.topology();
        int nodes = topology.nodeCount();
        double[] totals = new double[nodes];
        for (int n = 0; n < nodes; n++) totals[n] = sum(liquid[n]);
        double[] withdrawals = estimatedWithdrawals(problem, totals);
        for (int c = 0; c < liquid[0].length; c++) {
            double[] l = new double[nodes], v = new double[nodes];
            for (int n = 0; n < nodes; n++) {
                boolean hasLiquid = topology.hasLiquidPhase(n) && problem.condenserComponentPhases().hasLiquid(topology, n, c);
                l[n] = !hasLiquid ? 0 : !topology.hasVaporPhase(n) ? 1 : 1.0 / (1.0 + ratios[n][c]);
                v[n] = 1.0 - l[n];
            }
            double[] lower = new double[nodes], diagonal = new double[nodes], upper = new double[nodes], rhs = new double[nodes];
            java.util.Arrays.fill(diagonal, -1.0);
            upper[0] = v[1];
            for (int n = 1; n < nodes; n++) {
                lower[n] = (n == 1 ? organicRefluxFraction(problem) : 1.0 - withdrawals[n - 1]) * l[n - 1];
                if (n + 1 < nodes) upper[n] = v[n + 1];
                rhs[n] = 0.0 - problem.nodeFeedMolPerSecond(n, c);
            }
            double[] solution = solveTridiagonal(lower, diagonal, upper, rhs);
            for (int n = 0; n < nodes; n++) { liquid[n][c] = l[n] * solution[n]; vapor[n][c] = v[n] * solution[n]; }
        }
    }

    /**
     * Converts thermodynamic K=y/x values into the component flow ratios V_i/L_i required by the material TDMA.
     *
     * <p>The stage-total V/L factor comes from the prior iterate, exactly as in a sequential Wang-Henke material
     * update. Treating K itself as a component molar-flow ratio is only valid when the two phase totals happen to
     * match, and destabilizes heavy-end recovery at low pressure.</p>
     */
    static double[][] phaseFlowRatios(
            double[][] equilibriumConstants, double[][] liquid, double[][] vapor) {
        if (equilibriumConstants.length != liquid.length || liquid.length != vapor.length) {
            throw new IllegalArgumentException("V3 material phase-ratio grids disagree");
        }
        return phaseFlowRatios(equilibriumConstants, totalPhaseFlowRatios(liquid, vapor));
    }

    private static double[][] phaseFlowRatios(double[][] equilibriumConstants, double[] totalFlowRatios) {
        if (equilibriumConstants.length != totalFlowRatios.length) {
            throw new IllegalArgumentException("V3 material phase-ratio total-flow grid disagrees");
        }
        double[][] ratios = new double[equilibriumConstants.length][];
        for (int node = 0; node < ratios.length; node++) {
            ratios[node] = new double[equilibriumConstants[node].length];
            for (int component = 0; component < ratios[node].length; component++) {
                ratios[node][component] = totalFlowRatios[node] == 0.0 ? 0.0
                        : boundedRatio(totalFlowRatios[node] * equilibriumConstants[node][component]);
            }
        }
        return ratios;
    }

    private static double[] totalPhaseFlowRatios(double[][] liquid, double[][] vapor) {
        if (liquid.length != vapor.length) {
            throw new IllegalArgumentException("V3 material phase-total grids disagree");
        }
        double[] ratios = new double[liquid.length];
        for (int node = 0; node < ratios.length; node++) {
            if (liquid[node].length != vapor[node].length) {
                throw new IllegalArgumentException("V3 material phase-total row dimensions disagree");
            }
            double liquidTotal = sum(liquid[node]);
            double vaporTotal = sum(vapor[node]);
            if (liquidTotal == 0.0 && vaporTotal > 0.0) { ratios[node] = 1.0; continue; }
            if (!(liquidTotal > 0.0) || (node == 0 ? vaporTotal < 0.0 : !(vaporTotal > 0.0))
                    || !Double.isFinite(liquidTotal) || !Double.isFinite(vaporTotal)) {
                throw new IllegalArgumentException("V3 material phase-ratio update has no positive phase total");
            }
            ratios[node] = vaporTotal / liquidTotal;
        }
        return ratios;
    }

    private static double[] phaseRatiosColumn(double[][] phaseRatios, int component) {
        double[] result = new double[phaseRatios.length];
        for (int node = 0; node < result.length; node++) result[node] = phaseRatios[node][component];
        return result;
    }

    private static V3DryMeshState sequentialModularSeed(
            V3ColumnProblem problem,
            V3ThermoModel thermo,
            V3ThermoWorkspace workspace,
            V3DryMeshState materialClosed,
            double feedVaporFraction,
            double feedMolarEnthalpyJoulesPerMol) {
        V3ColumnTopology topology = problem.topology();
        if (!topology.hasLiquidPhase(topology.condenserNode())) return materialClosed;
        double feedFlow = problem.activeComponentBasis().totalFeedFlowMolPerSecond();
        double[] temperatures = temperatures(materialClosed);
        double[][] kValues = phaseRatios(problem, thermo, workspace, flows(materialClosed, true), flows(materialClosed, false),
                temperatures);
        ColdTrafficCandidate best = V3Reflux.of(problem.input()).total()
                ? totalRefluxTrafficGrid(problem, kValues, feedFlow, feedVaporFraction)
                : constantOverflowGrid(problem, kValues, feedFlow, feedVaporFraction);
        if (best == null) {
            throw new IllegalArgumentException("V3 sequential modular initializer found no positive cold traffic candidate");
        }
        ColdTrafficCandidate refreshed = refinePartialCondenserTraffic(
                problem, thermo, workspace, kValues, feedFlow, feedVaporFraction, feedMolarEnthalpyJoulesPerMol,
                best, temperatures);
        return new V3DryMeshState(topology, materialClosed.componentCount(), refreshed.liquidFlows(), refreshed.vaporFlows(),
                temperatures);
    }

    /** The cold traffic of a column with a liquid product at constant molar overflow: the product shares of the grid whose tray balances sum best; null where none is positive. */
    private static ColdTrafficCandidate constantOverflowGrid(
            V3ColumnProblem problem, double[][] kValues, double feedFlow, double feedVaporFraction) {
        boolean vaporProduct = problem.topology().hasVaporPhase(0);
        ColdTrafficCandidate best = null;
        for (int liquidStep = 1; liquidStep < COLD_TRAFFIC_GRID_DIVISIONS; liquidStep++) {
            for (int vaporStep = vaporProduct ? 1 : 0;
                 liquidStep + vaporStep < COLD_TRAFFIC_GRID_DIVISIONS && (vaporProduct || vaporStep == 0); vaporStep++) {
                best = better(best, coldTrafficCandidate(problem, kValues, feedFlow, feedVaporFraction,
                        liquidStep / (double) COLD_TRAFFIC_GRID_DIVISIONS, vaporStep / (double) COLD_TRAFFIC_GRID_DIVISIONS));
            }
        }
        return best;
    }

    /**
     * The cold traffic of a total-reflux column at constant molar overflow: with no liquid product, the grid runs over the
     * condensate, all of which returns, and over the vapour product.
     */
    private static ColdTrafficCandidate totalRefluxTrafficGrid(
            V3ColumnProblem problem, double[][] kValues, double feedFlow, double feedVaporFraction) {
        int nodes = problem.topology().nodeCount();
        ColdTrafficCandidate best = null;
        for (int condensateStep = 1; condensateStep < COLD_TRAFFIC_GRID_DIVISIONS; condensateStep++) {
            double condensate = condensateStep / (double) COLD_TRAFFIC_GRID_DIVISIONS * feedFlow;
            for (int vaporStep = 0; vaporStep < TOTAL_REFLUX_VAPOR_STEPS; vaporStep++) {
                double vaporProductFraction = totalRefluxVaporFraction(vaporStep);
                double[] liquidTotals = new double[nodes];
                double[] vaporTotals = new double[nodes];
                if (!buildColdTrafficTotals(problem, feedFlow, feedVaporFraction, 0.0, condensate,
                        vaporProductFraction * feedFlow, liquidTotals, vaporTotals)) continue;
                best = better(best, coldTrafficCandidate(problem, kValues, feedFlow, feedVaporFraction,
                        liquidTotals, vaporTotals, 0.0, vaporProductFraction));
            }
        }
        return best;
    }

    private static double totalRefluxVaporFraction(int step) {
        double fraction = TOTAL_REFLUX_LARGEST_VAPOR_FRACTION;
        for (int k = 0; k < step; k++) fraction *= TOTAL_REFLUX_VAPOR_STEP_FACTOR;
        return fraction;
    }

    private static ColdTrafficCandidate better(ColdTrafficCandidate best, ColdTrafficCandidate candidate) {
        return candidate != null && (best == null || candidate.sumRatesMismatch() < best.sumRatesMismatch())
                ? candidate : best;
    }

    /** Applies a bounded bubble-point Newton correction on every non-condenser equilibrium node. */
    private static double updateBubblePointTemperatures(
            V3ColumnProblem problem,
            V3ThermoModel thermo,
            V3ThermoWorkspace workspace,
            ColdTrafficCandidate candidate,
            double[] temperatures) {
        return updateBubblePointTemperatures(
                problem, thermo, workspace, candidate.liquidFlows(), candidate.vaporFlows(), temperatures);
    }

    private static double updateBubblePointTemperatures(
            V3ColumnProblem problem,
            V3ThermoModel thermo,
            V3ThermoWorkspace workspace,
            double[][] liquidFlows,
            double[][] vaporFlows,
            double[] temperatures) {
        V3ColumnTopology topology = problem.topology();
        V3ActiveComponentBasis active = problem.activeComponentBasis();
        double maximumChange = 0.0;
        for (int node = 1; node <= topology.reboilerNode(); node++) {
            if (!topology.hasLiquidPhase(node)) continue;
            double temperature = temperatures[node];
            double residual = bubblePointResidual(problem, thermo, workspace, active,
                    liquidFlows[node], vaporFlows[node], node, temperature);
            double upperResidual = bubblePointResidual(problem, thermo, workspace, active,
                    liquidFlows[node], vaporFlows[node], node,
                    temperature + BUBBLE_POINT_DIFFERENCE_KELVIN);
            double lowerResidual = bubblePointResidual(problem, thermo, workspace, active,
                    liquidFlows[node], vaporFlows[node], node,
                    temperature - BUBBLE_POINT_DIFFERENCE_KELVIN);
            double derivative = (upperResidual - lowerResidual) / (2.0 * BUBBLE_POINT_DIFFERENCE_KELVIN);
            if (!Double.isFinite(residual) || !Double.isFinite(derivative) || Math.abs(derivative) <= 1.0e-12) continue;
            double correction = Math.clamp(-residual / derivative,
                    -BUBBLE_POINT_MAXIMUM_TEMPERATURE_CHANGE_KELVIN,
                    BUBBLE_POINT_MAXIMUM_TEMPERATURE_CHANGE_KELVIN);
            double updated = temperature + BUBBLE_POINT_DAMPING * correction;
            if (Double.isFinite(updated) && updated > 0.0) {
                temperatures[node] = updated;
                maximumChange = Math.max(maximumChange, Math.abs(updated - temperature));
            }
        }
        return maximumChange;
    }

    private static double bubblePointResidual(
            V3ColumnProblem problem,
            V3ThermoModel thermo,
            V3ThermoWorkspace workspace,
            V3ActiveComponentBasis active,
            double[] liquidFlows,
            double[] vaporFlows,
            int node,
            double temperatureKelvin) {
        if (!Double.isFinite(temperatureKelvin) || temperatureKelvin <= 0.0) return Double.NaN;
        double[] liquidComposition = publicComposition(active, liquidFlows);
        double[] vaporComposition = publicComposition(active, vaporFlows);
        double pressure = problem.nodePressurePascal(node);
        V3FugacityResult liquid = thermo.fugacity(
                temperatureKelvin, pressure, liquidComposition, Root.LIQUID, workspace);
        V3FugacityResult vapor = thermo.fugacity(
                temperatureKelvin, pressure, vaporComposition, Root.VAPOR, workspace);
        double sum = 0.0;
        for (int component = 0; component < active.componentCount(); component++) {
            int publicComponent = active.publicIndex(component);
            sum += liquidComposition[publicComponent] * DeterministicMath.exp(
                    liquid.logFugacityCoefficient(publicComponent) - vapor.logFugacityCoefficient(publicComponent));
        }
        return sum - 1.0;
    }

    /**
     * Sequential condenser traffic tear. The liquid node is split into reflux and liquid distillate;
     * a partial condenser also has an independently solved vapor product. At total reflux there is no liquid distillate,
     * and the vapor product is the torn one.
     *
     * <p>The energy balance of the first compositions may give no traffic. The sweep then takes the constant-overflow grid at its present ratios and goes on, for the trays still stand on
     * the first guess's temperatures, not at their bubble points: on many trays a component between the ends' volatilities would keep circulating there at any multiple of the feed.</p>
     */
    private static ColdTrafficCandidate refinePartialCondenserTraffic(
            V3ColumnProblem problem,
            V3ThermoModel thermo,
            V3ThermoWorkspace workspace,
            double[][] kValues,
            double feedFlow,
            double feedVaporFraction,
            double feedMolarEnthalpyJoulesPerMol,
            ColdTrafficCandidate initial,
            double[] temperatures) {
        ColdTrafficCandidate current = initial;
        boolean totalReflux = V3Reflux.of(problem.input()).total();
        double productFraction = totalReflux ? initial.vaporProductFraction() : initial.liquidProductFraction();
        for (int sweep = 0; sweep < MAXIMUM_PARTIAL_CONDENSER_TEAR_SWEEPS; sweep++) {
            double maximumTemperatureChange = updateBubblePointTemperatures(
                    problem, thermo, workspace, current, temperatures);
            double[][] currentK = phaseRatios(
                    problem, thermo, workspace, current.liquidFlows(), current.vaporFlows(), temperatures);
            double currentKChange = blendLogPhaseRatios(kValues, currentK, COLD_TRAFFIC_DAMPING);
            EnergyProperties enthalpies = energyProperties(problem, thermo, workspace, current, temperatures);
            if (enthalpies == null) break;
            ColdTrafficCandidate energyRefreshed = totalReflux
                    ? selectTotalRefluxEnergyCandidate(problem, kValues, feedFlow, feedVaporFraction, productFraction,
                            enthalpies, feedMolarEnthalpyJoulesPerMol)
                    : selectPartialCondenserEnergyCandidate(
                    problem, kValues, feedFlow, feedVaporFraction, productFraction, enthalpies,
                    feedMolarEnthalpyJoulesPerMol);
            if (energyRefreshed == null && !totalReflux) {
                energyRefreshed = constantOverflowGrid(problem, kValues, feedFlow, feedVaporFraction);
            }
            if (energyRefreshed == null) break;
            double actualProductFraction = totalReflux
                    ? sum(energyRefreshed.vaporFlows()[problem.topology().condenserNode()]) / feedFlow
                    : (1.0 - organicRefluxFraction(problem))
                    * sum(energyRefreshed.liquidFlows()[problem.topology().condenserNode()]) / feedFlow;
            if (!(actualProductFraction > 0.0) || actualProductFraction >= 1.0) break;
            double trafficChange = Math.abs(actualProductFraction - productFraction);
            productFraction += COLD_TRAFFIC_DAMPING
                    * (actualProductFraction - productFraction);
            double[][] refreshedK = phaseRatios(problem, thermo, workspace,
                    energyRefreshed.liquidFlows(), energyRefreshed.vaporFlows(), temperatures);
            double refreshedKChange = blendLogPhaseRatios(kValues, refreshedK, COLD_TRAFFIC_DAMPING);
            current = energyRefreshed;
            if (trafficChange <= 1.0e-6 && Math.max(currentKChange, refreshedKChange) <= 1.0e-5
                    && maximumTemperatureChange <= 1.0e-5) break;
        }
        return current;
    }

    private static double blendLogPhaseRatios(double[][] current, double[][] target, double damping) {
        double maximumLogChange = 0.0;
        for (int node = 0; node < current.length; node++) {
            for (int component = 0; component < current[node].length; component++) {
                maximumLogChange = Math.max(maximumLogChange,
                        Math.abs(DeterministicMath.log(target[node][component]) - DeterministicMath.log(current[node][component])));
                current[node][component] = DeterministicMath.exp((1.0 - damping) * DeterministicMath.log(current[node][component])
                        + damping * DeterministicMath.log(target[node][component]));
            }
        }
        return maximumLogChange;
    }

    private static ColdTrafficCandidate partialCondenserEnergyCandidate(
            V3ColumnProblem problem,
            double[][] kValues,
            double feedFlow,
            double feedVaporFraction,
            double liquidProductFraction,
            EnergyProperties enthalpies,
            double feedMolarEnthalpyJoulesPerMol) {
        double liquidProduct = liquidProductFraction * feedFlow;
        if (!(liquidProduct > 0.0) || liquidProduct >= feedFlow) return null;
        double vaporProbe = Math.max(feedFlow * 0.1, 1.0e-6);
        double condensate = condensate(problem, liquidProduct);
        double zeroMismatch = reboilerTrafficMismatch(
                problem, enthalpies, feedFlow, liquidProduct, condensate, 0.0, feedMolarEnthalpyJoulesPerMol);
        double probeMismatch = reboilerTrafficMismatch(
                problem, enthalpies, feedFlow, liquidProduct, condensate, vaporProbe, feedMolarEnthalpyJoulesPerMol);
        double slope = (probeMismatch - zeroMismatch) / vaporProbe;
        if (!Double.isFinite(zeroMismatch) || !Double.isFinite(slope) || Math.abs(slope) <= 1.0e-12) return null;
        double vaporProduct = -zeroMismatch / slope;
        if (!(vaporProduct > 0.0) || liquidProduct + vaporProduct >= feedFlow) return null;
        TrafficTotals traffic = partialCondenserEnergyTrafficTotals(
                problem, enthalpies, feedFlow, liquidProduct, condensate, vaporProduct, feedMolarEnthalpyJoulesPerMol);
        if (traffic == null || !positiveFiniteTraffic(traffic)) return null;
        return coldTrafficCandidate(problem, kValues, feedFlow, feedVaporFraction,
                traffic.liquidTotals(), traffic.vaporTotals(), liquidProductFraction, vaporProduct / feedFlow);
    }

    private static ColdTrafficCandidate selectPartialCondenserEnergyCandidate(
            V3ColumnProblem problem,
            double[][] kValues,
            double feedFlow,
            double feedVaporFraction,
            double preferredLiquidProductFraction,
            EnergyProperties enthalpies,
            double feedMolarEnthalpyJoulesPerMol) {
        if (!problem.topology().hasVaporPhase(problem.topology().condenserNode())) {
            return totalCondenserEnergyCandidate(problem, kValues, feedFlow, feedVaporFraction,
                    enthalpies, feedMolarEnthalpyJoulesPerMol);
        }
        ColdTrafficCandidate best = partialCondenserEnergyCandidate(
                problem, kValues, feedFlow, feedVaporFraction, preferredLiquidProductFraction, enthalpies,
                feedMolarEnthalpyJoulesPerMol);
        for (int step = 1; step < 32; step++) {
            ColdTrafficCandidate candidate = partialCondenserEnergyCandidate(
                    problem, kValues, feedFlow, feedVaporFraction, step / 32.0, enthalpies,
                    feedMolarEnthalpyJoulesPerMol);
            if (candidate != null && (best == null || candidate.sumRatesMismatch() < best.sumRatesMismatch())) {
                best = candidate;
            }
        }
        return best;
    }

    /** With no vapor product, the energy recurrence determines liquid distillate flow directly. */
    private static ColdTrafficCandidate totalCondenserEnergyCandidate(
            V3ColumnProblem problem, double[][] kValues, double feedFlow, double feedVaporFraction,
            EnergyProperties enthalpies, double feedMolarEnthalpyJoulesPerMol) {
        double probe = feedFlow * 0.1;
        double zeroMismatch = reboilerTrafficMismatch(
                problem, enthalpies, feedFlow, 0.0, condensate(problem, 0.0), 0.0, feedMolarEnthalpyJoulesPerMol);
        double probeMismatch = reboilerTrafficMismatch(
                problem, enthalpies, feedFlow, probe, condensate(problem, probe), 0.0, feedMolarEnthalpyJoulesPerMol);
        double slope = (probeMismatch - zeroMismatch) / probe;
        if (!Double.isFinite(zeroMismatch) || !Double.isFinite(slope) || Math.abs(slope) <= 1.0e-12) return null;
        double liquidProduct = -zeroMismatch / slope;
        if (!(liquidProduct > 0.0) || liquidProduct >= feedFlow) return null;
        TrafficTotals traffic = partialCondenserEnergyTrafficTotals(
                problem, enthalpies, feedFlow, liquidProduct, condensate(problem, liquidProduct), 0.0, feedMolarEnthalpyJoulesPerMol);
        if (traffic == null || !positiveFiniteTraffic(traffic)) return null;
        return coldTrafficCandidate(problem, kValues, feedFlow, feedVaporFraction,
                traffic.liquidTotals(), traffic.vaporTotals(), liquidProduct / feedFlow, 0.0);
    }

    /** The condensate whose distillate is {@code liquidProduct} at the authored reflux ratio. */
    private static double condensate(V3ColumnProblem problem, double liquidProduct) {
        return (1.0 + V3Reflux.of(problem.input()).ratio()) * liquidProduct;
    }

    /**
     * At total reflux the overhead product is the vapor alone: for a vapor product the energy recurrence determines the
     * condensate, which all returns. The preferred vapor product and the grid's compete on the phases' sum rates.
     */
    private static ColdTrafficCandidate selectTotalRefluxEnergyCandidate(
            V3ColumnProblem problem, double[][] kValues, double feedFlow, double feedVaporFraction,
            double preferredVaporProductFraction, EnergyProperties enthalpies, double feedMolarEnthalpyJoulesPerMol) {
        ColdTrafficCandidate best = totalRefluxEnergyCandidate(problem, kValues, feedFlow, feedVaporFraction,
                preferredVaporProductFraction, enthalpies, feedMolarEnthalpyJoulesPerMol);
        for (int step = 0; step < TOTAL_REFLUX_VAPOR_STEPS; step++) {
            best = better(best, totalRefluxEnergyCandidate(problem, kValues, feedFlow, feedVaporFraction,
                    totalRefluxVaporFraction(step), enthalpies, feedMolarEnthalpyJoulesPerMol));
        }
        return best;
    }

    private static ColdTrafficCandidate totalRefluxEnergyCandidate(
            V3ColumnProblem problem, double[][] kValues, double feedFlow, double feedVaporFraction,
            double vaporProductFraction, EnergyProperties enthalpies, double feedMolarEnthalpyJoulesPerMol) {
        double vaporProduct = vaporProductFraction * feedFlow;
        double probe = feedFlow * 0.1;
        double zeroMismatch = reboilerTrafficMismatch(
                problem, enthalpies, feedFlow, 0.0, 0.0, vaporProduct, feedMolarEnthalpyJoulesPerMol);
        double probeMismatch = reboilerTrafficMismatch(
                problem, enthalpies, feedFlow, 0.0, probe, vaporProduct, feedMolarEnthalpyJoulesPerMol);
        double slope = (probeMismatch - zeroMismatch) / probe;
        if (!Double.isFinite(zeroMismatch) || !Double.isFinite(slope) || Math.abs(slope) <= 1.0e-12) return null;
        double condensate = -zeroMismatch / slope;
        if (!(condensate > 0.0)) return null;
        TrafficTotals traffic = partialCondenserEnergyTrafficTotals(
                problem, enthalpies, feedFlow, 0.0, condensate, vaporProduct, feedMolarEnthalpyJoulesPerMol);
        if (traffic == null || !positiveFiniteTraffic(traffic)) return null;
        return coldTrafficCandidate(problem, kValues, feedFlow, feedVaporFraction,
                traffic.liquidTotals(), traffic.vaporTotals(), 0.0, vaporProductFraction);
    }

    private static EnergyProperties energyProperties(
            V3ColumnProblem problem,
            V3ThermoModel thermo,
            V3ThermoWorkspace workspace,
            ColdTrafficCandidate reference,
            double[] temperatures) {
        int nodes = problem.topology().nodeCount();
        double[] liquidEnthalpy = new double[nodes];
        double[] vaporEnthalpy = new double[nodes];
        V3ActiveComponentBasis active = problem.activeComponentBasis();
        for (int node = 0; node < nodes; node++) {
            try {
                double pressure = problem.nodePressurePascal(node);
                liquidEnthalpy[node] = thermo.molarEnthalpy(temperatures[node], pressure,
                        publicComposition(active, reference.liquidFlows()[node]), Root.LIQUID, workspace);
                if (problem.topology().hasVaporPhase(node)) {
                    vaporEnthalpy[node] = thermo.molarEnthalpy(temperatures[node], pressure,
                            publicComposition(active, reference.vaporFlows()[node]), Root.VAPOR, workspace);
                }
            } catch (V3ThermoException | IllegalArgumentException unavailable) {
                return null;
            }
            if (!Double.isFinite(liquidEnthalpy[node]) || !Double.isFinite(vaporEnthalpy[node])) return null;
        }
        return new EnergyProperties(liquidEnthalpy, vaporEnthalpy);
    }

    private static double reboilerTrafficMismatch(
            V3ColumnProblem problem,
            EnergyProperties enthalpies,
            double feedFlow,
            double liquidProduct,
            double condensate,
            double vaporProduct,
            double feedMolarEnthalpyJoulesPerMol) {
        TrafficTotals traffic = partialCondenserEnergyTrafficTotals(
                problem, enthalpies, feedFlow, liquidProduct, condensate, vaporProduct, feedMolarEnthalpyJoulesPerMol);
        if (traffic == null) return Double.NaN;
        return traffic.trayPredictedReboilerVapor() - traffic.vaporTotals()[problem.topology().reboilerNode()];
    }

    private static TrafficTotals partialCondenserEnergyTrafficTotals(
            V3ColumnProblem problem,
            EnergyProperties enthalpies,
            double feedFlow,
            double liquidProduct,
            double condensate,
            double vaporProduct,
            double feedMolarEnthalpyJoulesPerMol) {
        V3ColumnTopology topology = problem.topology();
        int reboiler = topology.reboilerNode();
        double bottoms = feedFlow - liquidProduct - vaporProduct
                - problem.input().sideDraws().stream().mapToDouble(V3SideDrawSpec::molarFlowMolPerSecond).sum();
        if (!Double.isFinite(bottoms)) return null;
        double[] liquid = new double[reboiler + 1];
        double[] vapor = new double[reboiler + 1];
        liquid[0] = condensate;
        vapor[0] = vaporProduct;
        vapor[1] = liquid[0] + vapor[0];
        double feedBefore = 0.0;
        double drawsBefore = 0.0;
        for (int tray = 1; tray <= topology.trayCount(); tray++) {
            double feedAtTray = tray == topology.feedTrayNumber() ? feedFlow : 0.0;
            double alpha = enthalpies.liquid()[tray - 1] - enthalpies.vapor()[tray];
            double beta = enthalpies.vapor()[tray + 1] - enthalpies.liquid()[tray];
            double gamma = (feedBefore - liquidProduct - vaporProduct - drawsBefore)
                    * (enthalpies.liquid()[tray] - enthalpies.liquid()[tray - 1])
                    + feedAtTray * (enthalpies.liquid()[tray] - feedMolarEnthalpyJoulesPerMol);
            if (!Double.isFinite(alpha) || !Double.isFinite(beta) || !Double.isFinite(gamma)
                    || Math.abs(beta) <= 1.0e-12) return null;
            double nextVapor = (gamma - alpha * vapor[tray]) / beta;
            if (tray < topology.trayCount()) {
                vapor[tray + 1] = nextVapor;
                feedBefore += feedAtTray;
                drawsBefore += problem.nodeSideDrawMolPerSecond(tray);
                continue;
            }
            double reboilerDuty = specification(problem, V3ColumnSpecification.ReboilerDuty.class).watts();
            double reboilerVapor = (bottoms * (enthalpies.liquid()[reboiler]
                    - enthalpies.liquid()[topology.trayCount()]) - reboilerDuty)
                    / (enthalpies.liquid()[topology.trayCount()] - enthalpies.vapor()[reboiler]);
            if (!Double.isFinite(nextVapor) || !Double.isFinite(reboilerVapor)) return null;
            vapor[reboiler] = reboilerVapor;
            double cumulativeFeed = 0.0;
            double cumulativeDraw = 0.0;
            for (int liquidTray = 1; liquidTray <= topology.trayCount(); liquidTray++) {
                if (liquidTray == topology.feedTrayNumber()) cumulativeFeed += feedFlow;
                liquid[liquidTray] = vapor[liquidTray + 1] + cumulativeFeed - liquidProduct - vaporProduct - cumulativeDraw;
                cumulativeDraw += problem.nodeSideDrawMolPerSecond(liquidTray);
                if (!Double.isFinite(liquid[liquidTray])) return null;
            }
            liquid[reboiler] = bottoms;
            if (!Double.isFinite(liquid[reboiler])) return null;
            return new TrafficTotals(liquid, vapor, nextVapor);
        }
        throw new IllegalStateException("V3 partial-condenser energy recurrence did not reach the reboiler");
    }

    private static ColdTrafficCandidate coldTrafficCandidate(
            V3ColumnProblem problem,
            double[][] kValues,
            double feedFlow,
            double feedVaporFraction,
            double liquidProductFraction,
            double vaporProductFraction) {
        V3ColumnTopology topology = problem.topology();
        int nodes = topology.nodeCount();
        int components = problem.activeComponentBasis().componentCount();
        double[] liquidTotals = new double[nodes];
        double[] vaporTotals = new double[nodes];
        double liquidProduct = liquidProductFraction * feedFlow;
        double refluxFraction = organicRefluxFraction(problem);
        if (!(liquidProduct > 0.0) || refluxFraction >= 1.0
                || !buildColdTrafficTotals(problem, feedFlow, feedVaporFraction, liquidProduct,
                        liquidProduct / (1.0 - refluxFraction), vaporProductFraction * feedFlow, liquidTotals, vaporTotals)) {
            return null;
        }
        return coldTrafficCandidate(problem, kValues, feedFlow, feedVaporFraction,
                liquidTotals, vaporTotals, liquidProductFraction, vaporProductFraction);
    }

    private static ColdTrafficCandidate coldTrafficCandidate(
            V3ColumnProblem problem,
            double[][] kValues,
            double feedFlow,
            double feedVaporFraction,
            double[] liquidTotals,
            double[] vaporTotals,
            double liquidProductFraction,
            double vaporProductFraction) {
        int nodes = problem.topology().nodeCount();
        int components = problem.activeComponentBasis().componentCount();
        if (liquidTotals.length != nodes || vaporTotals.length != nodes) {
            throw new IllegalArgumentException("V3 partial-condenser traffic dimensions disagree");
        }
        double[][] liquid = new double[nodes][components];
        double[][] vapor = new double[nodes][components];
        double[] withdrawals = estimatedWithdrawals(problem, liquidTotals);
        for (int component = 0; component < components; component++) {
            double[] componentPhaseRatios = new double[nodes];
            for (int node = 0; node < nodes; node++) {
                componentPhaseRatios[node] = vaporTotals[node] == 0.0 ? 0.0 : boundedRatio(
                        kValues[node][component] * vaporTotals[node] / liquidTotals[node]);
            }
            double[] componentLiquid;
            try {
                componentLiquid = problem.condenserComponentPhases().isVaporOnlyAtCondenser(component)
                        ? solveVaporOnlyCondenserComponentMaterialBalance(problem, component, componentPhaseRatios, withdrawals)
                        : solveComponentMaterialBalance(
                                problem, component, componentPhaseRatios, organicRefluxFraction(problem), withdrawals);
            } catch (IllegalArgumentException singularOrNegative) {
                return null;
            }
            for (int node = 0; node < nodes; node++) {
                liquid[node][component] = componentLiquid[node];
                vapor[node][component] = node == 0 && problem.condenserComponentPhases().isVaporOnlyAtCondenser(component)
                        ? componentPhaseRatios[1] * componentLiquid[1]
                        : componentPhaseRatios[node] * componentLiquid[node];
            }
        }
        double mismatch = sumRatesMismatch(liquid, vapor, liquidTotals, vaporTotals);
        return Double.isFinite(mismatch)
                ? new ColdTrafficCandidate(liquid, vapor, mismatch, liquidProductFraction, vaporProductFraction) : null;
    }

    private static boolean positiveFiniteTraffic(TrafficTotals traffic) {
        double[] liquid = traffic.liquidTotals();
        double[] vapor = traffic.vaporTotals();
        if (liquid.length != vapor.length) return false;
        for (int node = 0; node < liquid.length; node++) {
            if (!(liquid[node] > 0.0) || (node == 0 ? vapor[node] < 0.0 : !(vapor[node] > 0.0))
                    || !Double.isFinite(liquid[node]) || !Double.isFinite(vapor[node])) return false;
        }
        return true;
    }

    private static boolean buildColdTrafficTotals(
            V3ColumnProblem problem,
            double feedFlow,
            double feedVaporFraction,
            double liquidProduct,
            double condensate,
            double overheadVapor,
            double[] liquidTotals,
            double[] vaporTotals) {
        double totalDraw = problem.input().sideDraws().stream().mapToDouble(V3SideDrawSpec::molarFlowMolPerSecond).sum();
        double bottoms = feedFlow - liquidProduct - overheadVapor - totalDraw;
        double refluxFraction = organicRefluxFraction(problem);
        boolean hasVaporProduct = problem.topology().hasVaporPhase(problem.topology().condenserNode());
        if ((hasVaporProduct ? !(overheadVapor > 0.0) : overheadVapor != 0.0) || !(bottoms > 0.0)) return false;
        if (!Double.isFinite(condensate) || condensate <= 0.0) return false;
        liquidTotals[0] = condensate;
        vaporTotals[0] = overheadVapor;
        double incomingLiquid = refluxFraction * condensate;
        double upwardVapor = condensate + overheadVapor;
        V3ColumnTopology topology = problem.topology();
        for (int tray = 1; tray <= topology.trayCount(); tray++) {
            double liquidFeed = tray == topology.feedTrayNumber() ? (1.0 - feedVaporFraction) * feedFlow : 0.0;
            double vaporFeed = tray == topology.feedTrayNumber() ? feedVaporFraction * feedFlow : 0.0;
            double liquidOut = incomingLiquid + liquidFeed;
            if (!(liquidOut > 0.0) || !(upwardVapor > 0.0)) return false;
            liquidTotals[tray] = liquidOut;
            vaporTotals[tray] = upwardVapor;
            incomingLiquid = liquidOut - problem.nodeSideDrawMolPerSecond(tray);
            if (!(incomingLiquid > 0.0)) return false;
            upwardVapor -= vaporFeed;
        }
        double balanceClosedBottoms = incomingLiquid - upwardVapor;
        if (!(balanceClosedBottoms > 0.0) || !(upwardVapor > 0.0)
                || Math.abs(balanceClosedBottoms - bottoms) > 1.0e-10 * Math.max(1.0, feedFlow)) return false;
        liquidTotals[topology.reboilerNode()] = balanceClosedBottoms;
        vaporTotals[topology.reboilerNode()] = upwardVapor;
        return true;
    }

    private static double sumRatesMismatch(
            double[][] liquid, double[][] vapor, double[] liquidTotals, double[] vaporTotals) {
        double mismatch = 0.0;
        for (int node = 0; node < liquid.length; node++) {
            double liquidSum = 0.0;
            double vaporSum = 0.0;
            for (int component = 0; component < liquid[node].length; component++) {
                liquidSum += liquid[node][component];
                vaporSum += vapor[node][component];
            }
            if (!(liquidSum > 0.0)) return Double.POSITIVE_INFINITY;
            mismatch = Math.max(mismatch, Math.abs(DeterministicMath.log(liquidSum / liquidTotals[node])));
            if (node == 0 && vaporSum == 0.0 && vaporTotals[node] == 0.0) continue;
            if (!(vaporSum > 0.0)) return Double.POSITIVE_INFINITY;
            mismatch = Math.max(mismatch, Math.abs(DeterministicMath.log(vaporSum / vaporTotals[node])));
        }
        return mismatch;
    }

    private static double sum(double[] values) {
        double total = 0.0;
        for (double value : values) total += value;
        return total;
    }

    /**
     * Each node's K = y / x from the fugacities of its own two compositions; 1 where the topology gives it one phase.
     *
     * <p>A node whose two phases are one fluid has no ratio from the equation of state: with one composition on one root every
     * K is 1, the seed separates nothing, and its sums close exactly. So it starts from Wilson's K, as the feed flash does. The cold seed
     * gives every node the feed's composition, and a heavy oil has no vapour root of its own there: 31.5 kg/s of hydrotreated residue only to
     * 0.13 MPa at 507 K (batch 2026-12-25-amine-absorption, HEAVY_END_COLUMNS_PLAN.md). Whether it is one fluid is the audit's own question
     * ({@link V3AcceptanceAuditor#ONE_FLUID}), so no seed offers what the audit refuses. The question to the bit would miss it: the two
     * compositions are normalised from different amounts and differ by rounding.</p>
     */
    static double[][] phaseRatios(
            V3ColumnProblem problem,
            V3ThermoModel thermo,
            V3ThermoWorkspace workspace,
            double[][] liquid,
            double[][] vapor,
            double[] temperatures) {
        V3ActiveComponentBasis active = problem.activeComponentBasis();
        double[][] ratios = new double[liquid.length][active.componentCount()];
        for (int node = 0; node < liquid.length; node++) {
            if (!problem.topology().hasLiquidPhase(node)) {
                java.util.Arrays.fill(ratios[node], 1.0);
                continue;
            }
            if (!problem.topology().hasVaporPhase(node)) {
                java.util.Arrays.fill(ratios[node], 1.0);
                continue;
            }
            double[] liquidComposition = publicComposition(active, liquid[node]);
            double[] vaporComposition = publicComposition(active, vapor[node]);
            V3FugacityResult liquidResult = thermo.fugacity(
                    temperatures[node], problem.nodePressurePascal(node), liquidComposition,
                    Root.LIQUID, workspace);
            V3FugacityResult vaporResult = thermo.fugacity(
                    temperatures[node], problem.nodePressurePascal(node), vaporComposition,
                    Root.VAPOR, workspace);
            double[] start = V3AcceptanceAuditor.apart(liquidComposition, vaporComposition, 1.0) <= V3AcceptanceAuditor.ONE_FLUID
                    && V3AcceptanceAuditor.oneRoot(liquidResult, vaporResult, V3AcceptanceAuditor.ONE_FLUID)
                    ? thermo.wilsonRatios(temperatures[node], problem.nodePressurePascal(node), workspace) : null;
            for (int component = 0; component < active.componentCount(); component++) {
                int publicComponent = active.publicIndex(component);
                ratios[node][component] = boundedRatio(start != null ? start[publicComponent] : DeterministicMath.exp(
                        liquidResult.logFugacityCoefficient(publicComponent)
                                - vaporResult.logFugacityCoefficient(publicComponent)));
            }
        }
        return ratios;
    }

    private static double[] solveComponentMaterialBalance(
            V3ColumnProblem problem, int component, double[] phaseRatios, double refluxFraction, double[] withdrawals) {
        V3ColumnTopology topology = problem.topology();
        int reboiler = topology.reboilerNode();
        double[] lower = new double[reboiler + 1];
        double[] diagonal = new double[reboiler + 1];
        double[] upper = new double[reboiler + 1];
        double[] rightHandSide = new double[reboiler + 1];

        diagonal[0] = -(1.0 + phaseRatios[0]);
        upper[0] = phaseRatios[1];
        for (int tray = 1; tray <= topology.trayCount(); tray++) {
            lower[tray] = tray == 1 ? refluxFraction : 1.0 - withdrawals[tray - 1];
            diagonal[tray] = -(1.0 + phaseRatios[tray]);
            upper[tray] = phaseRatios[tray + 1];
            rightHandSide[tray] = 0.0 - problem.nodeFeedMolPerSecond(tray, component);
        }
        lower[reboiler] = reboiler == 1 ? refluxFraction : 1.0 - withdrawals[reboiler - 1];
        rightHandSide[reboiler] = 0.0 - problem.nodeFeedMolPerSecond(reboiler, component);
        diagonal[reboiler] = -(1.0 + phaseRatios[reboiler]);
        return solveTridiagonal(lower, diagonal, upper, rightHandSide);
    }

    /** Solves a vapor-only condenser component with V1=V0 and no liquid reflux or condenser VLE row. */
    private static double[] solveVaporOnlyCondenserComponentMaterialBalance(
            V3ColumnProblem problem, int component, double[] phaseRatios, double[] withdrawals) {
        V3ColumnTopology topology = problem.topology();
        int reboiler = topology.reboilerNode();
        double[] lower = new double[reboiler];
        double[] diagonal = new double[reboiler];
        double[] upper = new double[reboiler];
        double[] rightHandSide = new double[reboiler];
        for (int tray = 1; tray <= topology.trayCount(); tray++) {
            int row = tray - 1;
            lower[row] = tray == 1 ? 0.0 : 1.0 - withdrawals[tray - 1];
            diagonal[row] = -(1.0 + phaseRatios[tray]);
            upper[row] = phaseRatios[tray + 1];
            rightHandSide[row] = 0.0 - problem.nodeFeedMolPerSecond(tray, component);
        }
        int reboilerRow = reboiler - 1;
        lower[reboilerRow] = reboiler == 1 ? 0.0 : 1.0 - withdrawals[reboiler - 1];
        rightHandSide[reboilerRow] = 0.0 - problem.nodeFeedMolPerSecond(reboiler, component);
        diagonal[reboilerRow] = -(1.0 + phaseRatios[reboiler]);
        double[] reducedSolution = solveTridiagonal(lower, diagonal, upper, rightHandSide);
        double[] liquid = new double[reboiler + 1];
        System.arraycopy(reducedSolution, 0, liquid, 1, reducedSolution.length);
        return liquid;
    }

    /** A seed-only cap; the residual and acceptance audit always use the uncapped physical split. */
    private static double[] estimatedWithdrawals(V3ColumnProblem problem, double[] liquidTotals) {
        double[] withdrawals = new double[liquidTotals.length];
        for (V3SideDrawSpec draw : problem.input().sideDraws()) {
            withdrawals[draw.trayNumber()] = Math.min(0.95,
                    draw.molarFlowMolPerSecond() / liquidTotals[draw.trayNumber()]);
        }
        return withdrawals;
    }

    private static double[] solveTridiagonal(
            double[] lower, double[] diagonal, double[] upper, double[] rightHandSide) {
        int size = diagonal.length;
        if (lower.length != size || upper.length != size || rightHandSide.length != size) {
            throw new IllegalArgumentException("V3 sequential material system dimensions disagree");
        }
        double[] transformedUpper = new double[size];
        double[] transformedRightHandSide = new double[size];
        double pivot = diagonal[0];
        requirePivot(pivot);
        transformedUpper[0] = upper[0] / pivot;
        transformedRightHandSide[0] = rightHandSide[0] / pivot;
        for (int row = 1; row < size; row++) {
            pivot = diagonal[row] - lower[row] * transformedUpper[row - 1];
            requirePivot(pivot);
            transformedUpper[row] = row == size - 1 ? 0.0 : upper[row] / pivot;
            transformedRightHandSide[row] = (rightHandSide[row]
                    - lower[row] * transformedRightHandSide[row - 1]) / pivot;
        }
        double[] solution = new double[size];
        solution[size - 1] = transformedRightHandSide[size - 1];
        for (int row = size - 2; row >= 0; row--) {
            solution[row] = transformedRightHandSide[row] - transformedUpper[row] * solution[row + 1];
        }
        for (double value : solution) {
            if (!Double.isFinite(value) || value <= 0.0) {
                throw new IllegalArgumentException("V3 sequential material preconditioner generated a nonpositive flow");
            }
        }
        return solution;
    }

    static double[][] flows(V3DryMeshState state, boolean liquid) {
        double[][] result = new double[state.nodeCount()][state.componentCount()];
        for (int node = 0; node < result.length; node++) {
            for (int component = 0; component < result[node].length; component++) {
                result[node][component] = liquid ? state.liquidFlow(node, component) : state.vaporFlow(node, component);
            }
        }
        return result;
    }

    private static double[] publicComposition(V3ActiveComponentBasis active, double[] componentFlows) {
        double total = 0.0;
        for (double flow : componentFlows) total += flow;
        if (!Double.isFinite(total) || total <= 0.0) {
            throw new IllegalArgumentException("V3 sequential material preconditioner has no positive phase composition");
        }
        double[] composition = new double[active.publicBasis().componentCount()];
        for (int component = 0; component < componentFlows.length; component++) {
            double flow = componentFlows[component];
            if (!Double.isFinite(flow) || flow < 0.0) {
                throw new IllegalArgumentException("V3 sequential material preconditioner generated an invalid component flow");
            }
            composition[active.publicIndex(component)] = flow == 0.0 ? 0.0 : flow / total;
        }
        return composition;
    }

    static double[] temperatures(V3DryMeshState state) {
        double[] values = new double[state.nodeCount()];
        for (int node = 0; node < values.length; node++) values[node] = state.temperatureKelvin(node);
        return values;
    }

    /** The candidate's free-water profile, so a transform that rewrites flows or temperatures can carry it. */
    static double[] freeWaterFlows(V3DryMeshState state) {
        double[] values = new double[state.nodeCount()];
        for (int node = 0; node < values.length; node++) values[node] = state.freeWaterFlow(node);
        return values;
    }

    /** The same candidate with a different free-water profile; nothing else moves. */
    static V3DryMeshState withFreeWater(
            V3DryMeshState state, V3ColumnTopology topology, double[] freeWaterFlowsMolPerSecond) {
        return new V3DryMeshState(topology, state.componentCount(), flows(state, true), flows(state, false),
                temperatures(state), freeWaterFlowsMolPerSecond);
    }

    private static double[] temperatures(V3ColumnProblem problem, int nodes) {
        double condenserTemperature = specification(problem, V3ColumnSpecification.CondenserOutletTemperature.class).kelvin();
        double[] temperatures = new double[nodes];
        for (int node = 0; node < nodes; node++) {
            temperatures[node] = condenserTemperature + (problem.input().feedTemperatureKelvin() - condenserTemperature)
                    * node / (nodes - 1.0);
        }
        return temperatures;
    }

    private static double organicRefluxFraction(V3ColumnProblem problem) {
        return V3Reflux.of(problem.input()).returnedFraction();
    }

    private static double boundedRatio(double value) {
        if (!Double.isFinite(value) || value <= 0.0) {
            throw new IllegalArgumentException("V3 sequential material preconditioner generated an invalid phase ratio");
        }
        return Math.clamp(value, MINIMUM_PHASE_RATIO, MAXIMUM_PHASE_RATIO);
    }

    private static void requirePivot(double value) {
        if (!Double.isFinite(value) || Math.abs(value) <= 1.0e-14) {
            throw new IllegalArgumentException("V3 sequential material preconditioner found a singular material system");
        }
    }

    private static <T extends V3ColumnSpecification> T specification(V3ColumnProblem problem, Class<T> type) {
        return problem.input().specifications().stream().filter(type::isInstance).map(type::cast).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("V3 initializer problem is missing " + type.getSimpleName()));
    }

    record Seed(V3DryMeshState state, Evidence evidence) {
        Seed {
            state = Objects.requireNonNull(state, "state");
            evidence = Objects.requireNonNull(evidence, "evidence");
        }
    }

    private record EnergyProperties(double[] liquid, double[] vapor) {
        private EnergyProperties {
            liquid = liquid.clone();
            vapor = vapor.clone();
        }

        @Override public double[] liquid() { return liquid.clone(); }
        @Override public double[] vapor() { return vapor.clone(); }
    }

    private record TrafficTotals(double[] liquidTotals, double[] vaporTotals, double trayPredictedReboilerVapor) {
        private TrafficTotals {
            liquidTotals = liquidTotals.clone();
            vaporTotals = vaporTotals.clone();
        }

        @Override public double[] liquidTotals() { return liquidTotals.clone(); }
        @Override public double[] vaporTotals() { return vaporTotals.clone(); }
    }

    private record ColdTrafficCandidate(
            double[][] liquidFlows,
            double[][] vaporFlows,
            double sumRatesMismatch,
            double liquidProductFraction,
            double vaporProductFraction) {
        private ColdTrafficCandidate {
            liquidFlows = copy(liquidFlows);
            vaporFlows = copy(vaporFlows);
            if (!Double.isFinite(sumRatesMismatch) || sumRatesMismatch < 0.0) {
                throw new IllegalArgumentException("V3 cold traffic mismatch is invalid");
            }
            if (!Double.isFinite(liquidProductFraction) || !Double.isFinite(vaporProductFraction)
                    || liquidProductFraction < 0.0 || vaporProductFraction < 0.0
                    || !(liquidProductFraction + vaporProductFraction > 0.0)
                    || liquidProductFraction + vaporProductFraction >= 1.0) {
                throw new IllegalArgumentException("V3 cold traffic product fractions are invalid");
            }
        }

        @Override public double[][] liquidFlows() { return copy(liquidFlows); }
        @Override public double[][] vaporFlows() { return copy(vaporFlows); }

        private static double[][] copy(double[][] values) {
            double[][] copy = new double[values.length][];
            for (int row = 0; row < values.length; row++) copy[row] = values[row].clone();
            return copy;
        }
    }

    enum Mode {
        MATERIAL_CLOSED,
        SEQUENTIAL_MATERIAL_VLE
    }

    record Evidence(String feedPhase, double feedVaporFraction, String trafficPolicy) {
        Evidence {
            if (feedPhase == null || feedPhase.isBlank() || !Double.isFinite(feedVaporFraction)
                    || feedVaporFraction < 0.0 || feedVaporFraction > 1.0 || trafficPolicy == null || trafficPolicy.isBlank()) {
                throw new IllegalArgumentException("V3 initializer evidence is invalid");
            }
        }
    }
}
