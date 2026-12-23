package com.wormzjl.icheme.science.column.v3;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Validates and exposes the ledger's contiguous per-node residual/unknown block layout, and where each semantic unknown
 * and row stands in it. One solve holds one layout, so every Jacobian of the solve reads these tables instead of looking
 * the same identities up again (batch 2026-12-23-codebase-optimization).
 */
final class V3StageBlockLayout {
    /** Stages of one colour stand this far apart: a residual row touches its own and the adjacent stages only. */
    private static final int STAGE_COLOR_COUNT = 3;

    private final int[] starts;
    private final int[] sizes;
    /** The node of each index, a row's and a column's alike. */
    private final int[] nodes;
    /** By node and component, -1 where the ledger holds no such column or row. */
    private final int[][] liquidColumns;
    private final int[][] vaporColumns;
    private final int[][] equilibriumRows;
    /** By node, -1 where the ledger holds no such column or row. */
    private final int[] freeWaterColumns;
    private final int[] saturationRows;
    private final int[] energyRows;
    private final int[][] columnGroups;

    V3StageBlockLayout(V3ColumnProblem problem) {
        problem = Objects.requireNonNull(problem, "problem");
        V3ColumnTopology topology = problem.topology();
        List<V3DegreeOfFreedomLedger.Unknown> unknowns = problem.degreeOfFreedomLedger().unknowns();
        // The equation ids only: the records with their references are built for the contract tests and diagnostics (P3).
        V3DegreeOfFreedomLedger.EquationId[] equations = problem.degreeOfFreedomLedger().equationIds();
        if (unknowns.size() != equations.length) throw new IllegalArgumentException("V3 MESH block layout requires square DOF");
        starts = new int[topology.nodeCount()];
        sizes = new int[topology.nodeCount()];
        int offset = 0;
        for (int node = 0; node < topology.nodeCount(); node++) {
            starts[node] = offset;
            int expected = topology.hasTemperatureUnknown(node) ? 1 : 0;
            // A wet tray adds exactly one unknown (its free water) and exactly one row (its saturation
            // equation), so the block stays square and the node-contiguous layout is unchanged.
            if (problem.hasFreeWaterUnknown(node)) expected++;
            for (int component = 0; component < problem.activeComponentBasis().componentCount(); component++) {
                if (problem.hasVaporUnknown(node, component)) expected++;
                if (problem.hasLiquidUnknown(node, component)) expected++;
            }
            if (expected <= 0 || offset + expected > unknowns.size()) {
                throw new IllegalArgumentException("V3 MESH ledger block size is invalid");
            }
            sizes[node] = expected;
            validateUnknownBlock(unknowns, problem, node, offset, expected);
            validateEquationBlock(equations, problem, node, offset, expected);
            offset += expected;
        }
        if (offset != unknowns.size()) throw new IllegalArgumentException("V3 MESH ledger has trailing non-stage variables or equations");
        int components = problem.activeComponentBasis().componentCount();
        nodes = new int[offset];
        liquidColumns = absent(starts.length, components);
        vaporColumns = absent(starts.length, components);
        equilibriumRows = absent(starts.length, components);
        freeWaterColumns = absent(starts.length);
        saturationRows = absent(starts.length);
        energyRows = absent(starts.length);
        for (int index = 0; index < offset; index++) {
            V3DegreeOfFreedomLedger.UnknownId unknown = unknowns.get(index).id();
            nodes[index] = unknown.node();
            switch (unknown.family()) {
                case LIQUID_COMPONENT_FLOW -> place(liquidColumns[unknown.node()], unknown.component(), index);
                case VAPOR_COMPONENT_FLOW -> place(vaporColumns[unknown.node()], unknown.component(), index);
                case FREE_WATER_FLOW -> place(freeWaterColumns, unknown.node(), index);
                case TEMPERATURE -> { }
            }
            V3DegreeOfFreedomLedger.EquationId equation = equations[index];
            switch (equation.family()) {
                case VAPOR_LIQUID_EQUILIBRIUM -> place(equilibriumRows[equation.node()], equation.component(), index);
                case WATER_SATURATION -> place(saturationRows, equation.node(), index);
                case ENERGY_BALANCE -> place(energyRows, equation.node(), index);
                case COMPONENT_MATERIAL_BALANCE -> { }
            }
        }
        columnGroups = columnGroups(unknowns, components);
    }

    int nodeCount() { return starts.length; }
    int start(int node) { requireNode(node); return starts[node]; }
    int size(int node) { requireNode(node); return sizes[node]; }

    /** The node a row or a column stands on. */
    int node(int index) { return nodes[index]; }

    /** The first index of the nodes coupled to {@code node}: its own and the adjacent ones. */
    int coupledStart(int node) { return start(Math.max(0, node - 1)); }

    /** One past the last index of the nodes coupled to {@code node}. */
    int coupledEnd(int node) {
        int last = Math.min(starts.length - 1, node + 1);
        return start(last) + size(last);
    }

    /** The column of a liquid flow, or -1 where it is no unknown. */
    int liquidColumn(int node, int component) { return liquidColumns[node][component]; }

    /** The column of a vapour flow, or -1 where it is no unknown. */
    int vaporColumn(int node, int component) { return vaporColumns[node][component]; }

    /** The column of a tray's free water, or -1 where it is no unknown. */
    int freeWaterColumn(int node) { return freeWaterColumns[node]; }

    /** The vapour-liquid equilibrium row of a point, or -1 where it has none. */
    int equilibriumRow(int node, int component) { return equilibriumRows[node][component]; }

    /** The water-saturation row of a node, or -1 where it has none. */
    int saturationRow(int node) { return saturationRows[node]; }

    /** The energy row of a node, or -1 where it has none. */
    int energyRow(int node) { return energyRows[node]; }

    /**
     * The distance-three stage colouring of the columns: residual rows touch only their own or adjacent stage, so equal
     * local unknown slots on same-coloured stages have disjoint row support and may share one plus/minus evaluation.
     * The groups stand in the order of their first column, each group's columns in ledger order. The caller never writes
     * them.
     */
    int[][] columnGroups() { return columnGroups; }

    private static int[][] columnGroups(List<V3DegreeOfFreedomLedger.Unknown> unknowns, int components) {
        int families = V3DegreeOfFreedomLedger.UnknownFamily.values().length;
        int[] groupOfSlot = absent(STAGE_COLOR_COUNT * families * (components + 1));
        int[] groupOfColumn = new int[unknowns.size()];
        int[] counts = new int[groupOfSlot.length];
        int groupCount = 0;
        for (int column = 0; column < groupOfColumn.length; column++) {
            V3DegreeOfFreedomLedger.UnknownId id = unknowns.get(column).id();
            int slot = (id.node() % STAGE_COLOR_COUNT * families + id.family().ordinal()) * (components + 1) + id.component() + 1;
            if (groupOfSlot[slot] < 0) groupOfSlot[slot] = groupCount++;
            groupOfColumn[column] = groupOfSlot[slot];
            counts[groupOfColumn[column]]++;
        }
        int[][] groups = new int[groupCount][];
        for (int group = 0; group < groupCount; group++) groups[group] = new int[counts[group]];
        Arrays.fill(counts, 0);
        for (int column = 0; column < groupOfColumn.length; column++) {
            int group = groupOfColumn[column];
            groups[group][counts[group]++] = column;
        }
        return groups;
    }

    private static int[] absent(int size) {
        int[] indexes = new int[size];
        Arrays.fill(indexes, -1);
        return indexes;
    }

    private static int[][] absent(int nodeCount, int components) {
        int[][] indexes = new int[nodeCount][];
        for (int node = 0; node < nodeCount; node++) indexes[node] = absent(components);
        return indexes;
    }

    private static void place(int[] indexes, int slot, int index) {
        if (indexes[slot] >= 0) throw new IllegalArgumentException("V3 MESH ledger holds one identity twice");
        indexes[slot] = index;
    }

    private static void validateUnknownBlock(
            List<V3DegreeOfFreedomLedger.Unknown> unknowns, V3ColumnProblem problem, int node, int start, int size) {
        for (int index = start; index < start + size; index++) {
            if (unknowns.get(index).id().node() != node) {
                throw new IllegalArgumentException("V3 MESH unknown ledger is not contiguous by node");
            }
        }
        for (int component = 0; component < problem.activeComponentBasis().componentCount(); component++) {
            boolean expectedLiquid = problem.hasLiquidUnknown(node, component);
            boolean expectedVapor = problem.hasVaporUnknown(node, component);
            boolean foundLiquid = false;
            boolean foundVapor = false;
            for (int index = start; index < start + size; index++) {
                var id = unknowns.get(index).id();
                if (id.component() != component) continue;
                foundLiquid |= id.family() == V3DegreeOfFreedomLedger.UnknownFamily.LIQUID_COMPONENT_FLOW;
                foundVapor |= id.family() == V3DegreeOfFreedomLedger.UnknownFamily.VAPOR_COMPONENT_FLOW;
            }
            if (foundLiquid != expectedLiquid || foundVapor != expectedVapor) {
                throw new IllegalArgumentException("V3 MESH unknown ledger disagrees with component phase/support map");
            }
        }
        boolean foundFreeWater = false;
        for (int index = start; index < start + size; index++) {
            foundFreeWater |= unknowns.get(index).id().family() == V3DegreeOfFreedomLedger.UnknownFamily.FREE_WATER_FLOW;
        }
        if (foundFreeWater != problem.hasFreeWaterUnknown(node)) {
            throw new IllegalArgumentException("V3 MESH unknown ledger disagrees with the free-water tray set");
        }
    }

    private static void validateEquationBlock(
            V3DegreeOfFreedomLedger.EquationId[] equations, V3ColumnProblem problem, int node, int start, int size) {
        for (int index = start; index < start + size; index++) {
            if (equations[index].node() != node) {
                throw new IllegalArgumentException("V3 MESH equation ledger is not contiguous by node");
            }
        }
        for (int component = 0; component < problem.activeComponentBasis().componentCount(); component++) {
            boolean retained = problem.truncationSupport().retains(node, component);
            boolean expectedVle = problem.hasEquilibriumRow(node, component);
            boolean foundMaterial = false;
            boolean foundVle = false;
            for (int index = start; index < start + size; index++) {
                var id = equations[index];
                if (id.component() != component) continue;
                foundMaterial |= id.family() == V3DegreeOfFreedomLedger.EquationFamily.COMPONENT_MATERIAL_BALANCE;
                foundVle |= id.family() == V3DegreeOfFreedomLedger.EquationFamily.VAPOR_LIQUID_EQUILIBRIUM;
            }
            if (foundMaterial != retained || foundVle != expectedVle) {
                throw new IllegalArgumentException("V3 MESH equation ledger disagrees with component phase/support map");
            }
        }
        boolean foundSaturation = false;
        for (int index = start; index < start + size; index++) {
            foundSaturation |= equations[index].family() == V3DegreeOfFreedomLedger.EquationFamily.WATER_SATURATION;
        }
        if (foundSaturation != problem.hasFreeWaterUnknown(node)) {
            throw new IllegalArgumentException("V3 MESH equation ledger disagrees with the free-water tray set");
        }
    }

    private void requireNode(int node) {
        if (node < 0 || node >= starts.length) throw new IndexOutOfBoundsException("V3 MESH block node is outside the topology");
    }
}
