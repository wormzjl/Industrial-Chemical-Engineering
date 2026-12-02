package com.wormzjl.icheme.world.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * One reach rule for a page (batch 2026-12-01-control-system, brief 14, 6.1): a page stays open within its own reach of the
 * equipment, or within 8 blocks of where the player stood when it opened; items move only at the equipment.
 */
class PageReachTest {
    static boolean valid(double reach, double distance) {
        return distance <= reach;
    }

    @Test
    void aPageOpenedFromTwentyBlocksStaysThereAndNotFromThirty() {
        double reach = FluidDeviceMenu.reach(FluidDeviceMenu.REACH, 20);
        assertEquals(28, reach, 1e-9);
        assertTrue(valid(reach, 20), "where it opened, with no flicker a tick later");
        assertTrue(valid(reach, 27.9));
        assertFalse(valid(reach, 30));
    }

    @Test
    void aPageOpenedAtThreeBlocksIsValidAtTenAndNotAtThirteen() {
        double reach = FluidDeviceMenu.reach(FluidDeviceMenu.REACH, 3);
        assertEquals(11, reach, 1e-9, "near 8, or 3 + 8");
        assertTrue(valid(reach, 10));
        assertFalse(valid(reach, 13));
        // A structure's own reach is larger than 8 plus a near stand: its own reach holds.
        assertEquals(14, FluidDeviceMenu.reach(14, 1), 1e-9);
    }

    @Test
    void aHostedControllerOpenedFromARemotePageStays() {
        // Its own test is the host's block reach; opened 15 blocks away from a device page opened from a console, its reach is 23.
        double reach = FluidDeviceMenu.reach(0, 15);
        assertTrue(valid(reach, 15));
        assertFalse(valid(reach, 24));
    }

    @Test
    void itemsMoveOnlyAtTheEquipment() {
        assertTrue(FluidDeviceMenu.atEquipment(FluidDeviceMenu.REACH, 5), "fuel from within near is taken");
        assertFalse(FluidDeviceMenu.atEquipment(FluidDeviceMenu.REACH, 9), "from beyond near it is refused");
        assertEquals("Stand at the equipment to move items.", FluidDeviceMenu.AT_EQUIPMENT);
    }
}
