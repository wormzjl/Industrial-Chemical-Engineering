package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Whole-system finite-difference Jacobian with one-sided PR-domain handling for future block-Jacobian verification. */
final class V3FiniteDifferenceJacobian {
    private static final int STAGE_COLORED_MINIMUM_COORDINATES = 96;

    private V3FiniteDifferenceJacobian() {}

    /**
     * Builds the compact Jacobian around a residual the caller has already evaluated for this exact state.
     * A Newton iteration always has that residual available, so avoiding the duplicate base evaluation saves one
     * complete PR property pass per Jacobian without changing any probe or derivative value.
     *
     * <p>Production storage: stage-local row windows, retaining unexpected off-stage entries without thresholding.
     * {@code layout} is the solve's, whose column groups and coupled windows every Jacobian of the solve reads.</p>
     */
    static Jacobian evaluateCompact(
            V3MeshResidualEvaluator evaluator, V3DryMeshCoordinateMap coordinates, V3DryMeshState state,
            V3MeshResidual baseResidual, V3StageBlockLayout layout, V3ThermoWorkspaceFactory workspaceFactory,
            DifferenceScale differenceScale, V3SolveControl control) {
        return evaluate(evaluator, coordinates, state, baseResidual, layout, workspaceFactory, differenceScale, control, true, false);
    }

    /**
     * The same evaluation from the state alone, for the test tree: {@code compact = false} keeps the dense matrix and
     * {@code stageColored = true} forces the stage-colored path below its size threshold.
     */
    static Jacobian evaluate(
            V3MeshResidualEvaluator evaluator, V3DryMeshCoordinateMap coordinates, V3DryMeshState state,
            V3ThermoWorkspaceFactory workspaceFactory, DifferenceScale differenceScale, V3SolveControl control,
            boolean compact, boolean stageColored) {
        return evaluate(evaluator, coordinates, state, evaluator.evaluate(state, workspaceFactory.newWorkspace()),
                new V3StageBlockLayout(coordinates.problem()), workspaceFactory, differenceScale, control, compact, stageColored);
    }

    private static Jacobian evaluate(
            V3MeshResidualEvaluator evaluator, V3DryMeshCoordinateMap coordinates, V3DryMeshState state,
            V3MeshResidual baseResidual, V3StageBlockLayout layout, V3ThermoWorkspaceFactory workspaceFactory,
            DifferenceScale differenceScale, V3SolveControl control, boolean compact, boolean stageColored) {
        evaluator = Objects.requireNonNull(evaluator, "evaluator");
        coordinates = Objects.requireNonNull(coordinates, "coordinates");
        state = Objects.requireNonNull(state, "state");
        baseResidual = Objects.requireNonNull(baseResidual, "baseResidual");
        layout = Objects.requireNonNull(layout, "layout");
        workspaceFactory = Objects.requireNonNull(workspaceFactory, "workspaceFactory");
        differenceScale = Objects.requireNonNull(differenceScale, "differenceScale");
        control = Objects.requireNonNull(control, "control");
        control.checkpoint();
        double[] base = coordinates.encode(state);
        int rows = baseResidual.size();
        if (rows != base.length) throw new IllegalArgumentException("V3 MESH Jacobian requires a square residual/coordinate map");
        if (stageColored || base.length >= STAGE_COLORED_MINIMUM_COORDINATES) {
            return stageColoredJacobian(evaluator, coordinates, base, baseResidual, layout, workspaceFactory, differenceScale, control, compact);
        }
        return centralJacobian(evaluator, coordinates, base, baseResidual, layout, workspaceFactory, differenceScale, control, compact);
    }

    private static Jacobian centralJacobian(
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            double[] base,
            V3MeshResidual baseResidual,
            V3StageBlockLayout layout,
            V3ThermoWorkspaceFactory workspaceFactory,
            DifferenceScale differenceScale,
            V3SolveControl control, boolean compact) {
        MatrixValues values = new MatrixValues(layout, coordinates.coordinateCount(), compact);
        double[] frozenScales = baseResidual.scales();
        V3MeshResidualEvaluator.Reference reference = reference(evaluator, coordinates, base, workspaceFactory);
        for (int column = 0; column < base.length; column++) {
            control.checkpoint();
            populateCentralColumn(evaluator, coordinates, base, reference, baseResidual, frozenScales, workspaceFactory,
                    differenceScale, control, values, column);
        }
        return jacobian(baseResidual, coordinates, values);
    }

    /**
     * One plus/minus evaluation for each group of the layout's distance-three stage coloring
     * ({@link V3StageBlockLayout#columnGroups}); a column's entries stand in the rows of its own and the adjacent stages.
     */
    private static Jacobian stageColoredJacobian(
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            double[] base,
            V3MeshResidual baseResidual,
            V3StageBlockLayout layout,
            V3ThermoWorkspaceFactory workspaceFactory,
            DifferenceScale differenceScale,
            V3SolveControl control, boolean compact) {
        MatrixValues values = new MatrixValues(layout, coordinates.coordinateCount(), compact);
        double[] frozenScales = baseResidual.scales();
        V3MeshResidualEvaluator.Reference reference = reference(evaluator, coordinates, base, workspaceFactory);
        // Both hold the base point between two groups: a probe's state keeps none of its coordinates.
        double[] higher = base.clone();
        double[] lower = base.clone();
        for (int[] group : layout.columnGroups()) {
            control.checkpoint();
            for (int column : group) {
                double step = step(base[column], coordinates.unknowns().get(column).id().family(), differenceScale);
                higher[column] += step;
                lower[column] -= step;
            }
            V3MeshResidual higherResidual = feasibleResidual(evaluator, coordinates, higher, group, reference, workspaceFactory, control);
            V3MeshResidual lowerResidual = feasibleResidual(evaluator, coordinates, lower, group, reference, workspaceFactory, control);
            for (int column : group) higher[column] = lower[column] = base[column];
            if (higherResidual == null && lowerResidual == null) {
                for (int column : group) {
                    populateCentralColumn(evaluator, coordinates, base, reference, baseResidual, frozenScales, workspaceFactory,
                            differenceScale, control, values, column);
                }
                continue;
            }
            requireSameOrdering(baseResidual, higherResidual, lowerResidual);
            for (int column : group) {
                int columnNode = layout.node(column);
                int rowEnd = layout.coupledEnd(columnNode);
                double step = step(base[column], coordinates.unknowns().get(column).id().family(), differenceScale);
                for (int row = layout.coupledStart(columnNode); row < rowEnd; row++) {
                    double value = higherResidual != null && lowerResidual != null
                            ? (frozen(higherResidual, row, frozenScales) - frozen(lowerResidual, row, frozenScales))
                                    / (2.0 * step)
                            : higherResidual != null
                                    ? (frozen(higherResidual, row, frozenScales)
                                    - frozen(baseResidual, row, frozenScales)) / step
                                    : (frozen(baseResidual, row, frozenScales)
                                    - frozen(lowerResidual, row, frozenScales)) / step;
                    requireFinite(value);
                    values.set(row, column, value);
                }
            }
        }
        return jacobian(baseResidual, coordinates, values);
    }

    private static void populateCentralColumn(
            V3MeshResidualEvaluator evaluator,
            V3DryMeshCoordinateMap coordinates,
            double[] base,
            V3MeshResidualEvaluator.Reference reference,
            V3MeshResidual baseResidual,
            double[] frozenScales,
            V3ThermoWorkspaceFactory workspaceFactory,
            DifferenceScale differenceScale,
            V3SolveControl control,
            MatrixValues values,
            int column) {
        double step = step(base[column], coordinates.unknowns().get(column).id().family(), differenceScale);
        double[] higher = base.clone();
        double[] lower = base.clone();
        higher[column] += step;
        lower[column] -= step;
        int[] moved = {column};
        V3MeshResidual higherResidual = feasibleResidual(evaluator, coordinates, higher, moved, reference, workspaceFactory, control);
        V3MeshResidual lowerResidual = feasibleResidual(evaluator, coordinates, lower, moved, reference, workspaceFactory, control);
        if (higherResidual == null && lowerResidual == null) {
            throw new V3ThermoException(V3ThermoException.Code.DOMAIN, null, "V3 MESH finite difference has no admissible perturbation");
        }
        requireSameOrdering(baseResidual, higherResidual, lowerResidual);
        for (int row = 0; row < baseResidual.size(); row++) {
            double value = higherResidual != null && lowerResidual != null
                    ? (frozen(higherResidual, row, frozenScales) - frozen(lowerResidual, row, frozenScales)) / (2.0 * step)
                    : higherResidual != null
                            ? (frozen(higherResidual, row, frozenScales) - frozen(baseResidual, row, frozenScales)) / step
                            : (frozen(baseResidual, row, frozenScales) - frozen(lowerResidual, row, frozenScales)) / step;
            requireFinite(value);
            values.set(row, column, value);
        }
    }

    private static void requireSameOrdering(
            V3MeshResidual baseResidual, V3MeshResidual higherResidual, V3MeshResidual lowerResidual) {
        if (higherResidual != null && !baseResidual.sameEquations(higherResidual)
                || lowerResidual != null && !baseResidual.sameEquations(lowerResidual)) {
            throw new IllegalStateException("V3 MESH residual ordering changed during finite differentiation");
        }
    }

    /**
     * Scales a probe row by the base state's scale rather than by its own.
     *
     * <p>This Jacobian differentiates {@code r(x) / s(x0)} with the row scale frozen at the base state, so a
     * row scale that is itself a function of the state cannot leak into it. Freezing keeps every row scaling a pure
     * left preconditioner of the same Newton system, keeps the exact log-flow material derivatives assembled
     * in {@link V3BlockJacobianAssembler} identical to this oracle, and drops only the {@code -r ds/dx / s}
     * term, which is zero at a solution and finite-difference noise away from one.</p>
     */
    private static double frozen(V3MeshResidual residual, int row, double[] frozenScales) {
        return residual.physicalValue(row) / frozenScales[row];
    }

    private static void requireFinite(double value) {
        if (!Double.isFinite(value)) throw new IllegalStateException("V3 MESH finite-difference Jacobian contains a non-finite entry");
    }

    private static Jacobian jacobian(
            V3MeshResidual baseResidual, V3DryMeshCoordinateMap coordinates, MatrixValues values) {
        List<V3DegreeOfFreedomLedger.EquationId> equations = new ArrayList<>(baseResidual.size());
        for (int row = 0; row < baseResidual.size(); row++) equations.add(baseResidual.equation(row));
        // Both finite-difference builders relinquish their fresh matrix here. No caller can retain it.
        return new Jacobian(equations, coordinates.unknowns().stream().map(V3DegreeOfFreedomLedger.Unknown::id).toList(), values);
    }

    /**
     * The base point's stage properties, which every probe shares but for the stages it moves (batch
     * 2026-12-22-slow-tests); null where the base point itself has none.
     */
    private static V3MeshResidualEvaluator.Reference reference(
            V3MeshResidualEvaluator evaluator, V3DryMeshCoordinateMap coordinates, double[] base,
            V3ThermoWorkspaceFactory workspaceFactory) {
        try {
            return evaluator.reference(coordinates.decode(base), workspaceFactory.newWorkspace());
        } catch (IllegalArgumentException | V3ThermoException ignored) {
            return null;
        }
    }

    /**
     * The residual at {@code candidate}, the base point with {@code moved} moved, or null where the probe is inadmissible.
     * It is decoded from the reference's state, the base point decoded, which decodes the moved entries alone.
     */
    private static V3MeshResidual feasibleResidual(
            V3MeshResidualEvaluator evaluator, V3DryMeshCoordinateMap coordinates, double[] candidate, int[] moved,
            V3MeshResidualEvaluator.Reference reference, V3ThermoWorkspaceFactory workspaceFactory, V3SolveControl control) {
        try {
            control.checkpoint();
            V3DryMeshState probe = reference == null ? coordinates.decode(candidate)
                    : coordinates.decodePerturbed(reference.state(), candidate, moved);
            return evaluator.evaluate(probe, workspaceFactory.newWorkspace(), reference);
        } catch (IllegalArgumentException | V3ThermoException ignored) {
            return null;
        }
    }

    static double step(
            double coordinate, V3DegreeOfFreedomLedger.UnknownFamily family, DifferenceScale differenceScale) {
        return family == V3DegreeOfFreedomLedger.UnknownFamily.TEMPERATURE
                ? Math.max(differenceScale.minimumTemperatureStepKelvin,
                        Math.abs(coordinate) * differenceScale.relativeTemperatureStep)
                : differenceScale.logFlowStep;
    }

    /** Bounded central-difference resolutions used only as distinct cold-start Newton recovery attempts. */
    enum DifferenceScale {
        FINE(1.0e-4, 1.0e-6, 1.0e-6),
        COARSE(1.0e-3, 1.0e-5, 1.0e-5);

        private final double minimumTemperatureStepKelvin;
        private final double relativeTemperatureStep;
        private final double logFlowStep;

        DifferenceScale(double minimumTemperatureStepKelvin, double relativeTemperatureStep, double logFlowStep) {
            this.minimumTemperatureStepKelvin = minimumTemperatureStepKelvin;
            this.relativeTemperatureStep = relativeTemperatureStep;
            this.logFlowStep = logFlowStep;
        }
    }

    interface V3ThermoWorkspaceFactory {
        com.wormzjl.icheme.science.column.v3.thermo.V3ThermoWorkspace newWorkspace();
    }

    static final class Jacobian {
        private final List<V3DegreeOfFreedomLedger.EquationId> equations;
        private final List<V3DegreeOfFreedomLedger.UnknownId> unknowns;
        private final MatrixValues values;

        Jacobian(List<V3DegreeOfFreedomLedger.EquationId> equations,
                List<V3DegreeOfFreedomLedger.UnknownId> unknowns, double[][] values) {
            this(equations, unknowns, new MatrixValues(values));
        }

        /** The enclosing builders alone may transfer a fresh matrix instead of copying it. */
        private Jacobian(List<V3DegreeOfFreedomLedger.EquationId> equations,
                List<V3DegreeOfFreedomLedger.UnknownId> unknowns, MatrixValues values) {
            this.equations = List.copyOf(equations);
            this.unknowns = List.copyOf(unknowns);
            this.values = Objects.requireNonNull(values, "values");
            if (this.equations.isEmpty() || this.equations.size() != this.unknowns.size() || values.size != this.equations.size()) {
                throw new IllegalArgumentException("V3 finite-difference Jacobian shape is invalid");
            }
            for (double[] row : values.rows) {
                for (double value : row) if (!Double.isFinite(value)) throw new IllegalArgumentException("V3 finite-difference Jacobian must be finite");
            }
        }

        List<V3DegreeOfFreedomLedger.EquationId> equations() { return equations; }
        List<V3DegreeOfFreedomLedger.UnknownId> unknowns() { return unknowns; }
        double[][] values() { return values.snapshot(); }

        /** Read-only scalar access for numerical kernels that must not allocate a dense defensive copy. */
        double value(int row, int column) { return values.get(row, column); }

        /** Entries outside this stored window are exactly positive zero, never discarded FD noise. */
        int firstStoredColumn(int row) { return values.starts[row]; }
        int storedColumnEnd(int row) { return values.starts[row] + values.rows[row].length; }
    }

    /** Mutable only while being assembled; the finished Jacobian exclusively owns it. */
    private static final class MatrixValues {
        private final int size;
        private final double[][] rows;
        private final int[] starts;

        private MatrixValues(double[][] input) {
            size = Objects.requireNonNull(input, "values").length;
            rows = new double[size][];
            starts = new int[size];
            for (int row = 0; row < size; row++) {
                rows[row] = Objects.requireNonNull(input[row], "row").clone();
                if (rows[row].length != size) throw new IllegalArgumentException("V3 finite-difference Jacobian is not square");
            }
        }

        private MatrixValues(V3StageBlockLayout layout, int size, boolean compact) {
            this.size = size;
            rows = new double[size][];
            starts = new int[size];
            if (!compact) {
                for (int row = 0; row < size; row++) rows[row] = new double[size];
                return;
            }
            for (int row = 0; row < size; row++) {
                int node = layout.node(row);
                starts[row] = layout.coupledStart(node);
                rows[row] = new double[layout.coupledEnd(node) - starts[row]];
            }
        }

        private void set(int row, int column, double value) {
            int offset = column - starts[row];
            if (offset >= 0 && offset < rows[row].length) {
                rows[row][offset] = value;
            } else if (Double.doubleToRawLongBits(value) != 0L) {
                // Central fallback can expose unexpected off-stage values. Keep even subthreshold values
                // and negative zero so the existing band guard, normal products and gradients see every bit.
                double[] expanded = new double[size];
                System.arraycopy(rows[row], 0, expanded, starts[row], rows[row].length);
                rows[row] = expanded;
                starts[row] = 0;
                expanded[column] = value;
            }
        }

        private double get(int row, int column) {
            if (column < 0 || column >= size) throw new ArrayIndexOutOfBoundsException(column);
            int offset = column - starts[row];
            return offset >= 0 && offset < rows[row].length ? rows[row][offset] : 0.0;
        }

        private double[][] snapshot() {
            double[][] result = new double[size][size];
            for (int row = 0; row < size; row++) {
                System.arraycopy(rows[row], 0, result[row], starts[row], rows[row].length);
            }
            return result;
        }
    }
}
