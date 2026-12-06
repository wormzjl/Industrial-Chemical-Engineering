package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

/** A console's values as its view and a linked wall's carry them (batch 2026-12-04-test-world-pump-control, brief B). */
class ConsoleValuesTest {
    @Test
    void theValuesAreTheRecordedReadingsRowsInTheirOrder() {
        var root = new CompoundTag();
        var info = new ListTag();
        var level = new CompoundTag();
        level.putUUID("instance", new UUID(0, 1));
        level.putString("id", "LT-0001");
        level.putString("name", "Drum level");
        level.putDouble("value", 4.05);
        level.putDouble("span", 5);
        info.add(level);
        var gone = new CompoundTag();
        gone.putUUID("instance", new UUID(0, 2));
        info.add(gone);
        info.add(new CompoundTag());
        root.put("trendInfo", info);
        var values = ControlPublication.values(root);
        assertEquals(2, values.size(), "a row with no instance is no reading");
        assertEquals(level, values.getCompound(0), "the Tags row whole: ID, name, value and span");
        assertNotSame(level, values.getCompound(0), "a copy: the cached snapshot is never shared");
        assertEquals(new UUID(0, 2), values.getCompound(1).getUUID("instance"));
        assertTrue(ControlPublication.values(new CompoundTag()).isEmpty(), "nothing recorded: no values");
    }
}
