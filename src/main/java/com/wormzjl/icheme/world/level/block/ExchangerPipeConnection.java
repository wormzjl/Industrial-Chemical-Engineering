package com.wormzjl.icheme.world.level.block;

import com.wormzjl.icheme.science.equipment.EquipmentShape;
import com.wormzjl.icheme.science.equipment.ExchangerBypassRoute;
import com.wormzjl.icheme.science.equipment.ExchangerPlantPorts;
import com.wormzjl.icheme.world.level.block.entity.FluidDeviceBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** Model and line-tool metadata derived from the structure's registered pipe identities. */
public final class ExchangerPipeConnection {
    public static final int ORDINARY = 0, INTERNAL = -1;
    private static final ExchangerPlantPorts.Id[] IDS = ExchangerPlantPorts.Id.values();
    private static final Direction[] FACES = Direction.values();

    private ExchangerPipeConnection() {}

    public static @Nullable ExchangerPlantPorts.Id id(int code) {
        return code > 0 && code <= IDS.length * FACES.length ? IDS[(code - 1) / FACES.length] : null;
    }

    public static @Nullable Direction face(int code) {
        return id(code) == null ? null : FACES[(code - 1) % FACES.length];
    }

    public static int encode(ExchangerPlantPorts.Id id, ExchangerBypassRoute.Face face) {
        return 1 + id.ordinal() * FACES.length + face.ordinal();
    }

    /** Placement binds the blocks before recording their ownership. Publish the derived tag after both exist. */
    static void sync(ServerLevel level, BlockPos origin, EquipmentShape shape, ExchangerBypassRoute route) {
        if (!shape.exchangerBypass().paired()) return;
        for (var pipe : route.pipes()) {
            var at = EquipmentBypass.at(origin, pipe.cell());
            if (level.getBlockEntity(at) instanceof FluidDeviceBlockEntity entity)
                entity.refreshExchangerConnection();
        }
    }
}
