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

    /** An alarm not acknowledged leads; else the wall says that a network of its plant is held. A held reading keeps its value, muted. */
    @Test
    void aHeldNetworkIsSaidAndItsReadingsStandMuted() {
        var view = view(null);
        view.putBoolean("held", true);
        assertTrue(WallViews.of(view, ProgramUnits.SI, T).alarm().startsWith("control.flowsheet.status.unacknowledged"));
        view.remove("alarms");
        var values = new ListTag();
        var row = row(new UUID(0, 9), "PT-0009", "ABSOLUTE_PASCAL", 4.7e6, 0);
        row.putBoolean("stale", true);
        values.add(row);
        view.put("values", values);
        var v = WallViews.of(view, ProgramUnits.SI, T);
        assertEquals("control.flowsheet.status.held", v.alarm());
        assertEquals(1, v.values().getFirst().tone());
        assertNotEquals("—", v.values().getFirst().value());
    }

    @Test
    void theFramedPartComesFromTheViewsFacts() {
        var v = WallViews.of(view(new WallFacts.View(10, 20, 30, 40)), ProgramUnits.SI, T);
        assertEquals(new Rect(10, 20, 30, 40), v.framed());
        assertNull(WallViews.facts(new CompoundTag()), "a view of something else has no facts");
    }
    static CompoundTag row(UUID instance, String id, String unit, Double value, double span) {
        var row = new CompoundTag();
        row.putUUID("instance", instance);
        if (id != null) row.putString("id", id);
        if (id != null) row.putString("name", "Name of " + id);
        row.putString("unit", unit);
        if (value != null) row.putDouble("value", value);
        if (span > 0) row.putDouble("span", span);
        return row;
    }

    @Test
    void theValuesReadTheRecordedRowsInOrderWithTheirAlarmsAndSpans() {
        var view = view(null);
        assertTrue(WallViews.of(view, ProgramUnits.SI, T).values().isEmpty(), "no values: no strip");
        var values = new ListTag();
        values.add(row(LEVEL, "LT-0001", "METRE", 4.0, 5.0));
        values.add(row(new UUID(0, 2), "PT-0002", "ABSOLUTE_PASCAL", null, 0));
        values.add(row(new UUID(0, 3), null, "KELVIN", null, 0));
        values.add(new CompoundTag());
        view.put("values", values);
        var v = WallViews.of(view, ProgramUnits.SI, T).values();
        assertEquals(3, v.size(), "a row with no instance is no reading");
        var level = v.get(0);
        assertEquals(LEVEL.toString(), level.key());
        assertEquals("LT-0001", level.tag());
        assertEquals("Name of LT-0001", level.name());
        assertEquals("control.alarm.level_high", level.mode());
        assertEquals(2, level.tone(), "in its alarm, not acknowledged");
        assertEquals(.8, level.fraction(), 1e-9);
        var silent = v.get(1);
        assertEquals("—", silent.value());
        assertEquals(1, silent.tone());
        assertTrue(Double.isNaN(silent.fraction()), "no span: no bar");
        assertEquals("control.dcs.trends.gone", v.get(2).tag(), "a reading no longer on the network");
        assertEquals(3, v.get(0).acknowledged().tone(), "the blink's off phase");
    }
}
