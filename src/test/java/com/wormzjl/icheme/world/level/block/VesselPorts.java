package com.wormzjl.icheme.world.level.block;

import com.wormzjl.icheme.runtime.fluid.PhysicalFluidTopology;
import com.wormzjl.icheme.science.equipment.EquipmentShape;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.function.Function;

/** The fluid ports a placed structure registers, for the engine tests of other packages. */
public final class VesselPorts {
    private VesselPorts() {
    }

    /** The ports {@code shape} registers placed at {@code origin}, each cell's position given by {@code at}. */
    public static List<PhysicalFluidTopology.Port> of(EquipmentShape shape, BlockPos origin, Function<BlockPos, PhysicalFluidTopology.Position> at) {
        return StructureRegistration.ports(shape, origin, at);
    }
}
