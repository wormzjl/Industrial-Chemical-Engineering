package com.wormzjl.icheme.runtime.assembly;

import com.wormzjl.icheme.runtime.assembly.AssemblyStore.Status;
import com.wormzjl.icheme.runtime.fluid.ColumnUnit;
import com.wormzjl.icheme.runtime.fluid.FluidWorldAuthority;
import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.runtime.fluid.ProductDelivery;
import com.wormzjl.icheme.runtime.fluid.SavedEquipment;
import com.wormzjl.icheme.runtime.fluid.StartingCharge;
import com.wormzjl.icheme.science.assembly.Blueprint.Slot;
import com.wormzjl.icheme.science.assembly.ColumnBlueprint;
import com.wormzjl.icheme.science.plant.column.ColumnPoint;
import com.wormzjl.icheme.science.plant.column.Port;
import com.wormzjl.icheme.science.plant.column.PortConditions;
import com.wormzjl.icheme.science.plant.column.Refusal;
import com.wormzjl.icheme.science.equipment.ColumnTrays;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.HeatSides;
import com.wormzjl.icheme.science.equipment.NozzlePorts;
import com.wormzjl.icheme.science.equipment.ShapeRasterizer;
import com.wormzjl.icheme.science.fluid.network.FlowControl;
import com.wormzjl.icheme.world.level.block.EquipmentStructure;
import com.wormzjl.icheme.world.level.block.Positions;
import java.util.ArrayList;
import java.util.function.DoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * A column's Start from its assembly (batch 2026-10-28-column-operation, plan 4.1 and 4.2): the request the fluid world
 * runs, built from the column's design and its complete report, or why it cannot start (the status line's NOT READY).
 */
public final class ColumnStarts {
    private ColumnStarts() {
    }

    /** A request, or the reason there is none. */
    public record Built(FluidWorldAuthority.ColumnStart request, String refusal) {
    }

    /** The port a boundary valve's slot stands for, or null for a slot that is no boundary valve. */
    static Port port(Slot slot) {
        return switch (slot.part()) {
            case "feed_valve" -> Port.FEED;
            case "steam_valve" -> Port.STEAM;
            case "offgas_valve" -> Port.OFF_GAS;
            case "water_valve" -> Port.SOUR_WATER;
            case "distillate_valve" -> Port.DISTILLATE;
            case "draw_valve" -> Port.DRAW;
            case "bottoms_valve" -> Port.BOTTOMS;
            case "motive_valve" -> Port.MOTIVE;
            case "solvent_valve" -> Port.SOLVENT;
            default -> null;
        };
    }

    /**
     * The gas space of an absorber (batch 2026-12-25-amine-absorption, {@code ABSORBER_GAS_SIDE_PLAN.md}): its shell over the sump's normal level, m³, and the height between its two gas
     * nozzles, m. Null for a column whose top vapour it makes itself, whose gas leaves a receiver.
     */
    private static FluidWorldAuthority.@Nullable GasSpace gasSpace(EquipmentShape shape, java.util.List<FluidWorldAuthority.PortSpot> spots, DoubleFunction<StartingCharge> charge) {
        if (!shape.trays().absorber()) return null;
        FluidWorldAuthority.PortSpot gas = null, top = null;
        for (var s : spots) {
            if (s.port() == Port.FEED && s.index() == 0) gas = s;
            if (s.port() == Port.OFF_GAS && s.index() == 0) top = s;
        }
        if (gas == null || top == null) return null;
        double d = shape.diameter(), volume = Math.PI / 4 * d * d * shape.trays().tangentLength(d) - ColumnTrays.sumpVolume(d);
        return new FluidWorldAuthority.GasSpace(volume, Math.max(1, top.cell().y() - gas.cell().y()), charge.apply(volume));
    }

    /** The Start of the column at {@code origin}; {@code charge}: what an absorber's gas space of so many m³ is first placed holding, null for nothing. */
    public static Built build(ServerLevel level, FluidWorldAuthority world, BlockPos origin, DoubleFunction<StartingCharge> charge) {
        var master = Positions.of(level, origin);
        var shape = SavedEquipment.at(world, master);
        if (shape == null || !AssemblyService.designed(shape)) return refused(Refusal.NO_DESIGN.text());
        var trays = shape.trays();
        var point = trays.operating();
        if (point == null) return refused(Refusal.NO_SAVED_POINT.text());
        var asked = ColumnPoint.of(shape);
        if (asked.refusal() != null) return refused(asked.refusal());
        var entry = AssemblyStore.of(level).entry(origin.asLong());
        if (entry == null || entry.status() != Status.COMPLETE || entry.report() == null) return refused(Refusal.INCOMPLETE.text());
        String dimension = master.dimension();
        var nozzles = new ArrayList<PhysicalFluidTopology.Position>();
        // Each nozzle's pipe block: the cell in front of its flange face, by the rule a pipe's drawing and the assembly walk keep.
        for (var p : ShapeRasterizer.ports(shape)) {
            var front = NozzlePorts.front(p);
            nozzles.add(Positions.of(level, origin.offset(front.x(), front.y(), front.z())));
        }
        // The powered members (W5): under vacuum, what holds it and the pumps the products leave through too, which their ports stand behind.
        var pumps = new ArrayList<java.util.List<Long>>();
        for (int i = 1; i <= trays.pumparounds().size(); i++) pumps.add(movers(level, world, entry, ColumnBlueprint.pumparoundPump(i)));
        var products = new ArrayList<ColumnUnit.ProductPump>();
        if (trays.components().ejector()) {
            product(products, Port.OFF_GAS, 0, movers(level, world, entry, trays.components().vacuumPump() ? ColumnBlueprint.VACUUM_PUMP : ColumnBlueprint.EJECTOR));
            product(products, Port.SOUR_WATER, 0, movers(level, world, entry, ColumnBlueprint.WATER_PUMP));
            for (int i = 1; i <= trays.draws().size(); i++) product(products, Port.DRAW, i - 1, movers(level, world, entry, ColumnBlueprint.drawPump(i)));
            product(products, Port.BOTTOMS, 0, movers(level, world, entry, ColumnBlueprint.BOTTOMS_PUMP));
        }
        var lifted = new ColumnUnit.Members(java.util.List.of(), movers(level, world, entry, ColumnBlueprint.REFLUX_PUMP), pumps, products);
        var spots = new ArrayList<FluidWorldAuthority.PortSpot>();
        for (var s : entry.report().slots()) {
            var port = port(s.slot());
            if (port == null) continue;
            int index = s.slot().index() == 0 ? 0 : s.slot().index() - 1;
            // The fitting that fills the slot (its member; the slot report's at is where a fault lies).
            var at = BlockPos.of(s.member());
            var valve = world.at(Positions.of(level, at)).orElse(null);
            if (valve == null) return refused(Refusal.VALVE_UNREGISTERED.text());
            // The valve's arrow points along the stream: an inlet's column side is ahead of it, an outlet's behind it.
            var facing = valve.device().facing();
            var toward = port.inlet() ? opposite(facing) : facing;
            var back = net.minecraft.core.Direction.valueOf(toward.name()).getOpposite();
            var cell = new PhysicalFluidTopology.Position(dimension, at.getX() + back.getStepX(), at.getY() + back.getStepY(), at.getZ() + back.getStepZ());
            var c = PortConditions.estimate(point, trays, port, index);
            double pressure = ProductDelivery.pressure(lifted, id -> {
                var lift = world.registrations().get(id);
                return lift != null && lift.device().control() instanceof FlowControl.Mover mover ? mover : null;
            }, port, index, c.pressure(), Double.NaN);
            spots.add(new FluidWorldAuthority.PortSpot(port, index, valve.device().id(), cell, toward, pressure, c.temperature()));
        }
        // A water-cooled condenser's sides: the column holds its process side, its water side stays in the network (C6b);
        // every shell in parallel the same (S3b); an air-then-water condenser's from its trim (COOLER_MODEL_PLAN.md section 6).
        var cooled = ColumnBlueprint.waterCooled(trays.components().condenser());
        var condenser = cooled == null ? new ArrayList<Long>() : heatSides(level, world, entry, cooled);
        // The reboiler's and each pumparound cooler's sides, every unit's, by the condenser's rule (W4): the column holds the
        // process side, the utility side stays in the network and is owed the duty.
        var reboiler = heatSides(level, world, entry, ColumnBlueprint.REBOILER);
        var pumparounds = new ArrayList<java.util.List<Long>>();
        for (int i = 1; i <= trays.pumparounds().size(); i++) pumparounds.add(heatSides(level, world, entry, ColumnBlueprint.pumparoundCooler(i)));
        // An air condenser's banks, every one's bare tube: what its fans hold (U2, COOLER_MODEL_PLAN.md section 8).
        double air = 0;
        // Its fan sides (W5): the banks' process sides, whose electric stores drive their fans.
        var fans = new ArrayList<Long>();
        if (!ColumnBlueprint.CONDENSER.equals(cooled))
            for (var s : entry.report().slots())
                if (s.slot().equals(ColumnBlueprint.CONDENSER))
                    for (long unit : s.units()) {
                        var at = Positions.of(level, BlockPos.of(unit));
                        var member = SavedEquipment.at(world, at);
                        if (member != null && member.kind() == EquipmentShape.Kind.AIR_COOLER) {
                            for (var side : HeatSides.of(member)) air += side.area();
                            for (long side : EquipmentStructure.heatSides(world, at, member)) {
                                var r = world.registrations().get(side);
                                if (r != null && r.device().heat().fans()) fans.add(side);
                            }
                        }
                    }
        // The pumps' movers (W5): the reflux pump's, each pumparound pump's and each product pump's, a casing's or an in-line pump's.
        var members = new ColumnUnit.Members(fans, lifted.reflux(), lifted.pumparounds(), lifted.products());
        // The column's material of construction (WP8 of batch 2026-11-16-fouling-corrosion): its unit's wall corrodes and wears as it.
        return new Built(new FluidWorldAuthority.ColumnStart(master, asked.setpoints(), nozzles, spots, condenser, air, reboiler, pumparounds, members,
                shape.material(), gasSpace(shape, spots, charge)), null);
    }

    /** Adds the pump of product {@code port} number {@code index} to {@code products}, where the report places one. */
    private static void product(ArrayList<ColumnUnit.ProductPump> products, Port port, int index, java.util.List<Long> movers) {
        if (!movers.isEmpty()) products.add(new ColumnUnit.ProductPump(port, index, movers));
    }

    /** The fluid movers of every unit or fitting the report places in pump slot {@code slot}: a casing's, or an in-line pump's. */
    private static ArrayList<Long> movers(ServerLevel level, FluidWorldAuthority world, AssemblyStore.Entry entry, Slot slot) {
        var out = new ArrayList<Long>();
        for (var s : entry.report().slots())
            if (s.slot().equals(slot))
                for (long unit : s.units()) {
                    var at = Positions.of(level, BlockPos.of(unit));
                    if (entry.report().members().contains(unit)) {
                        var member = SavedEquipment.at(world, at);
                        if (member != null) out.addAll(EquipmentStructure.movers(world, at, member));
                    } else world.at(at)
                            .filter(r -> r.device().control() instanceof FlowControl.Mover)
                            .ifPresent(r -> out.add(r.device().id()));
                }
        return out;
    }

    /** The registered heat sides of every unit the report places in {@code slot}, one unit after another (S3b: units in parallel). */
    private static ArrayList<Long> heatSides(ServerLevel level, FluidWorldAuthority world, AssemblyStore.Entry entry, Slot slot) {
        var sides = new ArrayList<Long>();
        for (var s : entry.report().slots())
            if (s.slot().equals(slot))
                for (long unit : s.units()) {
                    var at = Positions.of(level, BlockPos.of(unit));
                    var member = SavedEquipment.at(world, at);
                    if (member != null) sides.addAll(EquipmentStructure.heatSides(world, at, member));
                }
        return sides;
    }

    private static PhysicalFluidTopology.Direction opposite(PhysicalFluidTopology.Direction d) {
        return PhysicalFluidTopology.Direction.valueOf(net.minecraft.core.Direction.valueOf(d.name()).getOpposite().name());
    }

    private static Built refused(String why) {
        return new Built(null, why);
    }
}
