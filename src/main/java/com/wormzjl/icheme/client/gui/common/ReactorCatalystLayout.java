package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Palette;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.science.catalyst.CatalystDesign;
import com.wormzjl.icheme.world.inventory.ReactorCatalystGeometry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The reactor catalyst screen's door (batch 2026-12-11-catalyst-trickle-bed, W3.2's screen), in the feeder's form: the Load
 * and Unload groups with the selected zone's two slots, the zone selector under them (one key a zone, the selected one
 * latched), right of them the Catalyst column (the selected zone's design by name, the items it holds and its capacity),
 * and the player's inventory at the bottom. The message display, on the inventory's label line, says whether the zone may
 * be loaded now, and why not (running, hot, pressure), in words; its hover says what to do. Every place is in door px from its top left. No
 * Minecraft class: the screen, the gates and the render tool share it. Keys under {@code gui.icheme.}.
 */
public final class ReactorCatalystLayout {
    private ReactorCatalystLayout() {
    }

    public static final String KEY = "reactor_catalyst.";
    public static final int WIDTH = ReactorCatalystGeometry.WIDTH, HEIGHT = ReactorCatalystGeometry.HEIGHT, SLOT = ReactorCatalystGeometry.SLOT;
    public static final int TOP = ReactorCatalystGeometry.TOP, INVENTORY = ReactorCatalystGeometry.INVENTORY;
    /** The zone keys a row: each 40 px or more in the selector. */
    public static final int KEYS_A_ROW = 2;
    /** The gap between two readings, so two-line labels read as one block each. */
    public static final int ROW_GAP = 3;

    /** The Load group's frame and the Unload group's beside it. */
    public static final Rect LOAD_GROUP = new Rect(ReactorCatalystGeometry.LOAD_X, TOP, ReactorCatalystGeometry.GROUP_WIDTH, ReactorCatalystGeometry.GROUP_HEIGHT),
            UNLOAD_GROUP = new Rect(ReactorCatalystGeometry.UNLOAD_X, TOP, ReactorCatalystGeometry.GROUP_WIDTH, ReactorCatalystGeometry.GROUP_HEIGHT);
    /** The message display's window across the door on the inventory's label line, and its text line 4 px inside. */
    public static final Rect WINDOW = new Rect(10, INVENTORY - 5, WIDTH - 20, 15),
            DISPLAY = new Rect(WINDOW.x() + 4, WINDOW.y() + 5, WINDOW.w() - 8, 9);
    /** The zone selector's place: under the slot groups, down to the display's window. */
    public static final Rect ZONES = new Rect(LOAD_GROUP.x(), LOAD_GROUP.bottom() + 2, UNLOAD_GROUP.right() - LOAD_GROUP.x(), WINDOW.y() - 2 - LOAD_GROUP.bottom() - 2);
    /** The catalyst column: right of the Unload group to 10 px from the door's right, down to the display's window. */
    public static final Rect COLUMN = new Rect(UNLOAD_GROUP.right() + 6, TOP, WIDTH - 10 - UNLOAD_GROUP.right() - 6, WINDOW.y() - 2 - TOP);
    /** The units' place in the column: "items" whole in the tests' font. */
    public static final int UNIT_PLACE = 30;
    /** The most zones a trickle bed has ({@code ReactorDesign.MOST_ZONES}); the selector fits them. */
    public static final int MOST_ZONES = com.wormzjl.icheme.science.reactor.ReactorDesign.MOST_ZONES;

    /** The well of the menu's slot {@code index} ({@link ReactorCatalystGeometry}). */
    public static Rect well(int index) {
        return new Rect(ReactorCatalystGeometry.x(index), ReactorCatalystGeometry.y(index), SLOT, SLOT);
    }

    /** The inventory's grid and hotbar: the tour's stop on the player's items. */
    public static Rect inventoryArea() {
        var first = well(ReactorCatalystGeometry.UNIT);
        var last = well(ReactorCatalystGeometry.UNIT + 35);
        return new Rect(first.x() - 2, first.y() - 2, last.right() - first.x() + 4, last.bottom() - first.y() + 4);
    }

    /** The help tour's anchors (door px): the Load and Unload groups, the zone keys, the Catalyst column, the display, the inventory. */
    public static java.util.Map<String, Rect> tourFrame() {
        var out = new java.util.LinkedHashMap<String, Rect>();
        out.put("load", LOAD_GROUP);
        out.put("unload", UNLOAD_GROUP);
        out.put("zones", ZONES);
        out.put("catalyst", COLUMN);
        out.put("display", WINDOW);
        out.put("inventory", inventoryArea());
        return out;
    }

    /** Every well, in the menu's slot order: the input, the output, the inventory, the hotbar. */
    public static List<Rect> slots() {
        var out = new ArrayList<Rect>();
        for (int i = 0; i < ReactorCatalystGeometry.UNIT + 36; i++) out.add(well(i));
        return out;
    }

    /**
     * What the door shows: the selected zone (from 0) of {@code zones}, its design's name (null for an empty zone), the items
     * it holds and its capacity in items (0 for an empty zone), and what the message display says.
     */
    public record Input(int zone, int zones, @Nullable String design, int items, int capacity, Message message) {
    }

    /** What the message display says: the slots move items now, or why the items in Load do not go in. */
    public enum Message {
        READY, RUNNING, FULL, OTHER_DESIGN;

        /** The line's key; its hover's is this and {@code .hint}. */
        String key() {
            return KEY + "message." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * The message for a reactor that runs or not, the design waiting in Load (null: nothing waits) and the selected zone's
     * design, items and capacity (null, 0, 0 for an empty zone).
     */
    public static Message message(boolean running, @Nullable CatalystDesign waiting, @Nullable CatalystDesign held, int items, int capacity) {
        if (running) return Message.RUNNING;
        if (waiting == null || held == null) return Message.READY;
        return !waiting.equals(held) ? Message.OTHER_DESIGN : items >= capacity ? Message.FULL : Message.READY;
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

    /**
     * The zone selector: the Zone group, one key a zone, {@link #KEYS_A_ROW} a row, the selected one latched; action
     * {@code zone:<i>}.
     */
    public static List<Column.Row> zoneRows(Input in, HeatControlColumn.Texts t) {
        var zone = new ArrayList<Column.Row>();
        for (int first = 0; first < Math.max(1, in.zones()); first += KEYS_A_ROW) {
            var keys = new ArrayList<Column.Button>();
            for (int i = first; i < Math.min(in.zones(), first + KEYS_A_ROW); i++)
                keys.add(new Column.Button("zone:" + i, Integer.toString(i + 1), true, t.get(KEY + "zone.key", i + 1), i == in.zone(), false));
            if (keys.isEmpty()) keys.add(new Column.Button("zone:0", "1", false, t.get(KEY + "zone.key", 1), true, false));
            zone.add(new Column.Buttons(keys));
        }
        return List.of(new Column.Group(t.get(KEY + "zone"), t.get(KEY + "zone.hint"), zone));
    }

    /** The zone selector placed at its place on the door (offset by the door's {@code x}, {@code y}). */
    public static Column placeZones(Input in, HeatControlColumn.Texts t, int x, int y, Measure m) {
        return Column.place(zoneRows(in, t), x + ZONES.x(), y + ZONES.y(), ZONES.w(), m, Column.Metrics.COMPACT);
    }

    /**
     * The catalyst column, one Catalyst group: the selected zone's design by its name ("Empty: takes any design" for an
     * empty zone), the items it holds and its capacity in items (a dash for an empty zone's).
     */
    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Paragraph(in.design() == null ? t.get(KEY + "empty") : in.design(), in.design() == null ? Palette.MUTED : Palette.TEXT));
        rows.add(new Column.Gap(ROW_GAP + 1));
        rows.add(new Column.Reading("catalyst:items", t.get(KEY + "items"), Integer.toString(in.items()), t.get(KEY + "items.unit"), t.get(KEY + "items.hint")));
        rows.add(new Column.Gap(ROW_GAP));
        rows.add(new Column.Reading("catalyst:capacity", t.get(KEY + "capacity"), in.capacity() > 0 ? Integer.toString(in.capacity()) : "—",
                t.get(KEY + "items.unit"), t.get(KEY + "capacity.hint")));
        return List.of(new Column.Group(t.get(KEY + "catalyst"), t.get(KEY + "catalyst.hint"), rows, UNIT_PLACE, false));
    }

    /** The column placed at its place on the door (offset by the door's {@code x}, {@code y}). */
    public static Column place(Input in, HeatControlColumn.Texts t, int x, int y, Measure m) {
        return Column.place(rows(in, t), x + COLUMN.x(), y + COLUMN.y(), COLUMN.w(), m, Column.Metrics.COMPACT);
    }

    /** The zone a column key names ({@code zone:<i>}), else -1. */
    public static int zone(String key) {
        if (!key.startsWith("zone:")) return -1;
        try {
            return Integer.parseInt(key.substring(5));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
