package com.wormzjl.icheme.runtime.fluid;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A still's page (batch 2026-12-09-boiler-revision review): its fuel count is bounded by what its three fuel slots can
 * hold, each up to Minecraft's largest stack (99, a datapack item's): 297 items publish, 298 are refused.
 */
class StillViewTest {

    private static FluidView.Still page(int fuelCount) {
        return new FluidView.Still("SOLID", 0, true, 50_000, .5, 1, false, null, null, false, 373.0, 353.0, .4, .5, 25_000, .01, 0, 1, null,
                "RUNNING", List.of(), "minecraft:coal", fuelCount, fuelCount * 2.31e7, 0);
    }

    @Test
    void threeSlotsOfTheLargestStackPublish() {
        int most = ItemSlots.FUEL * net.minecraft.world.item.Item.ABSOLUTE_MAX_STACK_SIZE;
        assertEquals(297, most);
        assertDoesNotThrow(() -> page(most), "three slots of 99");
        assertDoesNotThrow(() -> page(192), "three slots of 64");
        assertThrows(IllegalArgumentException.class, () -> page(most + 1));
    }
}
