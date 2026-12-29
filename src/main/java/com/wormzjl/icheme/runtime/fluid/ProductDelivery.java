package com.wormzjl.icheme.runtime.fluid;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.science.fluid.network.InlineMovers;
import com.wormzjl.icheme.science.machine.SteamEjector;
import com.wormzjl.icheme.science.machine.VacuumPump;
import com.wormzjl.icheme.science.plant.column.Port;
import java.util.List;
import java.util.function.LongFunction;
import org.jetbrains.annotations.Nullable;

/**
 * Where a product stands that a column under vacuum pumps out ({@link ColumnUnit.ProductPump}, batch
 * 2026-12-22-test-world-vacuum-unit). A stage of such a column stands far below the ambient, 10 to 15 kPa, so nothing leaves
 * it by its own pressure: each product passes a pump the column holds, then its boundary valve. The network meets the product
 * behind that pump, at the stage's pressure plus the pump's rated head on the liquid it lifts, {@code P + rho g H_r}; the off
 * gas at the vacuum pump's largest discharge, {@link VacuumPump#MAXIMUM_DISCHARGE}, since a positive displacement pump gives
 * what its line asks up to it. A steam ejector stands before the condenser, so the receiver behind it stands at its discharge,
 * {@link SteamEjector#RATED_DISCHARGE}: the off gas and the sour water leave at that pressure with no pump, and the distillate
 * at the reflux pump's delivery from it. Minecraft-free.
 */
public final class ProductDelivery {
    /** Standard gravity, m/s². */
    private static final double GRAVITY = 9.80665;

    private ProductDelivery() {
    }

    /**
     * The pressure product {@code port} number {@code index} meets the network at, Pa, drawn at {@code stage} Pa from a column
     * whose members are {@code members}, each read through {@code movers}, as a liquid of {@code density} kg/m³.
     */
    public static double pressure(ColumnUnit.Members members, LongFunction<FlowControl.@Nullable Mover> movers, Port port, int index, double stage, double density) {
        double drawn = switch (port) {
            case OFF_GAS, SOUR_WATER, DISTILLATE -> pump(members.lifting(Port.OFF_GAS, 0), movers) instanceof FlowControl.Ejector ? SteamEjector.RATED_DISCHARGE : stage;
            default -> stage;
        };
        return pressure(drawn, pump(members.lifting(port, index), movers), density);
    }

    /**
     * What the liquid over a column's bottoms outlet adds to its sump's gas space, Pa: the leg of a liquid of {@code density} kg/m³ from the normal level in the sump of {@code shape} down to an
     * outlet whose cell stands {@code cell} m over the column's origin, inside the column and its skirt, which the network does not see. That head is why a column stands on a skirt: its bottoms boil,
     * and a pump beside it would else draw gas. The sump holds its normal level in this model, so no level is read. 0 with no liquid known yet (a density that is not over 0), and under a kettle
     * reboiler, which the bottoms leave from: its own level stands beside its outlet.
     */
    public static double sumpHead(EquipmentShape shape, int cell, double density) {
        if (!(density > 0) || !Double.isFinite(density) || shape.trays() == null || shape.trays().components() != null && shape.trays().components().kettle()) return 0;
        return density * GRAVITY * Math.max(0, shape.sumpLevel() - cell - .5);
    }

    private static FlowControl.@Nullable Mover pump(List<Long> lifting, LongFunction<FlowControl.@Nullable Mover> movers) {
        return lifting.isEmpty() ? null : movers.apply(lifting.getFirst());
    }

    /**
     * The pressure of a product behind {@code pump}, Pa, drawn at {@code stage} Pa as a liquid of {@code density} kg/m³ (NaN,
     * none known yet: the rating's design liquid). {@code stage} itself without a pump.
     */
    public static double pressure(double stage, @Nullable FlowControl.Mover pump, double density) {
        if (pump == null || pump instanceof FlowControl.Ejector) return stage;
        double rho = density > 0 && Double.isFinite(density) ? density : InlineMovers.DESIGN_LIQUID_DENSITY;
        if (pump instanceof FlowControl.Machine machine)
            return machine.law() instanceof VacuumPump ? VacuumPump.MAXIMUM_DISCHARGE : stage + rho * GRAVITY * machine.law().ratedHead();
        return stage + pump.riseLimit(rho, stage, InlineMovers.DESIGN_LIQUID_DENSITY, 1.4);
    }
}
