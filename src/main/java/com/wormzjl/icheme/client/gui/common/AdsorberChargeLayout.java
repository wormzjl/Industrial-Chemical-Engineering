package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The adsorber set's adsorbent screen (batch 2026-12-25-pressure-swing-adsorption, W1) on {@link ReactorCatalystLayout}'s door and
 * places: the Load and Unload groups with the set's two slots; under them, in the zone selector's place, the processes the
 * adsorbent serves; right of them the Adsorbent column (its name, the items held, the items that fill the set); the message
 * display, which says whether items move now and why not; the player's inventory. No Minecraft class: the screen, the gates
 * and the render tool share it. Keys under {@code gui.icheme.}.
 */
public final class AdsorberChargeLayout {
    private AdsorberChargeLayout() {
    }

    public static final String KEY = "adsorber_charge.";
    /** The processes' place, under the slot groups. */
    public static final Rect PROCESSES = ReactorCatalystLayout.ZONES;

    /** The help tour's anchors (door px). */
    public static Map<String, Rect> tourFrame() {
        var out = new LinkedHashMap<String, Rect>();
        out.put("load", ReactorCatalystLayout.LOAD_GROUP);
        out.put("unload", ReactorCatalystLayout.UNLOAD_GROUP);
        out.put("processes", PROCESSES);
        out.put("adsorbent", ReactorCatalystLayout.COLUMN);
        out.put("display", ReactorCatalystLayout.WINDOW);
        out.put("inventory", ReactorCatalystLayout.inventoryArea());
        return out;
    }

    /**
     * What the door shows: the adsorbent's name (null for an uncharged set) and the names of the processes it serves, the items
     * held and the items that fill the set (0 for an uncharged one), and what the message display says.
     */
    public record Input(@Nullable String adsorbent, List<String> processes, int items, int capacity, Message message) {
    }

    /** What the message display says: the slots move items now, or why the items in Load do not go in. */
    public enum Message {
        READY, RUNNING, FULL, OTHER_ADSORBENT, UNKNOWN;

        /** The line's key; its hover's is this and {@code .hint}. */
        String key() {
            return KEY + "message." + name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * The message for a set that runs or not, the id of the adsorbent waiting in Load (empty: nothing waits) and whether it has
     * a record ({@code known}), and the set's adsorbent, items and capacity (empty, 0, 0 for an uncharged set).
     */
    public static Message message(boolean running, String waiting, boolean known, String held, int items, int capacity) {
        if (running) return Message.RUNNING;
        if (waiting.isEmpty()) return Message.READY;
        if (!known) return Message.UNKNOWN;
        if (held.isEmpty()) return Message.READY;
        return !waiting.equals(held) ? Message.OTHER_ADSORBENT : items >= capacity ? Message.FULL : Message.READY;
    }

    /** The message display's line. */
    public static String message(Input in, HeatControlColumn.Texts t) {
        return t.get(in.message().key());
    }

    /** The message display's hover: what to do. */
    public static String messageHint(Input in, HeatControlColumn.Texts t) {
        return t.get(in.message().key() + ".hint");
    }

    /** The message display's tone: amber where items do not move. */
    public static int messageTone(Input in) {
        return in.message() == Message.READY ? Palette.MUTED : Palette.WARN;
    }

    /** The Process group: a line for each process the adsorbent serves, a dash for none. */
    public static Column placeProcesses(Input in, HeatControlColumn.Texts t, int x, int y, Measure m) {
        var rows = new ArrayList<Column.Row>();
        for (var process : in.processes()) rows.add(new Column.Paragraph(process, Palette.TEXT));
        if (rows.isEmpty()) rows.add(new Column.Paragraph("—", Palette.MUTED));
        return Column.place(List.of(new Column.Group(t.get(KEY + "process"), t.get(KEY + "process.hint"), rows)), x + PROCESSES.x(), y + PROCESSES.y(), PROCESSES.w(), m, Column.Metrics.COMPACT);
    }

    /** The Adsorbent group: the set's adsorbent by name, or that it has none; the items it holds; the items that fill it (a dash for an uncharged set). */
    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Paragraph(in.adsorbent() == null ? t.get(KEY + "empty") : in.adsorbent(), in.adsorbent() == null ? Palette.MUTED : Palette.TEXT));
        rows.add(new Column.Gap(ReactorCatalystLayout.ROW_GAP + 1));
        rows.add(new Column.Reading("adsorbent:items", t.get(KEY + "items"), Integer.toString(in.items()), t.get(KEY + "items.unit"), t.get(KEY + "items.hint")));
        rows.add(new Column.Gap(ReactorCatalystLayout.ROW_GAP));
        rows.add(new Column.Reading("adsorbent:capacity", t.get(KEY + "capacity"), in.capacity() > 0 ? Integer.toString(in.capacity()) : "—",
                t.get(KEY + "items.unit"), t.get(KEY + "capacity.hint")));
        return List.of(new Column.Group(t.get(KEY + "adsorbent"), t.get(KEY + "adsorbent.hint"), rows, ReactorCatalystLayout.UNIT_PLACE, false));
    }

    /** The column placed at its place on the door (offset by the door's {@code x}, {@code y}). */
    public static Column place(Input in, HeatControlColumn.Texts t, int x, int y, Measure m) {
        var at = ReactorCatalystLayout.COLUMN;
        return Column.place(rows(in, t), x + at.x(), y + at.y(), at.w(), m, Column.Metrics.COMPACT);
    }
}
