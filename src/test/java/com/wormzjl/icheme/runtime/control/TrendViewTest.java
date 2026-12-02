package com.wormzjl.icheme.runtime.control;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/**
 * A console's Trends page view (batch 2026-12-01-control-system, brief 11 step 3): the spans' points, means of the samples
 * with a signal, gaps, least and most, and the tab's place.
 */
class TrendViewTest {
    /** 50.0 for an hour (720 samples of 5 s), then 60.0 for the last 10 minutes (120 samples). */
    private static float[] hourThenTen() {
        var h = new float[840];
        Arrays.fill(h, 0, 720, 50f);
        Arrays.fill(h, 720, 840, 60f);
        return h;
    }

    @Test
    void theSpansSecondsAndPoints() {
        assertEquals(300, DcsView.Span.FIVE_MINUTES.seconds());
        assertEquals(1800, DcsView.Span.THIRTY_MINUTES.seconds());
        assertEquals(7200, DcsView.Span.TWO_HOURS.seconds());
        assertEquals(TrendStore.SAMPLES, DcsView.Span.TWO_HOURS.points * DcsView.Span.TWO_HOURS.per, "2 hours: the whole ring");
        assertEquals(DcsView.Span.FIVE_MINUTES, DcsView.Span.of(3));
        assertEquals(DcsView.Span.FIVE_MINUTES, DcsView.Span.of(-1));
    }

    @Test
    void thirtyMinutesOfAnHourAt50ThenTenAt60() {
        var p = DcsView.points(hourThenTen(), DcsView.Span.THIRTY_MINUTES);
        assertEquals(180, p.length);
        for (int i = 0; i < 120; i++) assertEquals(50f, p[i], "point " + i);
        for (int i = 120; i < 180; i++) assertEquals(60f, p[i], "point " + i);
        var five = DcsView.points(hourThenTen(), DcsView.Span.FIVE_MINUTES);
        assertEquals(60, five.length);
        for (float v : five) assertEquals(60f, v);
        var two = DcsView.points(hourThenTen(), DcsView.Span.TWO_HOURS);
        assertEquals(240, two.length);
        for (int i = 0; i < 100; i++) assertTrue(Float.isNaN(two[i]), "before the history began: a gap");
        for (int i = 100; i < 220; i++) assertEquals(50f, two[i]);
        for (int i = 220; i < 240; i++) assertEquals(60f, two[i]);
    }

    @Test
    void aPointIsTheMeanOfItsSamplesWithASignal() {
        var h = new float[] {10f, Float.NaN, 20f, 40f, Float.NaN, Float.NaN};
        var p = DcsView.points(h, DcsView.Span.THIRTY_MINUTES);
        assertEquals(10f, p[177], "one sample with a signal");
        assertEquals(30f, p[178]);
        assertTrue(Float.isNaN(p[179]), "none with a signal: a gap");
        assertTrue(Float.isNaN(p[0]));
    }

    @Test
    void theViewCarriesEachReadingsRowLeastMostAndPoints() {
        var level = new UUID(0, 3);
        var gone = new UUID(0, 9);
        var info = new ListTag();
        var row = new CompoundTag();
        row.putUUID("instance", level);
        row.putString("id", "LT-0012");
        row.putString("name", "level");
        row.putString("on", "EQ-0010");
        row.putString("unit", "METRE");
        row.putDouble("value", 60);
        row.putString("quality", "AVAILABLE");
        row.put("readBy", new ListTag());
        info.add(row);
        var bare = new CompoundTag();
        bare.putUUID("instance", gone);
        info.add(bare);
        var view = DcsView.trends(info, Map.of(level, hourThenTen()), 4200, DcsView.Span.THIRTY_MINUTES);
        assertEquals(1, view.getInt("span"));
        assertEquals(1800, view.getInt("seconds"));
        assertEquals(4200, view.getLong("tick"));
        var readings = view.getList("readings", Tag.TAG_COMPOUND);
        assertEquals(2, readings.size());
        var r = readings.getCompound(0);
        assertEquals("LT-0012", r.getString("id"));
        assertFalse(r.contains("readBy"));
        assertEquals(50f, r.getFloat("least"));
        assertEquals(60f, r.getFloat("most"));
        var bits = r.getIntArray("points");
        assertEquals(180, bits.length);
        assertEquals(60f, Float.intBitsToFloat(bits[179]));
        var g = readings.getCompound(1);
        assertFalse(g.contains("least"), "no point with a signal: no least or most");
        assertTrue(Float.isNaN(Float.intBitsToFloat(g.getIntArray("points")[0])));
    }

    @Test
    void trendsStandBetweenAlarmsAndEquipment() {
        assertEquals(DcsView.Tab.ALARMS.ordinal() + 1, DcsView.Tab.TRENDS.ordinal());
        assertEquals(DcsView.Tab.TRENDS.ordinal() + 1, DcsView.Tab.EQUIPMENT.ordinal());
    }
}
