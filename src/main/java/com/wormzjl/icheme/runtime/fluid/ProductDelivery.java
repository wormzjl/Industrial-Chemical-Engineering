package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.InlineMovers;
import com.wormzjl.icheme.science.machine.VacuumPump;
import org.jetbrains.annotations.Nullable;

/**
 * Where a product stands that a column under vacuum pumps out ({@link ColumnUnit.ProductPump}, batch
 * 2026-12-22-test-world-vacuum-unit). A stage of such a column stands far below the ambient, 10 to 15 kPa, so nothing leaves
 * it by its own pressure: each product passes a pump the column holds, then its boundary valve. The network meets the product
 * behind that pump, at the stage's pressure plus the pump's rated head on the liquid it lifts, {@code P + rho g H_r}; the off
 * gas at the vacuum pump's largest discharge, {@link VacuumPump#MAXIMUM_DISCHARGE}, since a positive displacement pump gives
 * what its line asks up to it. Minecraft-free.
 */
public final class ProductDelivery {
    /** Standard gravity, m/s². */
    private static final double GRAVITY = 9.80665;

    private ProductDelivery() {
    }

    /**
     * The pressure of a product behind {@code pump}, Pa, drawn at {@code stage} Pa as a liquid of {@code density} kg/m³ (NaN,
     * none known yet: the rating's design liquid). {@code stage} itself without a pump.
     */
    public static double pressure(double stage, @Nullable FlowControl.Mover pump, double density) {
        if (pump == null) return stage;
        double rho = density > 0 && Double.isFinite(density) ? density : InlineMovers.DESIGN_LIQUID_DENSITY;
        if (pump instanceof FlowControl.Machine machine)
            return machine.law() instanceof VacuumPump ? VacuumPump.MAXIMUM_DISCHARGE : stage + rho * GRAVITY * machine.law().ratedHead();
        return stage + pump.riseLimit(rho, stage, InlineMovers.DESIGN_LIQUID_DENSITY, 1.4);
    }
}
