package com.wormzjl.icheme.runtime.fluid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Who moves what through a solid fire's slots (batch 2026-12-09-boiler-revision D7, D8): fuel items go into the fuel slots,
 * from the feeder's inlet or the player's hand, and the player takes fuel back; ash leaves at the ash outlet or by hand, and
 * nothing goes into an ash slot (a real ash pit fills only from the grate).
 */
class FeederRulesTest {
    @Test
    void fuelGoesInAndAshComesOut() {
        int slots = ItemSlots.FUEL + ItemSlots.ASH;
        for (var who : FeederRules.Who.values())
            for (int slot = -1; slot <= slots; slot++) {
                boolean fuelSlot = slot >= 0 && slot < ItemSlots.FUEL, ashSlot = slot >= ItemSlots.FUEL && slot < slots;
                String what = who + " at slot " + slot;
                assertEquals(fuelSlot, FeederRules.mayInsert(slot, true, who), what + ": a fuel item in");
                assertEquals(false, FeederRules.mayInsert(slot, false, who), what + ": no other item in");
                assertEquals(ashSlot || fuelSlot && who == FeederRules.Who.PLAYER, FeederRules.mayExtract(slot, who), what + ": out");
            }
    }
}
