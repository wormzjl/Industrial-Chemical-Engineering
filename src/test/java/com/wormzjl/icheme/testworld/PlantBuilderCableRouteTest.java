package com.wormzjl.icheme.testworld;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PlantBuilderCableRouteTest {
    @Test
    void shortestRunPrefersStraightSocketApproachesWhenAvailable() {
        var start = BlockPos.ZERO;
        var end = new BlockPos(4, 0, 1);
        Predicate<BlockPos> floor = pos -> pos.getY() == 0 && pos.getX() >= 0 && pos.getX() <= 4
                && pos.getZ() >= 0 && pos.getZ() <= 1;
        var route = PlantBuilder.shortestCableRoute(start, end, Direction.EAST, Direction.EAST, floor);
        assertNotNull(route);
        assertEquals(6, route.size());
        assertEquals(start.east(), route.get(1));
        assertEquals(end.west(), route.get(route.size() - 2));

        var blocked = PlantBuilder.shortestCableRoute(start, end, Direction.EAST, Direction.EAST,
                floor.and(pos -> !pos.equals(start.east())));
        assertNotNull(blocked);
        assertEquals(6, blocked.size());
        assertEquals(start.south(), blocked.get(1));
        assertEquals(end.west(), blocked.get(blocked.size() - 2));
    }
}
