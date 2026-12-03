package com.wormzjl.icheme.client.gui.control;

import com.wormzjl.icheme.client.gui.common.DcsColumns;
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
 * wall view) read into what {@link WallPainter} draws, in the looking client's units and language: the bubbles' values and tones
 * as the console's Flowsheet page shows them, the chosen readings as readouts, the alarm line as the console's status line reads
 * it, the alarms not acknowledged first, the plotted readings' points. No Minecraft class beyond the tag.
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

    /** {@code view} read for the painter; the facts' layout, title, readings and framed part replaced by {@code facts} where given (the Wall page's draft). */
    public static WallView of(CompoundTag view, @Nullable WallFacts facts, ProgramUnits u, HeatControlColumn.Texts t) {
        var f = facts != null ? facts : facts(view);
        var layout = f == null ? WallFacts.Layout.SHEET_READINGS : f.layout();
        var alarms = view.getList("alarms", Tag.TAG_COMPOUND);
        var alarmByInstance = new HashMap<String, Integer>();
        var lines = new ArrayList<WallView.Alarm>();
        var open = new ArrayList<WallView.Alarm>();
        var acknowledged = new ArrayList<WallView.Alarm>();
        for (var a : alarms) {
            var tag = (CompoundTag) a;
            boolean ack = tag.getBoolean("acknowledged");
            String key = tag.hasUUID("instance") ? tag.getUUID("instance").toString() : "";
            if (!key.isEmpty()) alarmByInstance.merge(key, ack ? 3 : 2, Math::min);
            (ack ? acknowledged : open).add(new WallView.Alarm(key, words(tag, t), ack));
        }
        lines.addAll(open);
        lines.addAll(acknowledged);
        String line = open.isEmpty() ? "" : open.size() == 1 ? t.get("control.flowsheet.status.unacknowledged", open.getFirst().line())
                : t.get("control.flowsheet.status.unacknowledged.many", open.size(), open.getFirst().line());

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

        var readouts = new ArrayList<WallView.Readout>();
        for (var r : view.getList("readings", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) r;
            String key = row.hasUUID("instance") ? row.getUUID("instance").toString() : "";
            boolean has = row.contains("value", Tag.TAG_DOUBLE);
            var value = has ? value(row, u) : new String[]{"—", ""};
            int alarm = alarmByInstance.getOrDefault(key, 0);
            String mode = alarm > 0 ? alarmWord(alarms, key, t) : row.getString("mode");
            double fraction = has && row.contains("span", Tag.TAG_DOUBLE) && row.getDouble("span") > 0
                    ? Math.clamp(row.getDouble("value") / row.getDouble("span"), 0, 1) : Double.NaN;
            boolean reached = row.contains("id", Tag.TAG_STRING);
            readouts.add(new WallView.Readout(key, reached ? row.getString("id") : "—", mode, reached ? row.getString("name") : t.get("control.wall.reading.gone"),
                    value[0], value[1], fraction, alarm > 0 ? alarm : has ? 0 : 1));
        }

        var trends = new ArrayList<TrendPlot.Line>();
        if (layout == WallFacts.Layout.PANES && view.contains("trends", Tag.TAG_COMPOUND)) {
            int i = 0;
            for (var r : view.getCompound("trends").getList("readings", Tag.TAG_COMPOUND)) {
                var bits = ((CompoundTag) r).getIntArray("points");
                var points = new float[bits.length];
                for (int k = 0; k < bits.length; k++) points[k] = Float.intBitsToFloat(bits[k]);
                trends.add(new TrendPlot.Line(points, DcsColumns.TREND_COLOURS.get(i++ % DcsColumns.TREND_COLOURS.size())));
            }
        }
        Rect framed = f == null || f.view() == null ? null : new Rect(f.view().x(), f.view().y(), f.view().width(), f.view().height());
        return new WallView(f == null ? "" : f.title(), layout, plant, shown, readouts, line, lines, trends, framed);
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

    /** The word of the first alarm raised on reading {@code key}, not acknowledged first. */
    private static String alarmWord(net.minecraft.nbt.ListTag alarms, String key, HeatControlColumn.Texts t) {
        CompoundTag first = null;
        for (var a : alarms) {
            var tag = (CompoundTag) a;
            if (!tag.hasUUID("instance") || !tag.getUUID("instance").toString().equals(key)) continue;
            if (first == null || first.getBoolean("acknowledged") && !tag.getBoolean("acknowledged")) first = tag;
        }
        return first == null ? "" : t.get("control.alarm." + first.getString("alarm").toLowerCase(Locale.ROOT));
    }
}
