package com.wormzjl.icheme.runtime.fluid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

/** The identities of the cut units' port nodes. */
class UnitPortsTest {
    /** Every slot of a unit reads back as itself, no two units share one, and none meets a safety outlet's range. */
    @Test
    void sixteenSlotsNameTheirUnit() {
        assertEquals(16, UnitPorts.SLOTS);
        var seen = new HashSet<Long>();
        for (long unit : new long[] {1, 2, 3, 1L << 32, (1L << 50) - 1}) {
            for (int slot = 0; slot < UnitPorts.SLOTS; slot++) {
                long node = UnitPorts.identity(unit, slot, true);
                assertTrue(node < 0 && seen.add(node), "unit " + unit + " slot " + slot);
                assertEquals(slot, UnitPorts.slot(node));
                assertEquals(unit, UnitPorts.device(node));
                assertEquals(unit, UnitPorts.owner(node));
                assertEquals(0, UnitPorts.reliefOwner(node));
                assertEquals(-1, UnitPorts.slot(UnitPorts.identity(unit, slot, false)), "the unit's side is no node");
            }
            assertTrue(seen.add(UnitPorts.reliefPort(unit)));
            assertEquals(unit, UnitPorts.owner(UnitPorts.reliefPort(unit)));
            assertEquals(-1, UnitPorts.slot(UnitPorts.reliefPort(unit)));
        }
        assertEquals(0, UnitPorts.device(0));
        assertEquals(0, UnitPorts.device(41));
    }
}
