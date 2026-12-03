package com.wormzjl.icheme.client.gui.control;

import static org.junit.jupiter.api.Assertions.*;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.runtime.control.WallFacts;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

/**
 * A display wall's view as the server sends it, read for the painter (control system brief 20, steps 5 and 7): the readouts in the
 * facts' order with their span's bar and their alarm's word, a reading no longer reached, the alarm line as the console's status
 * line reads it, the alarms not acknowledged first, the draft's facts over the view's.
 */
class WallViewsTest {
    static final HeatControlColumn.Texts T = (key, args) -> args.length == 0 ? key : key + Arrays.toString(args);
    static final UUID LEVEL = new UUID(0, 1), FLOW = new UUID(0, 2), GONE = new UUID(0, 3);

    static CompoundTag view() {
        var view = new CompoundTag();
        view.put("wall", new WallFacts(Direction.SOUTH, 4, 2, WallFacts.Layout.SHEET_READINGS, "UNIT 1", List.of(LEVEL, FLOW, GONE), null).save());
        var readings = new ListTag();
        var level = new CompoundTag();
        level.putUUID("instance", LEVEL);
        level.putString("id", "LT-0001");
        level.putString("name", "Drum level");
        level.putString("unit", "METRE");
        level.putDouble("value", 1.5);
        level.putDouble("span", 2.0);
        level.putString("mode", "AUTO");
        readings.add(level);
        var flow = new CompoundTag();
        flow.putUUID("instance", FLOW);
        flow.putString("id", "FT-0002");
        flow.putString("name", "Feed");
        flow.putString("unit", "KILOGRAM_PER_SECOND");
        flow.putString("mode", "HAND");
        readings.add(flow);
        var gone = new CompoundTag();
        gone.putUUID("instance", GONE);
        readings.add(gone);
        view.put("readings", readings);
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
    void theReadoutsFollowTheFactsWithTheirBarsAndAlarms() {
        var v = WallViews.of(view(), null, ProgramUnits.SI, T);
        assertEquals("UNIT 1", v.title());
        assertEquals(WallFacts.Layout.SHEET_READINGS, v.layout());
        assertEquals(3, v.readouts().size());
        var level = v.readouts().get(0);
        assertEquals("LT-0001", level.tag());
        assertEquals(.75, level.fraction(), 1e-9, "the level's share of its span");
        assertEquals("control.alarm.level_high", level.mode(), "an alarm's word stands for the mode");
        assertEquals(2, level.tone(), "not acknowledged");
        var flow = v.readouts().get(1);
        assertFalse(flow.bar(), "no span, no bar");
        assertEquals("—", flow.value());
        assertEquals(1, flow.tone(), "no value");
        assertEquals("HAND", flow.mode());
        var gone = v.readouts().get(2);
        assertEquals("—", gone.tag());
        assertEquals("control.wall.reading.gone", gone.name());
        assertEquals("control.flowsheet.status.unacknowledged[LT-0001 control.alarm.level_high]", v.alarm());
        assertEquals(List.of(false, true), v.alarms().stream().map(WallView.Alarm::acknowledged).toList(), "those not acknowledged first");
        assertNull(v.plant(), "no plant before one is sent");
    }

    @Test
    void theDraftsFactsStandOverTheViews() {
        var draft = new WallFacts(Direction.SOUTH, 4, 2, WallFacts.Layout.PANES, "DRAFT", List.of(FLOW), new WallFacts.View(10, 20, 30, 40));
        var v = WallViews.of(view(), draft, ProgramUnits.SI, T);
        assertEquals(WallFacts.Layout.PANES, v.layout());
        assertEquals("DRAFT", v.title());
        assertEquals(new com.wormzjl.icheme.client.gui.common.kit.Rect(10, 20, 30, 40), v.framed());
        assertNull(WallViews.facts(new CompoundTag()), "a view of something else has no facts");
    }
}
