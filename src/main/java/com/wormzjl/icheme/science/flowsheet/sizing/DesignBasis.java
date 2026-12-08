package com.wormzjl.icheme.science.flowsheet.sizing;

import com.wormzjl.icheme.science.integrity.FoulingLaw;
import org.jetbrains.annotations.Nullable;

/**
 * The sizing stage's three entries for the whole sheet (batch 2026-11-02-process-simulator, {@code SIZING_PLAN.md} section 3.2).
 *
 * @param designFlow what every limit applies at, over the steady flow: 1.10 is 110 %
 * @param lineLength a line's planned length with its fittings (m), unless it holds its own
 * @param paFall     a pumparound's fall across its cooler (K): it gives the circulation the column model does not have
 * @param waterHardness the hardness of the sheet's water, kg of calcium carbonate per kg of water: what a water stream that
 *                   states no contents carries (the intake's 110 mg/kg by default, {@link FoulingLaw#INTAKE_HARDNESS}), read by
 *                   the design fouling of its walls and by a steam generator's scale
 */
public record DesignBasis(double designFlow, double lineLength, double paFall, double waterHardness) {
    public static final DesignBasis DEFAULT = new DesignBasis(1.10, 50, 60);
    /** The most a sheet's water may hold, kg per kg: the water tags' {@code maximum_per_kg_carrier}. */
    public static final double MAX_WATER_HARDNESS = .05;

    public DesignBasis {
        if (!(designFlow > 0) || !(lineLength > 0) || !(paFall > 0) || !(waterHardness >= 0 && waterHardness <= MAX_WATER_HARDNESS) || !Double.isFinite(designFlow + lineLength + paFall))
            throw new IllegalArgumentException("Invalid design basis");
    }

    /** The three entries, on the intake's water. */
    public DesignBasis(double designFlow, double lineLength, double paFall) {
        this(designFlow, lineLength, paFall, FoulingLaw.INTAKE_HARDNESS);
    }

    /** This basis with {@code value} as its water hardness, kg per kg. */
    public DesignBasis withWaterHardness(double value) {
        return new DesignBasis(designFlow, lineLength, paFall, value);
    }

    /** The length of a line that holds {@code own} (m), or the sheet's with none. */
    public double length(@Nullable Double own) {
        return own != null ? own : lineLength;
    }
}
