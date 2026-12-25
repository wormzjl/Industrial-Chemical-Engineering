package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace;
import java.util.Objects;

/** Extracts stage-local lower/diagonal/upper blocks from the whole-system finite-difference verification Jacobian. */
final class V3BlockJacobianAssembler {

    private V3BlockJacobianAssembler() {}

    /**
     * Assembles a production tri-block Jacobian without whole-column property re-evaluation per coordinate.
     *
     * <p>Component-material derivatives are exact in the log-flow coordinates. VLE and energy derivatives use a
     * one-sided local PR probe at the changed node, reusing its base local terms for every column. The full coloured
     * finite-difference assembler above remains the independent verification/fallback oracle.</p>
     *
     * <p>The assembly works out nothing the solve already holds: {@code evaluated} is the evaluation of {@code state},
     * whose residual scales the rows and whose stage properties give every node's base terms, and {@code layout} is the
     * solve's, with the index of every row and column.</p>
     *
     * <p>One decoded base state and one thermodynamic workspace serve every probe. Both are shared
     * rather than rebuilt per probe because a probe cannot observe the difference: it moves one coordinate, so
     * every other entry of its state decodes to the bits the base already holds, and the workspace it writes
     * through carries nothing between calls but a temperature-keyed cache of pure functions of that
     * temperature, which every evaluation either hits on the exact same bits or refills.</p>
     *
     * <p>A property model that can differentiate itself skips the probe entirely: one evaluation per node and
     * phase produces the whole node's block instead of two per unknown, which is the same derivative to the
     * last few digits and a small fraction of the property calls. The probe remains for every model that
     * cannot, and for any node whose analytic evaluation refuses the state — at a root coalescence, say, where
     * no derivative exists to return. Such a node is counted, never silently zeroed.</p>
     *
     * <p>The blocks are {@code scratch}'s, which the returned Jacobian holds until the attempt's next assembly.</p>
     */
    static V3BlockJacobian assembleLocal(
            V3ColumnProblem problem,
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            V3DryMeshState state,
            V3MeshResidualEvaluator.Evaluated evaluated,
            V3StageBlockLayout layout,
            V3FiniteDifferenceJacobian.V3ThermoWorkspaceFactory workspaceFactory,
            V3FiniteDifferenceJacobian.DifferenceScale differenceScale,
            V3SolveControl control,
            V3SolveScratch scratch) {
        return assemble(problem, evaluator, coordinates, state, evaluated, layout, workspaceFactory, differenceScale,
                control, new AnalyticTally(), Objects.requireNonNull(scratch, "scratch"));
    }

    /** The same assembly from the state alone into fresh blocks, for the test tree. */
    static V3BlockJacobian assembleLocal(
            V3ColumnProblem problem,
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            V3DryMeshState state,
            V3FiniteDifferenceJacobian.V3ThermoWorkspaceFactory workspaceFactory,
            V3FiniteDifferenceJacobian.DifferenceScale differenceScale,
            V3SolveControl control) {
        return assembleLocal(problem, evaluator, coordinates, state, workspaceFactory, differenceScale, control,
                new AnalyticTally());
    }

    /**
     * The same, reporting how many nodes had to fall back from the analytic path to the probe.
     *
     * <p>Separate from the production entry point only so that a test can read the count: a fixture whose
     * blocks match the finite-difference oracle proves nothing about the analytic path if the analytic path
     * never ran.</p>
     */
    static V3BlockJacobian assembleLocal(
            V3ColumnProblem problem,
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            V3DryMeshState state,
            V3FiniteDifferenceJacobian.V3ThermoWorkspaceFactory workspaceFactory,
            V3FiniteDifferenceJacobian.DifferenceScale differenceScale,
            V3SolveControl control,
            AnalyticTally tally) {
        return assemble(problem, evaluator, coordinates, state,
                evaluator.evaluated(state, workspaceFactory.newWorkspace()), new V3StageBlockLayout(problem),
                workspaceFactory, differenceScale, control, tally, null);
    }

    private static V3BlockJacobian assemble(
            V3ColumnProblem problem,
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            V3DryMeshState state,
            V3MeshResidualEvaluator.Evaluated evaluated,
            V3StageBlockLayout layout,
            V3FiniteDifferenceJacobian.V3ThermoWorkspaceFactory workspaceFactory,
            V3FiniteDifferenceJacobian.DifferenceScale differenceScale,
            V3SolveControl control,
            AnalyticTally tally,
            V3SolveScratch scratch) {
        // A null scratch allocates fresh blocks, as the test entry points need.
        problem = Objects.requireNonNull(problem, "problem");
        evaluator = Objects.requireNonNull(evaluator, "evaluator");
        coordinates = Objects.requireNonNull(coordinates, "coordinates");
        state = Objects.requireNonNull(state, "state");
        workspaceFactory = Objects.requireNonNull(workspaceFactory, "workspaceFactory");
        differenceScale = Objects.requireNonNull(differenceScale, "differenceScale");
        control = Objects.requireNonNull(control, "control");
        V3MeshResidual baseResidual = evaluated.residual();
        V3ThermoWorkspace workspace = workspaceFactory.newWorkspace();
        if (coordinates.coordinateCount() != baseResidual.size()) {
            throw new IllegalArgumentException("V3 local block Jacobian requires a square residual/coordinate map");
        }
        double[][][] lower = scratch == null ? V3SolveScratch.emptyBlocks(layout, -1) : scratch.blocks(layout, -1);
        double[][][] diagonal = scratch == null ? V3SolveScratch.emptyBlocks(layout, 0) : scratch.blocks(layout, 0);
        double[][][] upper = scratch == null ? V3SolveScratch.emptyBlocks(layout, 1) : scratch.blocks(layout, 1);
        double refluxFraction = evaluator.organicRefluxFraction();
        assembleExactMaterialRows(problem, state, baseResidual, refluxFraction, layout, lower, diagonal, upper);
        assembleExactFreeWaterCouplings(problem, state, baseResidual, layout, lower, diagonal, upper);
        assembleExactEnteringVapor(evaluator, evaluated, layout, lower, diagonal, upper);

        V3MeshResidualEvaluator.LocalNodeTerms[] baseTerms = new V3MeshResidualEvaluator.LocalNodeTerms[layout.nodeCount()];
        for (int node = 0; node < baseTerms.length; node++) {
            control.checkpoint();
            baseTerms[node] = evaluator.localTerms(evaluated.properties(), node);
        }
        ProbeBase probeBase = null;
        for (int node = 0; node < layout.nodeCount(); node++) {
            control.checkpoint();
            V3MeshResidualEvaluator.LocalNodeDerivatives analytic =
                    analyticDerivativesOrNull(evaluator, state, node, workspace, tally);
            if (analytic == null && probeBase == null) probeBase = ProbeBase.of(coordinates, state);
            for (int column = layout.start(node); column < layout.start(node) + layout.size(node); column++) {
                control.checkpoint();
                V3DegreeOfFreedomLedger.UnknownId unknown = coordinates.unknowns().get(column).id();
                LocalColumn local = analytic != null
                        ? new AnalyticColumn(analytic, unknown.family(), unknown.component())
                        : localProbe(evaluator, coordinates, probeBase, column,
                                unknown.node(), workspace, baseTerms[node], differenceScale, control);
                assembleLocalThermodynamicColumn(problem, state, unknown, baseResidual, refluxFraction, layout,
                        lower, diagonal, upper, node, column, baseTerms[node], local);
            }
        }
        return V3BlockJacobian.fromOwnedBlocks(layout, lower, diagonal, upper, 0.0);
    }

    /**
     * One node's analytic local derivatives, or {@code null} when this assembly has to probe that node.
     *
     * <p>Two things can send a node back to the probe: a property model that does not differentiate itself at
     * all, which is not a fallback and is not counted, and a model that does but refuses this particular
     * state, which is. The refusal is the honest one — a derivative that does not exist, at a root the
     * equation of state cannot separate — and the probe answers it the way it answers every other
     * inadmissible perturbation, by differencing what it can reach.</p>
     */
    private static V3MeshResidualEvaluator.LocalNodeDerivatives analyticDerivativesOrNull(
            V3MeshResidualEvaluator evaluator,
            V3DryMeshState state,
            int node,
            V3ThermoWorkspace workspace,
            AnalyticTally tally) {
        if (!evaluator.providesLocalDerivatives()) return null;
        try {
            V3MeshResidualEvaluator.LocalNodeDerivatives derivatives =
                    evaluator.localDerivatives(state, node, workspace);
            tally.analyticNodes++;
            return derivatives;
        } catch (IllegalArgumentException | V3ThermoException unavailable) {
            tally.fallbackNodes++;
            return null;
        }
    }

    /**
     * The exact derivatives of every row with respect to a free-water column of the tray above.
     *
     * <p>A free-water unknown {@code F_m} enters the rows of tray {@code m + 1} only through that tray's
     * water vapour {@code W_(m+1) = S_(m+1) + F_m}: it dilutes the hydrocarbon vapour in the equilibrium
     * rows, it is the whole content of the saturation row, and it carries {@code h_v} out of tray
     * {@code m + 1} and into tray {@code m}. None of those is a node-{@code (m+1)} coordinate, so the local
     * thermodynamic probe — which perturbs a node's own columns — cannot see them; they are written here in
     * closed form instead. Every one lands in the diagonal or the immediate lower block, which is why a wet
     * tray does not widen the band. The uncoloured finite-difference assembler above remains the oracle.</p>
     *
     * <p>A carry-over tray one has nothing here: its free water leaves for the drum, which has no energy row and
     * whose rows read only the authored steam total, so {@code F_1} reaches tray one's own rows alone, through
     * {@code W_1 = S - F_1}. That is a node-local dependence, and the local probe or the analytic derivative
     * writes it into the diagonal block like any other of the node's columns.</p>
     */
    private static void assembleExactFreeWaterCouplings(
            V3ColumnProblem problem,
            V3DryMeshState state,
            V3MeshResidual baseResidual,
            V3StageBlockLayout layout,
            double[][][] lower,
            double[][][] diagonal,
            double[][][] upper) {
        if (!problem.hasWetTrays()) return;
        for (int source = 1; source <= problem.topology().trayCount(); source++) {
            if (!problem.hasFreeWaterUnknown(source) || !problem.freeWaterFalls(source)) continue;
            int column = layout.freeWaterColumn(source);
            if (column < 0) continue;
            int node = source + 1;
            if (node > problem.topology().reboilerNode()) continue;
            // d(F)/d(log-flow coordinate) = F.
            double free = state.freeWaterFlow(source);
            double water = problem.waterVaporFlow(state, node);
            double hydrocarbon = V3WetTraySet.hydrocarbonVaporTotal(state, node);
            // The steam's marginal enthalpy: its own, plus the shift of its virial residual as F_m raises its
            // partial pressure.
            double vaporEnthalpy = com.wormzjl.icheme.science.column.v3.thermo.V3WaterProperties
                    .steamEnthalpyRateByWater(state.temperatureKelvin(node), problem.nodePressurePascal(node),
                            water, hydrocarbon);
            if (!(water > 0.0) || !Double.isFinite(hydrocarbon) || !Double.isFinite(vaporEnthalpy)) {
                throw new IllegalArgumentException("V3 local block free-water coupling has no physical water state");
            }
            for (int component = 0; component < problem.activeComponentBasis().componentCount(); component++) {
                int row = layout.equilibriumRow(node, component);
                if (row < 0) continue;
                addGlobal(layout, lower, diagonal, upper, row, column,
                        -free / (hydrocarbon + water) / baseResidual.scale(row));
            }
            int saturation = layout.saturationRow(node);
            if (saturation >= 0) {
                addGlobal(layout, lower, diagonal, upper, saturation, column,
                        free * (1.0 / water - 1.0 / (hydrocarbon + water)) / baseResidual.scale(saturation));
            }
            // W_(m+1) leaves tray m+1 in its vapour outlet and enters tray m as the vapour from below.
            addFreeWaterEnergyCoupling(baseResidual, layout, lower, diagonal, upper,
                    node, column, -free * vaporEnthalpy);
            addFreeWaterEnergyCoupling(baseResidual, layout, lower, diagonal, upper,
                    source, column, free * vaporEnthalpy);
        }
    }

    /** A row with a vapour efficiency reads the vapour of the node below, which the node's own probes do not move. */
    private static void assembleExactEnteringVapor(
            V3MeshResidualEvaluator evaluator,
            V3MeshResidualEvaluator.Evaluated evaluated,
            V3StageBlockLayout layout,
            double[][][] lower,
            double[][][] diagonal,
            double[][][] upper) {
        for (int node = 1; node + 1 < layout.nodeCount(); node++) {
            double[][] derivatives = evaluator.equilibriumByVaporBelow(evaluated.properties(), node);
            if (derivatives == null) continue;
            for (int component = 0; component < derivatives.length; component++) {
                int row = layout.equilibriumRow(node, component);
                if (row < 0 || derivatives[component] == null) continue;
                for (int j = 0; j < derivatives.length; j++) {
                    int column = layout.vaporColumn(node + 1, j);
                    if (column >= 0) addGlobal(layout, lower, diagonal, upper, row, column, derivatives[component][j] / evaluated.residual().scale(row));
                }
            }
        }
    }

    private static void addFreeWaterEnergyCoupling(
            V3MeshResidual residual,
            V3StageBlockLayout layout,
            double[][][] lower,
            double[][][] diagonal,
            double[][][] upper,
            int energyNode,
            int column,
            double physicalDerivative) {
        int row = layout.energyRow(energyNode);
        if (row < 0) throw new IllegalArgumentException("V3 local block Jacobian is missing a wet energy row");
        addGlobal(layout, lower, diagonal, upper, row, column, physicalDerivative / residual.scale(row));
    }

    private static void assembleExactMaterialRows(
            V3ColumnProblem problem,
            V3DryMeshState state,
            V3MeshResidual baseResidual,
            double refluxFraction,
            V3StageBlockLayout layout,
            double[][][] lower,
            double[][][] diagonal,
            double[][][] upper) {
        V3ColumnTopology topology = problem.topology();
        for (int row = 0; row < baseResidual.size(); row++) {
            V3DegreeOfFreedomLedger.EquationId equation = baseResidual.equation(row);
            if (equation.family() != V3DegreeOfFreedomLedger.EquationFamily.COMPONENT_MATERIAL_BALANCE) continue;
            int node = equation.node();
            int component = equation.component();
            if (node > 1 && problem.nodeSideDrawMolPerSecond(node - 1) > 0.0) {
                double withdrawal = problem.liquidWithdrawalFraction(state, node - 1);
                double total = V3SideDrawSpec.liquidTotal(state, node - 1);
                for (int k = 0; k < state.componentCount(); k++) {
                    addLiquidFlowDerivative(state, baseResidual, layout, lower, diagonal, upper, row, node - 1, k,
                            withdrawal * state.liquidFlow(node - 1, component) / total);
                }
            }
            if (node == topology.condenserNode()) {
                addVaporFlowDerivative(state, baseResidual, layout, lower, diagonal, upper, row, 1, component, 1.0);
                addVaporFlowDerivative(state, baseResidual, layout, lower, diagonal, upper, row, node, component, -1.0);
                if (problem.condenserComponentPhases().hasLiquid(topology, node, component)) {
                    addLiquidFlowDerivative(state, baseResidual, layout, lower, diagonal, upper, row, node, component, -1.0);
                }
                continue;
            }
            if (node > 1) {
                addLiquidFlowDerivative(state, baseResidual, layout, lower, diagonal, upper, row, node - 1, component,
                        1.0 - problem.liquidWithdrawalFraction(state, node - 1));
            } else if (problem.condenserComponentPhases().hasLiquid(topology, 0, component)) {
                addLiquidFlowDerivative(state, baseResidual, layout, lower, diagonal, upper, row, 0, component, refluxFraction);
            }
            if (node <= topology.trayCount()) {
                addVaporFlowDerivative(state, baseResidual, layout, lower, diagonal, upper, row, node + 1, component, 1.0);
            }
            addLiquidFlowDerivative(state, baseResidual, layout, lower, diagonal, upper, row, node, component, -1.0);
            addVaporFlowDerivative(state, baseResidual, layout, lower, diagonal, upper, row, node, component, -1.0);
        }
    }

    private static void addLiquidFlowDerivative(
            V3DryMeshState state,
            V3MeshResidual residual,
            V3StageBlockLayout layout,
            double[][][] lower,
            double[][][] diagonal,
            double[][][] upper,
            int row,
            int node,
            int component,
            double coefficient) {
        int column = layout.liquidColumn(node, component);
        if (column < 0) return;
        addGlobal(layout, lower, diagonal, upper, row, column,
                coefficient * state.liquidFlow(node, component) / residual.scale(row));
    }

    private static void addVaporFlowDerivative(
            V3DryMeshState state,
            V3MeshResidual residual,
            V3StageBlockLayout layout,
            double[][][] lower,
            double[][][] diagonal,
            double[][][] upper,
            int row,
            int node,
            int component,
            double coefficient) {
        int column = layout.vaporColumn(node, component);
        if (column < 0) return;
        addGlobal(layout, lower, diagonal, upper, row, column,
                coefficient * state.vaporFlow(node, component) / residual.scale(row));
    }

    /**
     * The point every probe of this assembly moves, its coordinates and their decode, worked out at the first node
     * that has to be probed: an assembly whose every node is analytic reads neither.
     *
     * <p>Each probe needs the state that differs from {@code decoded} in a single entry, so decoding the base once
     * replaces one whole-column decode per probe with a single-entry one. A null {@code decoded} is the honest answer
     * for a base vector that has no decoded state at all: those assemblies keep decoding each candidate in full, so
     * a probe that would have been admissible on its own still is.</p>
     */
    private record ProbeBase(double[] coordinates, V3DryMeshState decoded) {
        static ProbeBase of(V3DryMeshCoordinateMap map, V3DryMeshState state) {
            double[] coordinates = map.encode(state);
            V3DryMeshState decoded;
            try {
                decoded = map.decode(coordinates);
            } catch (IllegalArgumentException undecodable) {
                decoded = null;
            }
            return new ProbeBase(coordinates, decoded);
        }
    }

    private static LocalProbe localProbe(
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            ProbeBase probeBase,
            int column,
            int node,
            V3ThermoWorkspace workspace,
            V3MeshResidualEvaluator.LocalNodeTerms base,
            V3FiniteDifferenceJacobian.DifferenceScale differenceScale,
            V3SolveControl control) {
        double step = V3FiniteDifferenceJacobian.step(
                probeBase.coordinates()[column], coordinates.unknowns().get(column).id().family(), differenceScale);
        V3MeshResidualEvaluator.LocalNodeTerms higher = localTermsOrNull(
                evaluator, coordinates, probeBase, column, node, step, workspace, control);
        V3MeshResidualEvaluator.LocalNodeTerms lower = localTermsOrNull(
                evaluator, coordinates, probeBase, column, node, -step, workspace, control);
        if (higher == null && lower == null) {
            throw new IllegalArgumentException("V3 local block Jacobian has no admissible thermodynamic probe");
        }
        return new LocalProbe(base, higher, lower, step);
    }

    private static V3MeshResidualEvaluator.LocalNodeTerms localTermsOrNull(
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            ProbeBase probeBase,
            int column,
            int node,
            double signedStep,
            V3ThermoWorkspace workspace,
            V3SolveControl control) {
        try {
            control.checkpoint();
            return evaluator.localTerms(perturbedState(coordinates, probeBase, column, signedStep),
                    node, workspace);
        } catch (IllegalArgumentException | V3ThermoException unavailable) {
            return null;
        }
    }

    private static V3DryMeshState perturbedState(
            V3DryMeshCoordinateMap coordinates,
            ProbeBase probeBase,
            int column,
            double signedStep) {
        if (probeBase.decoded() != null) {
            return coordinates.decodePerturbed(probeBase.decoded(), probeBase.coordinates(), column, signedStep);
        }
        double[] candidate = probeBase.coordinates().clone();
        candidate[column] += signedStep;
        return coordinates.decode(candidate);
    }

    private static void assembleLocalThermodynamicColumn(
            V3ColumnProblem problem,
            V3DryMeshState state,
            V3DegreeOfFreedomLedger.UnknownId unknown,
            V3MeshResidual baseResidual,
            double refluxFraction,
            V3StageBlockLayout layout,
            double[][][] lower,
            double[][][] diagonal,
            double[][][] upper,
            int node,
            int column,
            V3MeshResidualEvaluator.LocalNodeTerms base,
            LocalColumn probe) {
        for (int component = 0; component < problem.activeComponentBasis().componentCount(); component++) {
            int row = layout.equilibriumRow(node, component);
            if (row < 0) continue;
            double derivative = probe.equilibriumDerivative(component);
            if (!Double.isFinite(derivative)) {
                throw new IllegalArgumentException("V3 local block VLE derivative is not finite");
            }
            addGlobal(layout, lower, diagonal, upper, row, column, derivative / baseResidual.scale(row));
        }
        int saturationRow = layout.saturationRow(node);
        if (saturationRow >= 0) {
            double derivative = probe.waterSaturationDerivative();
            if (!Double.isFinite(derivative)) {
                throw new IllegalArgumentException("V3 local block water-saturation derivative is not finite");
            }
            addGlobal(layout, lower, diagonal, upper, saturationRow, column,
                    derivative / baseResidual.scale(saturationRow));
        }
        double liquidDerivative = probe.liquidEnergyDerivative();
        double vaporDerivative = probe.vaporEnergyDerivative();
        double freeWaterDerivative = probe.freeWaterEnergyDerivative();
        if (!Double.isFinite(liquidDerivative) || !Double.isFinite(vaporDerivative)
                || !Double.isFinite(freeWaterDerivative)) {
            throw new IllegalArgumentException("V3 local block energy derivative is not finite");
        }
        addEnergyDerivative(problem, baseResidual, layout, lower, diagonal, upper,
                node, column, node, -(liquidDerivative + vaporDerivative + freeWaterDerivative));
        if (node + 1 <= problem.topology().reboilerNode()) {
            // The immiscible aqueous liquid is not withdrawn by a side draw, so it falls with coefficient one;
            // a carry-over tray one's goes to the drum instead, which has no energy row.
            addEnergyDerivative(problem, baseResidual, layout, lower, diagonal, upper,
                    node + 1, column, node, problem.freeWaterFalls(node) ? freeWaterDerivative : 0.0);
        }
        if (node + 1 <= problem.topology().reboilerNode()) {
            double liquidInCoefficient = node == problem.topology().condenserNode()
                    ? refluxFraction : 1.0 - problem.liquidWithdrawalFraction(state, node);
            double splitDerivative = problem.nodeSideDrawMolPerSecond(node) > 0.0
                    && unknown.family() == V3DegreeOfFreedomLedger.UnknownFamily.LIQUID_COMPONENT_FLOW
                    ? problem.liquidWithdrawalFraction(state, node) * state.liquidFlow(node, unknown.component())
                            / V3SideDrawSpec.liquidTotal(state, node) * base.liquidPhaseEnergy() : 0.0;
            addEnergyDerivative(problem, baseResidual, layout, lower, diagonal, upper,
                    node + 1, column, node, liquidInCoefficient * liquidDerivative + splitDerivative);
        }
        if (node >= 2) {
            addEnergyDerivative(problem, baseResidual, layout, lower, diagonal, upper,
                    node - 1, column, node, vaporDerivative);
        }
    }

    private static void addEnergyDerivative(
            V3ColumnProblem problem,
            V3MeshResidual baseResidual,
            V3StageBlockLayout layout,
            double[][][] lower,
            double[][][] diagonal,
            double[][][] upper,
            int energyNode,
            int column,
            int columnNode,
            double physicalDerivative) {
        if (energyNode < 1 || energyNode > problem.topology().reboilerNode()) return;
        int row = layout.energyRow(energyNode);
        if (row < 0) throw new IllegalArgumentException("V3 local block Jacobian is missing an energy row");
        if (Math.abs(energyNode - columnNode) > 1) {
            throw new IllegalArgumentException("V3 local block Jacobian has an invalid energy coupling");
        }
        addGlobal(layout, lower, diagonal, upper, row, column, physicalDerivative / baseResidual.scale(row));
    }

    private static void addGlobal(
            V3StageBlockLayout layout,
            double[][][] lower,
            double[][][] diagonal,
            double[][][] upper,
            int row,
            int column,
            double value) {
        if (!Double.isFinite(value)) throw new IllegalArgumentException("V3 local block Jacobian entry is not finite");
        int rowNode = layout.node(row);
        int columnNode = layout.node(column);
        int rowLocal = row - layout.start(rowNode);
        int columnLocal = column - layout.start(columnNode);
        if (rowNode == columnNode) diagonal[rowNode][rowLocal][columnLocal] += value;
        else if (columnNode == rowNode - 1) lower[rowNode][rowLocal][columnLocal] += value;
        else if (columnNode == rowNode + 1) upper[rowNode][rowLocal][columnLocal] += value;
        else throw new IllegalArgumentException("V3 local block Jacobian has an off-band coupling");
    }

    /** Mutable count of how one local assembly obtained its thermodynamic derivatives, node by node. */
    static final class AnalyticTally {
        private int analyticNodes;
        private int fallbackNodes;

        int analyticNodes() { return analyticNodes; }
        int fallbackNodes() { return fallbackNodes; }
    }

    /**
     * The response of one node's thermodynamic terms to one of that node's coordinates.
     *
     * <p>Two implementations answer this: a finite difference of the terms themselves, and the analytic
     * derivative of the same rows. The assembler cannot tell them apart, which is the point — the arithmetic
     * that turns these five numbers into a column of the band is written once and does not know where they
     * came from.</p>
     */
    private interface LocalColumn {
        double equilibriumDerivative(int component);
        double liquidEnergyDerivative();
        double vaporEnergyDerivative();
        double freeWaterEnergyDerivative();
        double waterSaturationDerivative();
    }

    private record LocalProbe(
            V3MeshResidualEvaluator.LocalNodeTerms base,
            V3MeshResidualEvaluator.LocalNodeTerms higher,
            V3MeshResidualEvaluator.LocalNodeTerms lower,
            double step) implements LocalColumn {
        private LocalProbe {
            Objects.requireNonNull(base, "base");
            if (higher == null && lower == null) {
                throw new IllegalArgumentException("V3 local block probe has no admissible state");
            }
            if (!Double.isFinite(step) || step <= 0.0) {
                throw new IllegalArgumentException("V3 local block probe step is invalid");
            }
        }

        @Override
        public double equilibriumDerivative(int component) {
            return derivative(base.equilibriumResidual(component),
                    higher == null ? Double.NaN : higher.equilibriumResidual(component),
                    lower == null ? Double.NaN : lower.equilibriumResidual(component));
        }

        @Override
        public double liquidEnergyDerivative() {
            return derivative(base.liquidPhaseEnergy(),
                    higher == null ? Double.NaN : higher.liquidPhaseEnergy(),
                    lower == null ? Double.NaN : lower.liquidPhaseEnergy());
        }

        @Override
        public double vaporEnergyDerivative() {
            return derivative(base.vaporPhaseEnergy(),
                    higher == null ? Double.NaN : higher.vaporPhaseEnergy(),
                    lower == null ? Double.NaN : lower.vaporPhaseEnergy());
        }

        @Override
        public double freeWaterEnergyDerivative() {
            return derivative(base.freeWaterPhaseEnergy(),
                    higher == null ? Double.NaN : higher.freeWaterPhaseEnergy(),
                    lower == null ? Double.NaN : lower.freeWaterPhaseEnergy());
        }

        @Override
        public double waterSaturationDerivative() {
            return derivative(base.waterSaturationResidual(),
                    higher == null ? Double.NaN : higher.waterSaturationResidual(),
                    lower == null ? Double.NaN : lower.waterSaturationResidual());
        }

        private double derivative(double base, double higherValue, double lowerValue) {
            if (Double.isFinite(higherValue) && Double.isFinite(lowerValue)) {
                return (higherValue - lowerValue) / (2.0 * step);
            }
            return Double.isFinite(higherValue)
                    ? (higherValue - base) / step
                    : (base - lowerValue) / step;
        }
    }

    /** One column's view of a node's analytic derivatives: the unknown's family selects, its component indexes. */
    private record AnalyticColumn(
            V3MeshResidualEvaluator.LocalNodeDerivatives node,
            V3DegreeOfFreedomLedger.UnknownFamily family,
            int component) implements LocalColumn {
        @Override
        public double equilibriumDerivative(int row) {
            return node.equilibriumDerivative(family, component, row);
        }

        @Override public double liquidEnergyDerivative() { return node.liquidEnergyDerivative(family, component); }
        @Override public double vaporEnergyDerivative() { return node.vaporEnergyDerivative(family, component); }
        @Override public double freeWaterEnergyDerivative() { return node.freeWaterEnergyDerivative(family); }
        @Override public double waterSaturationDerivative() { return node.waterSaturationDerivative(family, component); }
    }
}
