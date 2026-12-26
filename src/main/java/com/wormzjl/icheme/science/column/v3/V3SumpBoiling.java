package com.wormzjl.icheme.science.column.v3;

import com.wormzjl.icheme.science.column.v3.thermo.V3ColumnProperties;

/**
 * Where the solvent of a column with chemistry boils in the sump, K, and the heat that brings the feed there, W: what
 * {@link V3HeatFeasibility#sumpBoiling} weighs a reboiler against, for a plant whose reboiler heats a solvent it cannot boil
 * (package C6 of batch 2026-12-25-amine-absorption).
 */
public record V3SumpBoiling(double kelvin, double watts) {
    /**
     * The boiling point of {@code input}'s feed on the current catalog.
     *
     * @throws com.wormzjl.icheme.science.column.v3.thermo.V3ThermoException where the properties give none
     */
    public static V3SumpBoiling of(V3ColumnInput input) {
        var needed = V3HeatFeasibility.sumpBoiling(input, V3ColumnProperties.of(input));
        return new V3SumpBoiling(needed.kelvin(), needed.watts());
    }
}
