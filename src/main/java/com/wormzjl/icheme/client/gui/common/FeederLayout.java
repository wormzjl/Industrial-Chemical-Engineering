package com.wormzjl.icheme.client.gui.common;

import com.wormzjl.icheme.client.gui.common.kit.Column;
import com.wormzjl.icheme.client.gui.common.kit.Measure;
import com.wormzjl.icheme.client.gui.common.kit.Rect;
import com.wormzjl.icheme.world.inventory.FeederGeometry;

import java.util.ArrayList;
import java.util.List;

/**
 * The feeder screen's door (batch 2026-12-09-boiler-revision D8, the owner's pick A): a solid fire's three fuel slots and two
 * ash slots, the player's inventory and the fire's readings, on {@link FeederGeometry}'s fixed door, where the menu places its
 * slots. Every place is in door px from its top left. No Minecraft class: the screen, the gates and the render tool share it.
 */
public final class FeederLayout {
    private FeederLayout() {
    }

    public static final int WIDTH = FeederGeometry.WIDTH, HEIGHT = FeederGeometry.HEIGHT;
    /** A slot's well: 18 px, its item 16 px drawn 1 px in. */
    public static final int SLOT = FeederGeometry.SLOT;
    /** The groups' top, under the title strip. */
    public static final int TOP = FeederGeometry.TOP;
    /** The gap between two readings, so two-line labels read as one block each (main thread, 2026-12-09: 3 px or more). */
    public static final int ROW_GAP = 3;
    /** The inventory's label line ({@link FeederGeometry#INVENTORY}); its grid under it. */
    public static final int INVENTORY = FeederGeometry.INVENTORY;
    public static final int FUEL = FeederGeometry.FUEL, ASH = FeederGeometry.ASH;

    /** The Fuel group's frame and the Ash group's beside it. */
    public static final Rect FUEL_GROUP = new Rect(FeederGeometry.FUEL_X, TOP, FeederGeometry.GROUP_WIDTH_FUEL, FeederGeometry.GROUP_HEIGHT),
            ASH_GROUP = new Rect(FeederGeometry.ASH_X, TOP, FeederGeometry.GROUP_WIDTH_ASH, FeederGeometry.GROUP_HEIGHT);
    /** The readings' column: right of the Ash group to 10 px from the door's right. */
    public static final int READINGS_X = ASH_GROUP.right() + 6, READINGS_WIDTH = WIDTH - 10 - READINGS_X;
    /** The burning item's label and name, under the slot groups; the name wraps into the lines left above the inventory's label. */
    public static final int BURNING_X = 12, BURNING_Y = TOP + 48, BURNING_LINES = (INVENTORY - BURNING_Y - 11) / 10;

    /** The inventory's label, grid and hotbar: the tour's stop on the player's items. */
    public static Rect inventoryArea() {
        var first = inventory(0);
        var last = hotbar(8);
        return new Rect(first.x() - 2, INVENTORY - 2, last.right() - first.x() + 4, last.bottom() - INVENTORY + 4);
    }

    /** The help tour's frame anchors (screen-own px): the Fuel group with its lamp, the Ash group, the inventory. */
    public static java.util.Map<String, Rect> tourFrame() {
        var out = new java.util.LinkedHashMap<String, Rect>();
        out.put("fuel", FUEL_GROUP);
        out.put("ash", ASH_GROUP);
        out.put("inventory", inventoryArea());
        return out;
    }

    /** The well of the menu's slot {@code index} ({@link FeederGeometry}). */
    public static Rect well(int index) {
        return new Rect(FeederGeometry.x(index), FeederGeometry.y(index), SLOT, SLOT);
    }

    /** Fuel slot {@code i}'s well. */
    public static Rect fuel(int i) {
        return well(i);
    }

    /** Ash slot {@code i}'s well. */
    public static Rect ash(int i) {
        return well(FUEL + i);
    }

    /** The lamp under the fuel slot that burns next ({@code i}). */
    public static Rect lamp(int i) {
        var r = fuel(i);
        return new Rect(r.x() + 7, FUEL_GROUP.bottom() - 4, 4, 2);
    }

    /** The player's inventory slot {@code i} (0 to 26, three rows of nine; the game's slots 9 to 35). */
    public static Rect inventory(int i) {
        return well(FUEL + ASH + i);
    }

    /** The hotbar's slot {@code i} (0 to 8). */
    public static Rect hotbar(int i) {
        return well(FUEL + ASH + 27 + i);
    }

    /** Every well, in the menu's slot order: the fuel slots, the ash slots, the inventory, the hotbar. */
    public static List<Rect> slots() {
        var out = new ArrayList<Rect>();
        for (int i = 0; i < FUEL + ASH + 36; i++) out.add(well(i));
        return out;
    }

    /**
     * What the readings show, formatted: the firing (% of the rating), the fuel left (h), the burning fuel's ash share (%) and
     * the ash pit's fill (%); a dash where the engine has none.
     */
    public record Input(String firing, String left, String ash, String pit) {
        public static final Input WAITING = new Input("—", "—", "—", "—");
    }

    /** {@code v}'s readings: the firing and the pit's fill in %, the fuel left in h, the ash share in %; dashes before the first view. */
    public static Input input(com.wormzjl.icheme.runtime.fluid.@org.jetbrains.annotations.Nullable FeederView v) {
        if (v == null) return Input.WAITING;
        return new Input(value(v.firing(), 100), value(v.secondsLeft(), 1 / 3600.), value(v.ashShare(), 100), value(v.pitFill(), 100));
    }

    /** A meter's value, {@code v} times {@code scale}: one decimal below 1000, whole from there; a dash for none. */
    static String value(Double v, double scale) {
        if (v == null) return "—";
        double x = v * scale;
        return Math.abs(x) >= 1000 ? String.format(java.util.Locale.ROOT, "%.0f", x) : com.wormzjl.icheme.client.gui.common.kit.Format.number(x);
    }

    /** The Fire group's readings, a {@link #ROW_GAP} between each two. Keys under {@code gui.icheme.fluid.}. */
    public static List<Column.Row> rows(Input in, HeatControlColumn.Texts t) {
        var rows = new ArrayList<Column.Row>();
        rows.add(new Column.Reading("feeder:firing", t.get("feeder.firing"), in.firing(), "%", t.get("feeder.firing.hint")));
        rows.add(new Column.Gap(ROW_GAP));
        rows.add(new Column.Reading("feeder:left", t.get("feeder.left"), in.left(), "h", t.get("feeder.left.hint")));
        rows.add(new Column.Gap(ROW_GAP));
        rows.add(new Column.Reading("feeder:ash", t.get("feeder.ash"), in.ash(), "%", t.get("feeder.ash.hint")));
        rows.add(new Column.Gap(ROW_GAP));
        rows.add(new Column.Reading("feeder:pit", t.get("feeder.pit"), in.pit(), "%", t.get("feeder.pit.hint")));
        return List.of(new Column.Group(t.get("feeder.fire"), t.get("feeder.fire.hint"), rows));
    }

    /** The readings placed at their place on the door (offset by the door's {@code x}, {@code y}). */
    public static Column place(Input in, HeatControlColumn.Texts t, int x, int y, Measure m) {
        return Column.place(rows(in, t), x + READINGS_X, y + TOP, READINGS_WIDTH, m, Column.Metrics.COMPACT);
    }
}
