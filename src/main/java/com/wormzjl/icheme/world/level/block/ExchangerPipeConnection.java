package com.wormzjl.icheme.world.level.block;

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
    private static final int TERMINAL_CODES = IDS.length * FACES.length;

    private ExchangerPipeConnection() {}

    public static @Nullable ExchangerPlantPorts.Id id(int code) {
        return code > 0 && code <= TERMINAL_CODES ? IDS[(code - 1) / FACES.length] : null;
    }

    public static @Nullable Direction face(int code) {
        return id(code) == null ? null : FACES[(code - 1) % FACES.length];
    }

    public static int encode(ExchangerPlantPorts.Id id, ExchangerBypassRoute.Face face, boolean paired) {
        return (paired ? 1 : 1 + TERMINAL_CODES) + id.ordinal() * FACES.length + face.ordinal();
    }

    /** Line-tool and joint behaviour belongs to paired stations only. */
    public static int paired(int code) {
        return code <= TERMINAL_CODES ? code : ORDINARY;
    }

    /** The same plant role and face for both station types when drawing a terminal. */
    public static int terminal(int code) {
        if (code > TERMINAL_CODES && code <= 2 * TERMINAL_CODES) return code - TERMINAL_CODES;
        return id(code) == null ? ORDINARY : code;
    }

    /** Placement binds the blocks before recording their ownership. Publish the derived tag after both exist. */
    static void sync(ServerLevel level, BlockPos origin, ExchangerBypassRoute route) {
        for (int i = 0; i < route.pipes().size(); i++) {
            if (!route.paired() && i != 0 && i != route.pipes().size() - 1) continue;
            var at = EquipmentBypass.at(origin, route.pipes().get(i).cell());
            if (level.getBlockEntity(at) instanceof FluidDeviceBlockEntity entity)
                entity.refreshExchangerConnection();
        }
    }
}
