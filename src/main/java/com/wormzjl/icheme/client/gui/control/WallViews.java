package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.HeatControlColumn;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.runtime.control.PlantSheet;
import com.wormzjl.icheme.runtime.control.WallFacts;
import com.wormzjl.icheme.runtime.instrument.Sensor;
import com.wormzjl.icheme.science.control.Dimension;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;

/**
 * A display wall's view as the server sends it (control system brief 20, sections 4.2 and 4.3: {@code ControlPublication}'s
 * linked view, a mirror of its DCS terminal's current page) read into what {@link WallPainter#mirror} draws of a Flowsheet page,
 * in the looking client's units and language: the bubbles' values and tones as the console's Flowsheet page shows them, the alarm
 * line as the console's status line reads it, the framed part of the sheet. No Minecraft class beyond the tag.
 */
public final class WallViews {
    private WallViews() {}

    /** The wall's facts in {@code view}; null where it has none (a view of something else). */
    public static @Nullable WallFacts facts(CompoundTag view) {
        if (!view.contains("wall", Tag.TAG_COMPOUND)) return null;
        try {
            return WallFacts.load(view.getCompound("wall"));
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    /** {@code view} read for the painter. */
    public static WallView of(CompoundTag view, ProgramUnits u, HeatControlColumn.Texts t) {
        var alarmByInstance = new HashMap<String, Integer>();
        var open = new ArrayList<String>();
        for (var a : view.getList("alarms", Tag.TAG_COMPOUND)) {
            var tag = (CompoundTag) a;
            boolean ack = tag.getBoolean("acknowledged");
            if (tag.hasUUID("instance")) alarmByInstance.merge(tag.getUUID("instance").toString(), ack ? 3 : 2, Math::min);
            if (!ack) open.add(words(tag, t));
        }
        String line = open.isEmpty() ? "" : open.size() == 1 ? t.get("control.flowsheet.status.unacknowledged", open.getFirst())
                : t.get("control.flowsheet.status.unacknowledged.many", open.size(), open.getFirst());

        PlantSheet plant = null;
        var shown = new HashMap<String, PlantOverlay.Shown>();
        if (view.contains("plant", Tag.TAG_COMPOUND)) {
            try {
                plant = PlantSheet.load(view.getCompound("plant")).withWords(view.getList("tileWords", Tag.TAG_COMPOUND));
            } catch (RuntimeException invalid) {
                plant = null;
            }
            var live = new HashMap<String, CompoundTag>();
            for (var b : view.getList("bubbles", Tag.TAG_COMPOUND)) live.put(((CompoundTag) b).getString("key"), (CompoundTag) b);
            if (plant != null)
                for (var b : plant.bubbles()) {
                    if (b.controller()) continue;
                    var row = live.get(b.key());
                    var value = row == null ? new String[]{"—", ""} : value(row, u);
                    int alarm = alarmByInstance.getOrDefault(b.key(), 0);
                    shown.put(b.key(), new PlantOverlay.Shown((value[0] + " " + value[1]).strip(), alarm > 0 ? alarm : value[0].equals("—") ? 1 : 0));
                }
        }

        var f = facts(view);
        Rect framed = f == null || f.view() == null ? null : new Rect(f.view().x(), f.view().y(), f.view().width(), f.view().height());
        return new WallView(plant, shown, line, framed);
    }

    /** A reading row's value and unit in the client's units; an alarm reading reads its state word. */
    public static String[] value(CompoundTag row, ProgramUnits u) {
        if (!row.contains("value", Tag.TAG_DOUBLE)) return new String[]{"—", ""};
        var dim = dimension(row.getString("unit"));
        return new String[]{ProgramUnits.number(u.display(row.getDouble("value"), dim)), u.symbol(dim)};
    }

    static Dimension dimension(String unit) {
        try {
            return ProgramReadings.dimension(Sensor.Unit.valueOf(unit));
        } catch (IllegalArgumentException unknown) {
            return Dimension.NUMBER;
        }
    }

    /** An alarm's line as the console lists it: its label and its words (a program's own text, or the alarm's word). */
    static String words(CompoundTag alarm, HeatControlColumn.Texts t) {
        return (alarm.getString("label") + " " + (alarm.hasUUID("panel") ? alarm.getString("text")
                : t.get("control.alarm." + alarm.getString("alarm").toLowerCase(Locale.ROOT)))).strip();
    }
}
