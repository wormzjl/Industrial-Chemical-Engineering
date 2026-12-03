package com.wormzjl.icheme.world.inventory;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

/** Brief 23's skip of an unchanged view keeps the guide's read of every cadence's view (brief 19). */
class ControlMenuDeliverTest {
    private static CompoundTag view(String status) {
        var tag = new CompoundTag();
        tag.putString("status", status);
        return tag;
    }

    @Test
    void anUnchangedViewSkipsTheSendAndStillFiresTheTrigger() {
        var sent = new ArrayList<CompoundTag>();
        var shown = new ArrayList<CompoundTag>();
        var held = view("CONTROLLING");
        ControlPanelMenu.deliver(true, held, v -> fail("no copy for an unchanged view"), sent::add, shown::add);
        assertTrue(sent.isEmpty(), "the client holds the view");
        assertEquals(1, shown.size());
        assertSame(held, shown.getFirst(), "the guide reads the view the menu already holds");
    }

    @Test
    void aChangedViewGoesOutAndTheTriggerReadsWhatWasSent() {
        var sent = new ArrayList<CompoundTag>();
        var shown = new ArrayList<CompoundTag>();
        var out = view("CONTROLLING");
        ControlPanelMenu.deliver(false, view("CONTROLLING"), v -> out, sent::add, shown::add);
        assertEquals(1, sent.size());
        assertSame(out, sent.getFirst());
        assertSame(out, shown.getFirst());
    }
}
