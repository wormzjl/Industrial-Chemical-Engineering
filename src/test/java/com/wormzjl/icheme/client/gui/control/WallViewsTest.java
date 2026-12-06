package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.WallFacts;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

/**
 * A display wall's view as the server sends it, read for the painter (control system brief 20, steps 5 and 7): the alarm line as
 * the console's status line reads it, the framed part from the view's facts.
 */
class WallViewsTest {
    static final HeatControlColumn.Texts T = (key, args) -> args.length == 0 ? key : key + Arrays.toString(args);
    static final UUID LEVEL = new UUID(0, 1);

    static CompoundTag view(WallFacts.View framed) {
        var view = new CompoundTag();
        view.put("wall", new WallFacts(Direction.SOUTH, 4, 2, WallFacts.Layout.SHEET_READINGS, "", List.of(), framed).save());
        var alarms = new ListTag();
        var acknowledged = new CompoundTag();
        acknowledged.putBoolean("acknowledged", true);
        acknowledged.putString("label", "PT-0009");
        acknowledged.putString("alarm", "NO_POWER");
        alarms.add(acknowledged);
        var open = new CompoundTag();
        open.putBoolean("acknowledged", false);
        open.putString("label", "LT-0001");
        open.putString("alarm", "LEVEL_HIGH");
        open.putUUID("instance", LEVEL);
        alarms.add(open);
        view.put("alarms", alarms);
        return view;
    }

    @Test
    void theAlarmLineReadsTheAlarmNotAcknowledged() {
        var v = WallViews.of(view(null), ProgramUnits.SI, T);
        assertEquals("control.flowsheet.status.unacknowledged[LT-0001 control.alarm.level_high]", v.alarm());
        assertNull(v.plant(), "no plant before one is sent");
        assertNull(v.framed(), "nothing framed: fit all");
    }

    @Test
    void theFramedPartComesFromTheViewsFacts() {
        var v = WallViews.of(view(new WallFacts.View(10, 20, 30, 40)), ProgramUnits.SI, T);
        assertEquals(new Rect(10, 20, 30, 40), v.framed());
        assertNull(WallViews.facts(new CompoundTag()), "a view of something else has no facts");
    }
}
